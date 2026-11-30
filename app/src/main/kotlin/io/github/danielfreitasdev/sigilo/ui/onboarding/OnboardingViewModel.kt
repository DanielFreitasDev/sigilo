package io.github.danielfreitasdev.sigilo.ui.onboarding

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.strength.StrengthLevel
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.ui.components.secretChars
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class OnboardingStep { WELCOME, CREATE, RESTORE }

enum class OnboardingError { WRONG_BACKUP_PASSWORD, INVALID_BACKUP, NEWER_BACKUP, UNREADABLE_FILE, STORAGE }

class OnboardingViewModel(
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val biometrics: BiometricUnlock,
    private val strengthService: StrengthService
) : ViewModel() {
    var step by mutableStateOf(OnboardingStep.WELCOME)
        private set

    // Campos de senha vivem aqui, e não em rememberSaveable: assim sobrevivem a girar a tela sem
    // nunca serem gravados no estado salvo da Activity (que o sistema pode persistir em disco).
    val username = TextFieldState()
    val password = TextFieldState()
    val confirmation = TextFieldState()
    var acknowledged by mutableStateOf(false)
    var strength by mutableStateOf<PasswordStrength?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<OnboardingError?>(null)
        private set

    private var measuredPassword by mutableStateOf<String?>(null)
    private var backup: ByteArray? = null
    private var loading: Job? = null
    var backupName by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            snapshotFlow { password.text.toString() to username.text.toString() }.collectLatest { (secret, name) ->
                strength = if (secret.isEmpty()) null else strengthService.estimate(secret, listOf(name, "sigilo"))
                measuredPassword = secret
            }
        }
    }

    val passwordsMatch: Boolean get() = password.text.toString() == confirmation.text.toString()

    /** A senha mestra é a raiz de toda a segurança: exige tamanho mínimo e nota "Forte" ou melhor. */
    val passwordIsStrongEnough: Boolean
        get() = password.text.length >= MIN_MASTER_PASSWORD_LENGTH &&
            // A medição roda em paralelo: só vale se for do texto que está no campo agora, e não
            // de uma versão anterior, mais forte, que o usuário acabou de encurtar.
            measuredPassword == password.text.toString() &&
            strength.isEnoughForMasterPassword()

    val canCreate: Boolean
        get() = username.text.isNotBlank() && passwordIsStrongEnough && passwordsMatch && acknowledged && !busy

    val canRestore: Boolean get() = backup != null && username.text.isNotBlank() && password.text.isNotEmpty() && !busy

    fun goTo(target: OnboardingStep) {
        step = target
        error = null
        clearSecrets()
        acknowledged = false
    }

    fun create() {
        if (!canCreate) return
        busy = true
        viewModelScope.launch {
            val secret = password.secretChars()
            try {
                settings.setUsername(username.text.toString())
                settings.setBiometricOfferPending(biometrics.availability() == BiometricAvailability.AVAILABLE)
                vault.create(secret)
                clearSecrets()
            } catch (_: IOException) {
                error = OnboardingError.STORAGE
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    /**
     * Lê o arquivo de backup escolhido. O arquivo pode vir de qualquer app (inclusive por "abrir
     * com"), então tudo aqui é tratado como não confiável e fora da thread da interface: um
     * provedor lento ou com defeito não pode travar nem derrubar a tela.
     */
    fun loadBackup(resolver: ContentResolver, uri: Uri) {
        // Uma leitura lenta que ficou para trás não pode chegar depois e trocar o arquivo escolhido.
        loading?.cancel()
        loading = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    resolver.openInputStream(uri)?.use(::readAtMostLimit)?.let { bytes -> bytes to displayName(resolver, uri) }
                } catch (_: IOException) {
                    null
                } catch (_: RuntimeException) {
                    // SecurityException, argumento inválido, ou o que mais um provedor alheio lançar.
                    null
                }
            }
            if (loaded == null || loaded.first.size > MAX_BACKUP_BYTES) {
                error = OnboardingError.UNREADABLE_FILE
            } else {
                backup = loaded.first
                backupName = loaded.second
                // O arquivo pode chegar de outro app ("abrir com") no meio da criação do cofre, ou por
                // cima de outro arquivo já escolhido. A senha que estava digitada era para outra coisa:
                // não pode ir parar no campo da senha deste backup.
                goTo(OnboardingStep.RESTORE)
            }
        }
    }

    /** Nome do arquivo como o provedor o mostra; se ele não informar, o fim do endereço. */
    private fun displayName(resolver: ContentResolver, uri: Uri): String {
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && cursor.columnCount > 0) cursor.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null
        }
        return name ?: uri.lastPathSegment.orEmpty()
    }

    fun restore() {
        val bytes = backup ?: return
        if (!canRestore) return
        busy = true
        viewModelScope.launch {
            val secret = password.secretChars()
            try {
                // O nome vai antes: restaurar com sucesso já troca a tela para o cofre aberto.
                settings.setUsername(username.text.toString())
                when (vault.restore(bytes, secret)) {
                    is RestoreResult.Success -> {
                        settings.setBiometricOfferPending(biometrics.availability() == BiometricAvailability.AVAILABLE)
                        backup = null
                        clearSecrets()
                    }

                    RestoreResult.WrongPassword -> {
                        error = OnboardingError.WRONG_BACKUP_PASSWORD
                        // Como no desbloqueio: a senha recusada não fica no campo nem na memória.
                        password.wipe()
                    }

                    RestoreResult.InvalidFile -> {
                        error = OnboardingError.INVALID_BACKUP
                        password.wipe()
                    }

                    RestoreResult.NewerVersion -> {
                        error = OnboardingError.NEWER_BACKUP
                        password.wipe()
                    }
                }
            } catch (_: IOException) {
                error = OnboardingError.STORAGE
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    /**
     * Lê o arquivo até um pouco além do limite e para: escolher por engano um vídeo de 2 GB não
     * pode derrubar o app por falta de memória. Passar do limite é o sinal de "grande demais".
     */
    private fun readAtMostLimit(input: InputStream): ByteArray {
        val collected = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (collected.size() <= MAX_BACKUP_BYTES) {
            val read = input.read(chunk)
            if (read < 0) break
            collected.write(chunk, 0, read)
        }
        return collected.toByteArray()
    }

    private fun clearSecrets() {
        password.wipe()
        confirmation.wipe()
    }

    companion object {
        /**
         * Mínimo que o NIST SP 800-63B-4 pede para uma senha usada sozinha, sem segundo fator. A
         * senha mestra é ainda mais exposta que isso: quem pegar um backup pode testar palpites no
         * computador dele, sem limite de tentativas. Vale para senhas mestras novas; um cofre criado
         * com a regra anterior (10 caracteres) continua abrindo.
         */
        const val MIN_MASTER_PASSWORD_LENGTH = 15

        /** "Forte" ou melhor: pelo menos um ano de resistência no cenário de ataque medido. */
        fun PasswordStrength?.isEnoughForMasterPassword(): Boolean = this != null && level >= StrengthLevel.STRONG

        private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
    }
}

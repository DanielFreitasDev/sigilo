package io.github.danielfreitasdev.sigilo.ui.unlock

import android.app.Activity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.security.LockoutPolicy
import io.github.danielfreitasdev.sigilo.core.vault.UnlockResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.security.BiometricUnlockResult
import io.github.danielfreitasdev.sigilo.ui.components.secretChars
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface UnlockError {
    /** @property attemptsLeft erros que ainda cabem antes de o app impor espera. */
    data class WrongPassword(val attemptsLeft: Int) : UnlockError
    data object Damaged : UnlockError

    /** O cofre foi gravado por uma versão mais nova do app; nada foi alterado. */
    data object NewerVersion : UnlockError

    /** O arquivo do cofre não pôde ser lido ou regravado agora (ex.: armazenamento cheio). */
    data object Storage : UnlockError
    data object BiometricInvalidated : UnlockError
    data class BiometricFailed(val message: String) : UnlockError
}

class UnlockViewModel(
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val biometrics: BiometricUnlock,
    private val notices: MutableStateFlow<AppNotice?>,
    private val clock: MonotonicClock
) : ViewModel() {
    val password = TextFieldState()
    var settingsState by mutableStateOf(AppSettings())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<UnlockError?>(null)
        private set

    /** Muda a cada senha errada; a tela usa como gatilho da animação de "não". */
    var rejections by mutableIntStateOf(0)
        private set

    /** As preferências já foram lidas: só então a tela sabe se chama a biometria ou o teclado. */
    var settingsLoaded by mutableStateOf(false)
        private set

    /** Há um pedido de biometria aberto. Um segundo pedido por cima cancelaria o primeiro. */
    private var prompting = false

    init {
        viewModelScope.launch {
            settings.restartBlockAfterReboot(clock.elapsedMillis(), clock.bootCount())
            settings.settings.collect {
                settingsState = it
                settingsLoaded = true
            }
        }
    }

    /** Milissegundos que faltam para liberar nova tentativa; 0 se está liberado. */
    fun blockedFor(): Long = settingsState.blockRemainingMillis(clock.elapsedMillis(), clock.bootCount())

    fun unlockWithPassword() {
        if (busy || password.text.isEmpty() || blockedFor() > 0) return
        busy = true
        viewModelScope.launch {
            val secret = password.secretChars()
            // Anotado antes de qualquer espera: se a tela apagar daqui em diante, o cofre não abre.
            val lockRequestsBefore = vault.lockRequestCount
            // A tentativa desta vez entrou na contagem? Só o que foi contado pode ser perdoado.
            var counted = false
            try {
                // Conta antes de testar: quem fechar o app no meio do cálculo não escapa da contagem.
                // Se ainda há espera a cumprir, a senha nem chega a ser testada.
                if (!settings.recordUnlockAttempt(clock.elapsedMillis(), clock.bootCount())) return@launch
                counted = true
                when (val result = vault.unlock(secret, lockRequestsBefore)) {
                    is UnlockResult.Success -> {
                        settings.resetFailedUnlocks()
                        error = null
                        if (result.recoveredFromBackup) notices.value = AppNotice.RECOVERED_FROM_PREVIOUS_VERSION
                    }

                    UnlockResult.WrongPassword -> {
                        val attempts = settings.current().failedUnlockAttempts
                        error = UnlockError.WrongPassword((LockoutPolicy.FREE_ATTEMPTS - attempts).coerceAtLeast(0))
                        rejections++
                    }

                    UnlockResult.Damaged, UnlockResult.KeyRejected -> {
                        // Não foi um palpite errado: o arquivo é que não abre. Não conta como tentativa.
                        settings.resetFailedUnlocks()
                        error = UnlockError.Damaged
                    }

                    UnlockResult.NewerVersion -> {
                        settings.resetFailedUnlocks()
                        error = UnlockError.NewerVersion
                    }

                    // A senha estava certa, mas a tela apagou no meio: o cofre continua trancado, sem erro.
                    UnlockResult.Interrupted -> {
                        settings.resetFailedUnlocks()
                        error = null
                    }
                }
            } catch (_: IOException) {
                // O armazenamento falhou: esta tentativa não chegou a ser um palpite errado (um
                // palpite recusado pelo arquivo principal volta como "senha incorreta", e não como
                // erro), então ela sai da contagem. As anteriores ficam: zerar tudo desligaria o
                // freio, e deixar esta contada puniria o dono, com a senha certa, por um disco ruim.
                // Se a falha foi ao contar, não há o que perdoar. E o perdão grava nas preferências:
                // com o armazenamento ruim ele também pode falhar, e aí a tentativa fica contada.
                if (counted) {
                    try {
                        settings.forgiveUnlockAttempt()
                    } catch (_: IOException) {
                    }
                }
                error = UnlockError.Storage
            } finally {
                secret.fill('\u0000')
                // A senha digitada não fica no campo, nem no "desfazer" dele, depois de acertar ou de errar.
                password.wipe()
                busy = false
            }
        }
    }

    fun unlockWithBiometrics(activity: Activity) {
        if (busy || prompting) return
        prompting = true
        viewModelScope.launch {
            // Anotado antes de pedir a digital: se a tela apagar com o pedido aberto, o cofre não abre.
            val lockRequestsBefore = vault.lockRequestCount
            val result = try {
                biometrics.unlock(activity)
            } finally {
                prompting = false
            }
            when (result) {
                is BiometricUnlockResult.Unlocked -> try {
                    when (val unlocked = vault.unlockWithKey(result.vaultKey, lockRequestsBefore)) {
                        is UnlockResult.Success -> {
                            settings.resetFailedUnlocks()
                            error = null
                            if (unlocked.recoveredFromBackup) notices.value = AppNotice.RECOVERED_FROM_PREVIOUS_VERSION
                        }

                        // A chave guardada é de antes de uma troca de senha mestra ou de uma restauração.
                        UnlockResult.KeyRejected -> {
                            biometrics.disable()
                            error = UnlockError.BiometricInvalidated
                        }

                        UnlockResult.Damaged, UnlockResult.WrongPassword -> error = UnlockError.Damaged

                        UnlockResult.NewerVersion -> error = UnlockError.NewerVersion

                        UnlockResult.Interrupted -> error = null
                    }
                } catch (_: IOException) {
                    error = UnlockError.Storage
                } finally {
                    result.vaultKey.fill(0)
                }

                BiometricUnlockResult.Invalidated -> error = UnlockError.BiometricInvalidated

                is BiometricUnlockResult.Failed -> error = UnlockError.BiometricFailed(result.message)

                BiometricUnlockResult.Cancelled -> Unit
            }
        }
    }
}

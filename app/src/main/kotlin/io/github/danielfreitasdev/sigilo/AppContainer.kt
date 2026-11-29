package io.github.danielfreitasdev.sigilo

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.data.AndroidMonotonicClock
import io.github.danielfreitasdev.sigilo.data.BackupDocuments
import io.github.danielfreitasdev.sigilo.data.BackupManager
import io.github.danielfreitasdev.sigilo.data.ContentResolverDocuments
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.security.AutoLocker
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.security.KeystoreBiometricUnlock
import io.github.danielfreitasdev.sigilo.security.NativeArgon2id
import io.github.danielfreitasdev.sigilo.security.SecureClipboard
import java.security.SecureRandom
import java.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow

/** Aviso que uma tela deixa para a próxima mostrar (ex.: o desbloqueio avisa a tela inicial). */
enum class AppNotice {
    RECOVERED_FROM_PREVIOUS_VERSION,
    BACKUP_SAVED,
    BACKUP_FAILED,
    STORAGE_FAILED,

    /** O primeiro backup no destino escolhido foi conferido e o automático está ligado. */
    AUTO_BACKUP_ENABLED,

    /** Não deu para gravar no destino escolhido; o backup automático não mudou. */
    AUTO_BACKUP_SETUP_FAILED,

    /** O cofre mudou e o destino do backup automático não recebeu a cópia. */
    AUTO_BACKUP_FAILED,

    /** Um arquivo de backup foi aberto com o Sigilo, mas este aparelho já tem um cofre. */
    RESTORE_NEEDS_EMPTY_APP
}

/**
 * Monta, uma única vez, os objetos que o app inteiro compartilha (injeção de dependência manual).
 * Para um app deste tamanho, um framework como o Hilt só acrescentaria etapas de build.
 *
 * Os parâmetros com valor padrão existem para os testes de tela: eles trocam a biometria por um
 * dublê, trocam o provedor de documentos do backup e usam um custo de Argon2id baixo para não levar segundos por desbloqueio.
 */
class AppContainer(
    context: Context,
    kdfParams: KdfParams = KdfParams.DEFAULT,
    backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    biometrics: BiometricUnlock? = null,
    monotonicClock: MonotonicClock? = null,
    val clock: Clock = Clock.systemDefaultZone(),
    backupDocuments: BackupDocuments? = null
) {
    private val appContext = context.applicationContext

    /** Vive enquanto o processo viver; usado pelo que não pode morrer junto com uma tela. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = SettingsRepository(
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { appContext.preferencesDataStoreFile("settings") }
        )
    )

    val vault = VaultRepository(
        storage = VaultStorage(appContext.filesDir.toPath().resolve("vault")),
        dispatcher = backgroundDispatcher,
        clock = clock,
        kdfParams = kdfParams,
        argon2 = NativeArgon2id()
    )

    val generator = PasswordGenerator(SecureRandom())
    val strength = StrengthService(scope, backgroundDispatcher)
    val biometrics: BiometricUnlock = biometrics ?: KeystoreBiometricUnlock(appContext, settings)
    val monotonicClock: MonotonicClock = monotonicClock ?: AndroidMonotonicClock(appContext)
    val clipboard = SecureClipboard(appContext, scope, this.monotonicClock)
    val autoLocker = AutoLocker(vault, settings, scope, this.monotonicClock) {
        appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
    }
    val notices = MutableStateFlow<AppNotice?>(null)

    /**
     * Arquivo de backup que chegou por "abrir com" (de um gerenciador de arquivos ou do Quick Share),
     * esperando a tela de primeiro acesso restaurá-lo. Só o endereço: o conteúdo é lido na hora.
     */
    val incomingBackup = MutableStateFlow<Uri?>(null)
    val backup = BackupManager(
        appContext,
        vault,
        settings,
        backupDocuments ?: ContentResolverDocuments(appContext),
        scope,
        notices,
        clock
    )

    fun close() = scope.cancel()
}

package io.github.danielfreitasdev.sigilo.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.danielfreitasdev.sigilo.BuildConfig
import io.github.danielfreitasdev.sigilo.core.security.LockoutPolicy
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Preferências do app. Nada aqui é secreto: fica fora do cofre porque precisa ser lido com ele
 * trancado (o nome na tela de desbloqueio, o tema, o contador de tentativas).
 */
data class AppSettings(
    val username: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoLockSeconds: Int = DEFAULT_AUTO_LOCK_SECONDS,
    val clipboardClearSeconds: Int = DEFAULT_CLIPBOARD_CLEAR_SECONDS,
    val blockScreenshots: Boolean = DEFAULT_BLOCK_SCREENSHOTS,
    val biometricEnabled: Boolean = false,
    /** O cofre acabou de ser criado e ainda não perguntamos se o usuário quer biometria. */
    val biometricOfferPending: Boolean = false,
    val failedUnlockAttempts: Int = 0,
    /** Espera imposta pela última tentativa errada, medida a partir de [blockStartedElapsed]. */
    val blockWaitMillis: Long = 0,
    val blockStartedElapsed: Long = 0,
    val blockBootCount: Int = 0
) {
    /**
     * Quanto falta da espera por tentativas erradas. Se o aparelho reiniciou desde então, o relógio
     * monotônico recomeçou e não há como saber quanto já passou: a espera vale inteira de novo.
     */
    fun blockRemainingMillis(elapsedNow: Long, bootCount: Int): Long =
        blockRemaining(blockWaitMillis, blockStartedElapsed, blockBootCount, elapsedNow, bootCount)

    companion object {
        const val DEFAULT_AUTO_LOCK_SECONDS = 60
        const val DEFAULT_CLIPBOARD_CLEAR_SECONDS = 30

        /**
         * No app de uso real as capturas nascem bloqueadas. Só o build de desenvolvimento nasce com
         * elas liberadas, para dar para registrar e conferir as telas durante os testes.
         */
        val DEFAULT_BLOCK_SCREENSHOTS = !BuildConfig.DEBUG
        val AUTO_LOCK_OPTIONS = listOf(0, 30, 60, 300, 900)
        val CLIPBOARD_CLEAR_OPTIONS = listOf(15, 30, 60, 120)

        /** A conta da espera, numa função só: vale para o que a tela mostra e para o que é gravado. */
        fun blockRemaining(wait: Long, startedElapsed: Long, startedBootCount: Int, elapsedNow: Long, bootCount: Int): Long {
            if (wait <= 0) return 0
            val sameBoot = bootCount == startedBootCount && elapsedNow >= startedElapsed
            val served = if (sameBoot) elapsedNow - startedElapsed else 0
            return (wait - served).coerceAtLeast(0)
        }
    }
}

/**
 * O que o backup precisa lembrar entre execuções. Nada secreto: a impressão digital é o SHA-256 do
 * arquivo já cifrado e a URI aponta para um documento que o usuário escolheu.
 */
data class BackupPreferences(
    /** Epoch em milissegundos do último backup conferido, manual ou automático. */
    val lastBackupAt: Long? = null,
    /** SHA-256 (hexadecimal) do arquivo do cofre copiado no último backup conferido. */
    val fingerprint: String? = null,
    /** Documento de destino do backup automático; `null` = desligado. */
    val autoUri: String? = null,
    val autoName: String? = null,
    /** SHA-256 do que o destino automático recebeu por último, para saber se ele está em dia. */
    val autoFingerprint: String? = null,
    val autoFailed: Boolean = false
)

/** Chave do cofre cifrada pela chave biométrica do Android Keystore. Inútil sem a digital do dono. */
class BiometricBlob(val iv: ByteArray, val ciphertext: ByteArray)

class SettingsRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = store.data.map { preferences ->
        AppSettings(
            username = preferences[USERNAME].orEmpty(),
            themeMode = preferences[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM,
            autoLockSeconds = preferences[AUTO_LOCK] ?: AppSettings.DEFAULT_AUTO_LOCK_SECONDS,
            clipboardClearSeconds = preferences[CLIPBOARD_CLEAR] ?: AppSettings.DEFAULT_CLIPBOARD_CLEAR_SECONDS,
            blockScreenshots = preferences[BLOCK_SCREENSHOTS] ?: AppSettings.DEFAULT_BLOCK_SCREENSHOTS,
            biometricEnabled = preferences[BIOMETRIC_IV] != null && preferences[BIOMETRIC_KEY] != null,
            biometricOfferPending = preferences[BIOMETRIC_OFFER] ?: false,
            failedUnlockAttempts = preferences[FAILED_ATTEMPTS] ?: 0,
            blockWaitMillis = preferences[BLOCK_WAIT] ?: 0,
            blockStartedElapsed = preferences[BLOCK_STARTED] ?: 0,
            blockBootCount = preferences[BLOCK_BOOT] ?: 0
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setUsername(username: String) = store.edit { it[USERNAME] = username.trim() }

    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[THEME] = mode.name }

    suspend fun setAutoLockSeconds(seconds: Int) = store.edit { it[AUTO_LOCK] = seconds }

    suspend fun setClipboardClearSeconds(seconds: Int) = store.edit { it[CLIPBOARD_CLEAR] = seconds }

    suspend fun setBlockScreenshots(block: Boolean) = store.edit { it[BLOCK_SCREENSHOTS] = block }

    suspend fun setBiometricOfferPending(pending: Boolean) = store.edit { it[BIOMETRIC_OFFER] = pending }

    suspend fun biometricBlob(): BiometricBlob? {
        val preferences = store.data.first()
        val iv = preferences[BIOMETRIC_IV] ?: return null
        val key = preferences[BIOMETRIC_KEY] ?: return null
        return BiometricBlob(Base64.getDecoder().decode(iv), Base64.getDecoder().decode(key))
    }

    suspend fun saveBiometricBlob(blob: BiometricBlob) = store.edit {
        it[BIOMETRIC_IV] = Base64.getEncoder().encodeToString(blob.iv)
        it[BIOMETRIC_KEY] = Base64.getEncoder().encodeToString(blob.ciphertext)
    }

    suspend fun clearBiometricBlob() = store.edit {
        it.remove(BIOMETRIC_IV)
        it.remove(BIOMETRIC_KEY)
    }

    /**
     * Conta uma tentativa de senha mestra e, passado o limite, impõe uma espera crescente.
     *
     * É chamado ANTES de a senha ser testada e desfeito por [resetFailedUnlocks] se ela estiver
     * certa. Assim, fechar o app à força no meio do teste não livra a tentativa da contagem. O
     * contador fica em disco: fechar e abrir o app não zera a punição.
     *
     * A espera é conferida aqui, na mesma gravação que conta a tentativa, e não só na tela: a cópia
     * das preferências que a tela guarda leva um instante para ser lida ao abrir o app, e nesse
     * instante ela ainda diz "sem espera".
     *
     * @return `false` se ainda há espera a cumprir. Nada é contado, e a senha NÃO deve ser testada.
     */
    suspend fun recordUnlockAttempt(elapsedNow: Long, bootCount: Int): Boolean {
        var allowed = false
        store.edit { preferences ->
            val remaining = AppSettings.blockRemaining(
                wait = preferences[BLOCK_WAIT] ?: 0,
                startedElapsed = preferences[BLOCK_STARTED] ?: 0,
                startedBootCount = preferences[BLOCK_BOOT] ?: 0,
                elapsedNow = elapsedNow,
                bootCount = bootCount
            )
            if (remaining > 0) return@edit
            allowed = true
            val attempts = (preferences[FAILED_ATTEMPTS] ?: 0) + 1
            preferences[FAILED_ATTEMPTS] = attempts
            preferences[BLOCK_WAIT] = LockoutPolicy.waitMillisAfter(attempts)
            preferences[BLOCK_STARTED] = elapsedNow
            preferences[BLOCK_BOOT] = bootCount
        }
        return allowed
    }

    /**
     * Tira da contagem a tentativa que acabou de ser contada, quando ela não chegou a ser um palpite
     * errado (o armazenamento falhou no meio). As tentativas anteriores continuam contadas. A espera
     * some: a tentativa só foi aceita porque não havia espera a cumprir, e sem ela volta a não haver.
     */
    suspend fun forgiveUnlockAttempt() = store.edit { preferences ->
        val attempts = ((preferences[FAILED_ATTEMPTS] ?: 0) - 1).coerceAtLeast(0)
        if (attempts == 0) preferences.remove(FAILED_ATTEMPTS) else preferences[FAILED_ATTEMPTS] = attempts
        preferences.remove(BLOCK_WAIT)
        preferences.remove(BLOCK_STARTED)
        preferences.remove(BLOCK_BOOT)
    }

    /**
     * O que fazer com a tentativa em curso quando o armazenamento falha no meio dela. A tentativa só
     * sai da contagem se entrou nela ([counted]) e se a senha não chegou a ser recusada ([refuted]):
     * um palpite já recusado continua contado, e o que não foi contado não tem o que perdoar. O perdão
     * grava nas preferências, e com o armazenamento ruim também pode falhar: aí a tentativa fica
     * contada, que é o lado seguro. Nunca lança.
     */
    suspend fun forgiveAttemptAfterStorageFailure(counted: Boolean, refuted: Boolean) {
        if (!counted || refuted) return
        try {
            forgiveUnlockAttempt()
        } catch (_: IOException) {
        }
    }

    suspend fun resetFailedUnlocks() = store.edit {
        it.remove(FAILED_ATTEMPTS)
        it.remove(BLOCK_WAIT)
        it.remove(BLOCK_STARTED)
        it.remove(BLOCK_BOOT)
    }

    val backup: Flow<BackupPreferences> = store.data.map { preferences ->
        BackupPreferences(
            lastBackupAt = preferences[BACKUP_AT],
            fingerprint = preferences[BACKUP_FINGERPRINT],
            autoUri = preferences[AUTO_URI],
            autoName = preferences[AUTO_NAME],
            autoFingerprint = preferences[AUTO_FINGERPRINT],
            autoFailed = preferences[AUTO_FAILED] ?: false
        )
    }

    /** Um backup (manual ou automático) foi gravado e conferido. */
    suspend fun recordBackup(fingerprint: String, at: Long) = store.edit {
        it[BACKUP_FINGERPRINT] = fingerprint
        it[BACKUP_AT] = at
    }

    /** O destino do backup automático recebeu e conferiu o arquivo com esta impressão digital. */
    suspend fun recordAutoBackup(fingerprint: String, at: Long) = store.edit {
        it[BACKUP_FINGERPRINT] = fingerprint
        it[BACKUP_AT] = at
        it[AUTO_FINGERPRINT] = fingerprint
        it[AUTO_FAILED] = false
    }

    suspend fun recordAutoBackupFailure() = store.edit { it[AUTO_FAILED] = true }

    /** Liga o backup automático num destino que acabou de receber o primeiro backup conferido. */
    suspend fun enableAutoBackup(uri: String, name: String, fingerprint: String, at: Long) = store.edit {
        it[AUTO_URI] = uri
        it[AUTO_NAME] = name
        it[BACKUP_FINGERPRINT] = fingerprint
        it[BACKUP_AT] = at
        it[AUTO_FINGERPRINT] = fingerprint
        it[AUTO_FAILED] = false
    }

    suspend fun disableAutoBackup() = store.edit {
        it.remove(AUTO_URI)
        it.remove(AUTO_NAME)
        it.remove(AUTO_FINGERPRINT)
        it.remove(AUTO_FAILED)
    }

    /** Depois de uma reinicialização, a espera pendente recomeça a contar a partir de agora. */
    suspend fun restartBlockAfterReboot(elapsedNow: Long, bootCount: Int) {
        store.edit { preferences ->
            val pending = (preferences[BLOCK_WAIT] ?: 0) > 0
            if (pending && preferences[BLOCK_BOOT] != bootCount) {
                preferences[BLOCK_STARTED] = elapsedNow
                preferences[BLOCK_BOOT] = bootCount
            }
        }
    }

    private companion object {
        val USERNAME = stringPreferencesKey("username")
        val THEME = stringPreferencesKey("theme_mode")
        val AUTO_LOCK = intPreferencesKey("auto_lock_seconds")
        val CLIPBOARD_CLEAR = intPreferencesKey("clipboard_clear_seconds")
        val BLOCK_SCREENSHOTS = booleanPreferencesKey("block_screenshots")
        val BIOMETRIC_OFFER = booleanPreferencesKey("biometric_offer_pending")
        val BIOMETRIC_IV = stringPreferencesKey("biometric_iv")
        val BIOMETRIC_KEY = stringPreferencesKey("biometric_wrapped_key")
        val FAILED_ATTEMPTS = intPreferencesKey("failed_unlock_attempts")
        val BLOCK_WAIT = longPreferencesKey("unlock_block_wait_millis")
        val BLOCK_STARTED = longPreferencesKey("unlock_block_started_elapsed")
        val BLOCK_BOOT = intPreferencesKey("unlock_block_boot_count")
        val BACKUP_AT = longPreferencesKey("backup_last_at")
        val BACKUP_FINGERPRINT = stringPreferencesKey("backup_fingerprint")
        val AUTO_URI = stringPreferencesKey("auto_backup_uri")
        val AUTO_NAME = stringPreferencesKey("auto_backup_name")
        val AUTO_FINGERPRINT = stringPreferencesKey("auto_backup_fingerprint")
        val AUTO_FAILED = booleanPreferencesKey("auto_backup_failed")
    }
}

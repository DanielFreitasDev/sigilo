package io.github.danielfreitasdev.sigilo.security

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.BiometricBlob
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Biometria amarrada à criptografia, não um simples "se a digital bater, libera".
 *
 * Uma chave AES é criada dentro do Android Keystore (no chip de segurança do aparelho, o
 * StrongBox, quando existe). Essa chave nunca sai do hardware e só funciona logo depois de uma
 * digital válida. Ela cifra a chave do cofre; o resultado fica guardado nas preferências.
 *
 * Consequência: mesmo com o aparelho com root e os arquivos do app copiados, a chave do cofre
 * não é recuperável sem o dedo do dono. E se alguém cadastrar uma digital nova no aparelho, o
 * Android invalida a chave e o app volta a exigir a senha mestra.
 *
 * [keyAlias] só muda nos testes instrumentados, para não apagar a chave do app instalado.
 */
class KeystoreBiometricUnlock(
    private val context: Context,
    private val settings: SettingsRepository,
    private val keyAlias: String = KEY_ALIAS
) : BiometricUnlock {

    override fun availability(): BiometricAvailability {
        val manager = context.getSystemService(BiometricManager::class.java) ?: return BiometricAvailability.UNSUPPORTED
        return when (manager.canAuthenticate(BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
            else -> BiometricAvailability.UNSUPPORTED
        }
    }

    override suspend fun enroll(activity: Activity, vaultKey: ByteArray): BiometricEnrollResult {
        val cipher = try {
            withContext(Dispatchers.IO) {
                newEncryptCipher()
            }
        } catch (e: GeneralSecurityException) {
            return BiometricEnrollResult.Failed(e.describe())
        } catch (e: ProviderException) {
            return BiometricEnrollResult.Failed(e.describe())
        }
        return when (val prompt = authenticate(activity, cipher, R.string.biometric_enroll_title)) {
            is PromptResult.Authenticated -> try {
                val ciphertext = prompt.cipher.doFinal(vaultKey)
                settings.saveBiometricBlob(BiometricBlob(iv = prompt.cipher.iv, ciphertext = ciphertext))
                BiometricEnrollResult.Enrolled
            } catch (e: GeneralSecurityException) {
                BiometricEnrollResult.Failed(e.describe())
            }

            PromptResult.Cancelled -> BiometricEnrollResult.Cancelled

            is PromptResult.Error -> BiometricEnrollResult.Failed(prompt.message)
        }
    }

    override suspend fun unlock(activity: Activity): BiometricUnlockResult {
        val blob = settings.biometricBlob() ?: return BiometricUnlockResult.Invalidated
        val cipher = try {
            withContext(Dispatchers.IO) {
                val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: throw KeyPermanentlyInvalidatedException()
                Cipher.getInstance(TRANSFORMATION).apply {
                    init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob.iv))
                }
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            disable()
            return BiometricUnlockResult.Invalidated
        } catch (e: GeneralSecurityException) {
            return BiometricUnlockResult.Failed(e.describe())
        } catch (e: ProviderException) {
            return BiometricUnlockResult.Failed(e.describe())
        }
        return when (val prompt = authenticate(activity, cipher, R.string.biometric_unlock_title)) {
            is PromptResult.Authenticated -> decryptVaultKey(prompt.cipher, blob.ciphertext)
            PromptResult.Cancelled -> BiometricUnlockResult.Cancelled
            is PromptResult.Error -> BiometricUnlockResult.Failed(prompt.message)
        }
    }

    /** Decifra a chave do cofre com o [cipher] já liberado pela digital. */
    internal suspend fun decryptVaultKey(cipher: Cipher, ciphertext: ByteArray): BiometricUnlockResult = try {
        BiometricUnlockResult.Unlocked(cipher.doFinal(ciphertext))
    } catch (_: AEADBadTagException) {
        // O texto guardado não confere com a chave (corrompido, ou de uma chave anterior). Repetir
        // daria o mesmo erro para sempre; o caminho é entrar com a senha mestra e reativar.
        disable()
        BiometricUnlockResult.Invalidated
    } catch (e: GeneralSecurityException) {
        BiometricUnlockResult.Failed(e.describe())
    }

    override suspend fun disable() {
        settings.clearBiometricBlob()
        withContext(Dispatchers.IO) {
            try {
                keyStore().deleteEntry(keyAlias)
            } catch (_: GeneralSecurityException) {
                // Sem o texto cifrado (apagado acima) a chave órfã não protege nem revela nada.
            }
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    /**
     * Cria a chave e já inicia o [Cipher] que a usa, no StrongBox quando o aparelho anuncia o chip;
     * senão, no ambiente seguro padrão (TEE). As duas etapas são tentadas juntas porque, no chip,
     * qualquer uma delas pode falhar mesmo com a geração aceita.
     */
    internal fun newEncryptCipher(): Cipher {
        keyStore().deleteEntry(keyAlias)
        val hasStrongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return withStrongBoxFallback(
            strongBoxAvailable = hasStrongBox,
            discard = {
                try {
                    keyStore().deleteEntry(keyAlias)
                } catch (_: KeyStoreException) {
                    // A geração no TEE, logo em seguida, substitui a entrada de mesmo nome.
                }
            }
        ) { strongBox ->
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, generateKey(strongBox)) }
        }
    }

    private fun generateKey(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(KEY_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            // Timeout 0: cada uso da chave exige uma autenticação biométrica nova.
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .setIsStrongBoxBacked(strongBox)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private sealed interface PromptResult {
        class Authenticated(val cipher: Cipher) : PromptResult
        data object Cancelled : PromptResult
        class Error(val message: String) : PromptResult
    }

    private suspend fun authenticate(activity: Activity, cipher: Cipher, titleRes: Int): PromptResult =
        suspendCancellableCoroutine { continuation ->
            val executor = activity.mainExecutor
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            val prompt = buildPrompt(activity, titleRes) {
                if (continuation.isActive) continuation.resume(PromptResult.Cancelled)
            }
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) {
                        continuation.resume(PromptResult.Authenticated(result.cryptoObject?.cipher ?: cipher))
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!continuation.isActive) return
                    val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    continuation.resume(
                        if (cancelled) PromptResult.Cancelled else PromptResult.Error(errString.toString())
                    )
                }
                // onAuthenticationFailed (dedo não reconhecido) não encerra nada: o próprio diálogo
                // do sistema avisa e deixa tentar de novo.
            }
            prompt.authenticate(BiometricPrompt.CryptoObject(cipher), cancellation, executor, callback)
        }

    /**
     * O diálogo de biometria do sistema. Só biometria de classe forte, sem cair para o PIN do
     * aparelho, e com confirmação: com reconhecimento de rosto de classe forte, o cofre abriria só
     * de o dono olhar para o aparelho. A confirmação exige um toque; com a digital, o toque já é o
     * próprio gesto.
     */
    internal fun buildPrompt(activity: Activity, titleRes: Int, onUsePassword: () -> Unit): BiometricPrompt =
        BiometricPrompt.Builder(activity)
            .setTitle(activity.getString(titleRes))
            .setSubtitle(activity.getString(R.string.app_name))
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(true)
            .setNegativeButton(activity.getString(R.string.biometric_use_password), activity.mainExecutor) { _, _ -> onUsePassword() }
            .build()

    private fun Exception.describe(): String = message ?: javaClass.simpleName

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "sigilo_vault_key_biometric"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
    }
}

/**
 * Tenta [attempt] no StrongBox e, se o chip recusar (o Android só garante a exceção própria do
 * StrongBox na geração; na prática o chip também falha com outras exceções do Keystore, inclusive
 * no primeiro uso da chave), descarta o que foi criado e refaz no TEE. Falha no TEE é propagada,
 * com a do StrongBox anexada para diagnóstico. Erros de programação (RuntimeException) não caem
 * para o TEE.
 */
internal fun <T> withStrongBoxFallback(strongBoxAvailable: Boolean, discard: () -> Unit, attempt: (strongBox: Boolean) -> T): T {
    var strongBoxFailure: Exception? = null
    if (strongBoxAvailable) {
        try {
            return attempt(true)
        } catch (e: GeneralSecurityException) {
            strongBoxFailure = e
        } catch (e: ProviderException) {
            strongBoxFailure = e
        }
        discard()
    }
    try {
        return attempt(false)
    } catch (e: Exception) {
        strongBoxFailure?.let(e::addSuppressed)
        throw e
    }
}

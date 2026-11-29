package io.github.danielfreitasdev.sigilo.security

import android.app.Application
import android.hardware.biometrics.BiometricManager
import androidx.activity.ComponentActivity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.BiometricBlob
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class KeystoreBiometricUnlockTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = TestScope()
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { folder.root.resolve("s.preferences_pb") })
    }
    private val unlock by lazy { KeystoreBiometricUnlock(ApplicationProvider.getApplicationContext(), settings) }

    /** Na JVM não há Keystore; um AES-GCM comum faz o papel do Cipher liberado pela digital. */
    private fun decryptCipher(iv: ByteArray): Cipher {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    @Test
    fun `o pedido de biometria aceita so biometria forte e exige confirmacao`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

        val prompt = unlock.buildPrompt(activity, R.string.biometric_unlock_title) { }

        // Sem cair para PIN, padrão ou senha do aparelho, nem para biometria de classe fraca.
        assertEquals(BiometricManager.Authenticators.BIOMETRIC_STRONG, prompt.allowedAuthenticators)
        // Rosto de classe forte não abre o cofre só de olhar: precisa de um toque.
        assertTrue(prompt.isConfirmationRequired)
        assertEquals("Usar senha mestra", prompt.negativeButtonText.toString())
    }

    @Test
    fun `texto cifrado corrompido invalida a biometria e apaga o guardado`() = scope.runTest {
        val iv = ByteArray(12) { it.toByte() }
        settings.saveBiometricBlob(BiometricBlob(iv, ByteArray(48) { 7 }))

        val result = unlock.decryptVaultKey(decryptCipher(iv), ByteArray(48) { 7 })

        assertEquals(BiometricUnlockResult.Invalidated, result)
        assertNull(settings.biometricBlob())
    }

    @Test
    fun `texto cifrado correto devolve a chave do cofre`() = scope.runTest {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val encrypt = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val vaultKey = ByteArray(32) { 3 }
        val ciphertext = encrypt.doFinal(vaultKey)
        val decrypt = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encrypt.iv))
        }

        val result = assertIs<BiometricUnlockResult.Unlocked>(unlock.decryptVaultKey(decrypt, ciphertext))

        assertContentEquals(vaultKey, result.vaultKey)
    }
}

class StrongBoxFallbackTest {
    private val attempts = mutableListOf<Boolean>()
    private var discarded = 0

    private fun run(available: Boolean, onStrongBox: () -> String): String =
        withStrongBoxFallback(available, discard = { discarded++ }) { strongBox ->
            attempts += strongBox
            if (strongBox) onStrongBox() else "tee"
        }

    @Test
    fun `usa o StrongBox quando ele funciona`() {
        assertEquals("strongbox", run(available = true) { "strongbox" })
        assertEquals(listOf(true), attempts)
        assertEquals(0, discarded)
    }

    @Test
    fun `sem StrongBox vai direto para o TEE`() {
        assertEquals("tee", run(available = false) { error("não deveria tentar o StrongBox") })
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `falha do chip na geracao ou no primeiro uso descarta a chave e refaz no TEE`() {
        assertEquals("tee", run(available = true) { throw ProviderException("Keystore operation failed") })
        assertEquals("tee", run(available = true) { throw KeyStoreException("-68") })
        assertEquals(listOf(true, false, true, false), attempts)
        assertEquals(2, discarded)
    }

    @Test
    fun `falha tambem no TEE e propagada com a do StrongBox anexada`() {
        val strongBoxFailure = ProviderException("chip")
        val teeFailure = KeyStoreException("tee")

        val thrown = assertFailsWith<KeyStoreException> {
            withStrongBoxFallback<String>(true, discard = {}) { strongBox -> throw if (strongBox) strongBoxFailure else teeFailure }
        }

        assertSame(teeFailure, thrown)
        assertSame(strongBoxFailure, thrown.suppressed.single())
    }

    @Test
    fun `erro de programacao no StrongBox nao cai para o TEE`() {
        assertFailsWith<IllegalStateException> { run(available = true) { error("bug") } }
        assertEquals(listOf(true), attempts)
    }
}

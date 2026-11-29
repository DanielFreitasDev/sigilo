package io.github.danielfreitasdev.sigilo.security

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.os.Build
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.danielfreitasdev.sigilo.data.BiometricBlob
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Roda num Android de verdade: só lá existe o Keystore. Usa um apelido de chave próprio para não
 * apagar a chave biométrica do app de desenvolvimento instalado no aparelho.
 *
 * No emulador, cadastre antes uma digital simulada (docs/learning/reference-validacao-no-emulador.md);
 * sem nenhuma biometria forte cadastrada o Android recusa criar este tipo de chave e os testes que
 * dependem dela são pulados.
 */
@RunWith(AndroidJUnit4::class)
class KeystoreBiometricUnlockTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferencesFile = File(context.cacheDir, "teste-biometria-${System.nanoTime()}.preferences_pb")
    private val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = dataStoreScope) { preferencesFile })
    private val unlock = KeystoreBiometricUnlock(context, settings, keyAlias = ALIAS)
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @After
    fun cleanUp() {
        keyStore.deleteEntry(ALIAS)
        dataStoreScope.cancel()
        preferencesFile.delete()
    }

    private fun assumeStrongBiometricEnrolled() {
        val status = context.getSystemService(BiometricManager::class.java).canAuthenticate(BIOMETRIC_STRONG)
        assumeTrue("nenhuma biometria forte cadastrada neste aparelho", status == BiometricManager.BIOMETRIC_SUCCESS)
    }

    private fun keyInfo(): KeyInfo {
        val key = keyStore.getKey(ALIAS, null) as SecretKey
        return SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java) as KeyInfo
    }

    @Test
    fun a_chave_exige_biometria_forte_a_cada_uso_e_cai_com_digital_nova() {
        assumeStrongBiometricEnrolled()

        unlock.newEncryptCipher()
        val info = keyInfo()

        assertTrue(info.isUserAuthenticationRequired)
        assertEquals(0, info.userAuthenticationValidityDurationSeconds)
        assertEquals(KeyProperties.AUTH_BIOMETRIC_STRONG, info.userAuthenticationType)
        assertTrue(info.isInvalidatedByBiometricEnrollment)
    }

    @Test
    fun a_chave_fica_no_strongbox_quando_o_aparelho_tem() {
        assumeStrongBiometricEnrolled()
        val hasStrongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)

        unlock.newEncryptCipher()
        val level = keyInfo().securityLevel

        Log.i("SigiloKeystore", "StrongBox anunciado=$hasStrongBox, emulador=$isEmulator, nível de segurança da chave=$level")
        val expected = when {
            hasStrongBox -> KeyProperties.SECURITY_LEVEL_STRONGBOX

            // O emulador não tem hardware seguro: o Keystore dele guarda a chave em software. Só
            // nele esse nível é aceito; num aparelho de verdade sem StrongBox a chave tem de ir
            // para o TEE.
            isEmulator -> KeyProperties.SECURITY_LEVEL_SOFTWARE

            else -> KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
        }
        assertEquals(expected, level)
    }

    @Test
    fun usar_a_chave_sem_autenticar_e_recusado() {
        assumeStrongBiometricEnrolled()

        val cipher = unlock.newEncryptCipher()

        assertFailsWith<GeneralSecurityException> { cipher.doFinal(ByteArray(32)) }
    }

    @Test
    fun texto_guardado_sem_a_chave_correspondente_invalida_e_apaga_o_guardado() {
        keyStore.deleteEntry(ALIAS)
        runBlocking { settings.saveBiometricBlob(BiometricBlob(ByteArray(12), ByteArray(48))) }

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var activity: ComponentActivity
            scenario.onActivity { activity = it }

            val result = runBlocking { unlock.unlock(activity) }

            assertEquals(BiometricUnlockResult.Invalidated, result)
            assertNull(runBlocking { settings.biometricBlob() })
        }
    }

    private companion object {
        const val ALIAS = "sigilo_teste_instrumentado"

        /** "ranchu" e "goldfish" são as placas virtuais do emulador do Android. */
        val isEmulator = Build.HARDWARE in setOf("ranchu", "goldfish")
    }
}

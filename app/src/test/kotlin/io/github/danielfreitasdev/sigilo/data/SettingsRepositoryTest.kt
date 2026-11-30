package io.github.danielfreitasdev.sigilo.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.danielfreitasdev.sigilo.BuildConfig
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun repository(name: String = "settings") = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = storeScope) { folder.root.resolve("$name.preferences_pb") }
    )

    @After
    fun tearDown() = storeScope.cancel()

    @Test
    fun `os padroes sao os mais seguros`() = runTest {
        val settings = repository().current()

        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(60, settings.autoLockSeconds)
        assertEquals(30, settings.clipboardClearSeconds)
        // Capturas só nascem liberadas no build de desenvolvimento.
        assertEquals(!BuildConfig.DEBUG, settings.blockScreenshots)
        assertFalse(settings.biometricEnabled)
        assertEquals(0, settings.blockRemainingMillis(elapsedNow = 0, bootCount = 0))
    }

    @Test
    fun `guarda e devolve as preferencias`() = runTest {
        val repository = repository()

        repository.setUsername("  Daniel ")
        repository.setThemeMode(ThemeMode.DARK)
        repository.setAutoLockSeconds(0)
        repository.setClipboardClearSeconds(15)
        repository.setBlockScreenshots(true)
        repository.setBiometricOfferPending(true)

        val settings = repository.current()
        assertEquals("Daniel", settings.username)
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertEquals(0, settings.autoLockSeconds)
        assertEquals(15, settings.clipboardClearSeconds)
        assertTrue(settings.blockScreenshots)
        assertTrue(settings.biometricOfferPending)
    }

    @Test
    fun `as quatro primeiras tentativas sao livres e a quinta impoe espera`() = runTest {
        val repository = repository()

        repeat(4) { repository.recordUnlockAttempt(elapsedNow = 5_000, bootCount = 3) }
        assertEquals(0, repository.current().blockRemainingMillis(elapsedNow = 5_000, bootCount = 3))

        repository.recordUnlockAttempt(elapsedNow = 5_000, bootCount = 3)
        val blocked = repository.current()
        assertEquals(5, blocked.failedUnlockAttempts)
        assertEquals(30_000, blocked.blockRemainingMillis(elapsedNow = 5_000, bootCount = 3))
        assertEquals(10_000, blocked.blockRemainingMillis(elapsedNow = 25_000, bootCount = 3))
        assertEquals(0, blocked.blockRemainingMillis(elapsedNow = 35_000, bootCount = 3))

        repository.recordUnlockAttempt(elapsedNow = 40_000, bootCount = 3)
        assertEquals(60_000, repository.current().blockRemainingMillis(elapsedNow = 40_000, bootCount = 3))
    }

    @Test
    fun `com espera a cumprir a tentativa e recusada e nao conta`() = runTest {
        val repository = repository()
        repeat(4) { assertTrue(repository.recordUnlockAttempt(elapsedNow = 5_000, bootCount = 3)) }
        assertTrue(repository.recordUnlockAttempt(elapsedNow = 5_000, bootCount = 3))

        // Dez segundos depois ainda faltam vinte: a tentativa nem é contada, e a espera não recomeça.
        assertFalse(repository.recordUnlockAttempt(elapsedNow = 15_000, bootCount = 3))
        assertEquals(5, repository.current().failedUnlockAttempts)
        assertEquals(20_000, repository.current().blockRemainingMillis(elapsedNow = 15_000, bootCount = 3))

        assertTrue(repository.recordUnlockAttempt(elapsedNow = 35_000, bootCount = 3))
        assertEquals(6, repository.current().failedUnlockAttempts)
        assertEquals(60_000, repository.current().blockRemainingMillis(elapsedNow = 35_000, bootCount = 3))
    }

    @Test
    fun `depois de reiniciar o aparelho a tentativa e recusada ate a espera inteira ser cumprida`() = runTest {
        val repository = repository()
        repeat(5) { repository.recordUnlockAttempt(elapsedNow = 900_000, bootCount = 3) }

        // O relógio recomeçou no boot: mesmo que a tela ainda não tenha reiniciado a contagem, vale tudo.
        assertFalse(repository.recordUnlockAttempt(elapsedNow = 2_000, bootCount = 4))
        repository.restartBlockAfterReboot(elapsedNow = 2_000, bootCount = 4)
        assertFalse(repository.recordUnlockAttempt(elapsedNow = 31_999, bootCount = 4))
        assertTrue(repository.recordUnlockAttempt(elapsedNow = 32_000, bootCount = 4))
    }

    @Test
    fun `reiniciar o aparelho nao encurta a espera`() = runTest {
        val repository = repository()
        repeat(5) { repository.recordUnlockAttempt(elapsedNow = 900_000, bootCount = 3) }

        // Depois do boot o relógio monotônico recomeça do zero: sem como saber quanto passou, vale tudo.
        assertEquals(30_000, repository.current().blockRemainingMillis(elapsedNow = 2_000, bootCount = 4))

        repository.restartBlockAfterReboot(elapsedNow = 2_000, bootCount = 4)
        assertEquals(30_000, repository.current().blockRemainingMillis(elapsedNow = 2_000, bootCount = 4))
        assertEquals(0, repository.current().blockRemainingMillis(elapsedNow = 32_000, bootCount = 4))
    }

    @Test
    fun `sem espera pendente reiniciar nao cria uma`() = runTest {
        val repository = repository()
        repository.recordUnlockAttempt(elapsedNow = 900_000, bootCount = 3)

        repository.restartBlockAfterReboot(elapsedNow = 2_000, bootCount = 4)

        assertEquals(0, repository.current().blockRemainingMillis(elapsedNow = 2_000, bootCount = 4))
    }

    @Test
    fun `perdoar uma tentativa tira so ela da contagem e nao recomeca a espera ja cumprida`() = runTest {
        val settings = repository()
        repeat(5) { assertTrue(settings.recordUnlockAttempt(elapsedNow = 1_000, bootCount = 1)) }
        assertTrue(settings.recordUnlockAttempt(elapsedNow = 40_000, bootCount = 1))
        assertEquals(6, settings.current().failedUnlockAttempts)

        settings.forgiveUnlockAttempt()

        val after = settings.current()
        assertEquals(5, after.failedUnlockAttempts)
        // A espera do quinto erro já tinha sido cumprida quando a sexta tentativa foi aceita: perdoada
        // a sexta, não há espera a cumprir. E a próxima tentativa volta a ser a sexta (1 min).
        assertEquals(0, after.blockRemainingMillis(elapsedNow = 40_000, bootCount = 1))
        assertTrue(settings.recordUnlockAttempt(elapsedNow = 40_000, bootCount = 1))
        assertEquals(60_000, settings.current().blockRemainingMillis(elapsedNow = 40_000, bootCount = 1))
    }

    @Test
    fun `perdoar a unica tentativa deixa a contagem limpa`() = runTest {
        val settings = repository()
        assertTrue(settings.recordUnlockAttempt(elapsedNow = 1_000, bootCount = 1))

        settings.forgiveUnlockAttempt()
        settings.forgiveUnlockAttempt()

        val after = settings.current()
        assertEquals(0, after.failedUnlockAttempts)
        assertEquals(0, after.blockRemainingMillis(elapsedNow = 1_000, bootCount = 1))
    }

    @Test
    fun `acertar a senha zera o contador e a espera`() = runTest {
        val repository = repository()
        repeat(7) { repository.recordUnlockAttempt(elapsedNow = 1_000, bootCount = 3) }

        repository.resetFailedUnlocks()

        assertEquals(0, repository.current().failedUnlockAttempts)
        assertEquals(0, repository.current().blockRemainingMillis(elapsedNow = 1_000, bootCount = 3))
    }

    @Test
    fun `a chave embrulhada pela biometria liga e desliga o recurso`() = runTest {
        val repository = repository()
        assertNull(repository.biometricBlob())

        repository.saveBiometricBlob(BiometricBlob(iv = byteArrayOf(1, 2, 3), ciphertext = byteArrayOf(-1, 0, 127)))
        assertTrue(repository.current().biometricEnabled)
        val blob = assertNotNull(repository.biometricBlob())
        assertContentEquals(byteArrayOf(1, 2, 3), blob.iv)
        assertContentEquals(byteArrayOf(-1, 0, 127), blob.ciphertext)

        repository.clearBiometricBlob()
        assertFalse(repository.current().biometricEnabled)
        assertNull(repository.biometricBlob())
    }
}

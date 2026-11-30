package io.github.danielfreitasdev.sigilo.testing

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** O ajudante que os testes de tela usam no lugar do `runBlocking` (veja [runOnMainLooper]). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MainLooperTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = ioScope) { folder.root.resolve("s.preferences_pb") })
    }

    @After
    fun tearDown() {
        mainScope.cancel()
        ioScope.cancel()
    }

    @Test
    fun `grava e le as preferencias com a primeira leitura partida da thread principal`() {
        // Como faz o escopo do app: a primeira leitura das preferências parte da thread principal.
        mainScope.launch { settings.current() }

        runOnMainLooper { settings.setUsername("maria") }

        assertEquals("maria", runOnMainLooper { settings.current().username })
    }

    @Test
    fun `o trabalho agendado para a thread principal anda enquanto o ajudante espera`() {
        val reachedMain = CompletableDeferred<Unit>()
        var ranOnMain = false

        runOnMainLooper {
            // Uma corrotina do app, na thread principal, de que o bloco depende para terminar. Com a
            // thread estacionada num runBlocking, ela nunca rodaria.
            ioScope.launch {
                mainScope.launch {
                    ranOnMain = true
                    reachedMain.complete(Unit)
                }
            }
            reachedMain.await()
        }

        assertTrue(ranOnMain)
    }

    @Test
    fun `a falha do bloco chega ao teste`() {
        val failure = assertFailsWith<IllegalStateException> { runOnMainLooper<Unit> { error("falhou de propósito") } }

        assertEquals("falhou de propósito", failure.message)
    }

    @Test
    fun `um bloco que nunca termina vira falha com mensagem e nao uma suite parada`() {
        val failure = assertFailsWith<IllegalStateException> {
            runOnMainLooper<Unit>(timeoutMillis = 300) { CompletableDeferred<Unit>().await() }
        }

        assertTrue("não terminou" in failure.message.orEmpty(), failure.message)
    }
}

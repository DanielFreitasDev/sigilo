package io.github.danielfreitasdev.sigilo.security

import android.app.AlarmManager
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.danielfreitasdev.sigilo.data.AndroidMonotonicClock
import io.github.danielfreitasdev.sigilo.testing.FakeMonotonicClock
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class SecureClipboardTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val clock = FakeMonotonicClock()
    private val scope = TestScope()

    private fun copiedText(): String? = clipboard.primaryClip?.getItemAt(0)?.text?.toString()

    @Test
    fun `marca o conteudo como sensivel e nao grava a senha em disco`() = scope.runTest {
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 30)

        val extras = assertNotNull(clipboard.primaryClip?.description?.extras)
        assertTrue(extras.getBoolean(SecureClipboard.EXTRA_IS_SENSITIVE))
        val stored = context.getSharedPreferences(SecureClipboard.PREFERENCES, Context.MODE_PRIVATE).all
        assertTrue(stored.isNotEmpty())
        assertFalse(stored.values.any { it.toString().contains("Segredo") })
    }

    @Test
    fun `limpa depois do prazo e apaga a pendencia e o alarme`() = scope.runTest {
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 30)
        assertNotNull(alarms.peekNextScheduledAlarm())

        advanceTimeBy(29_000)
        runCurrent()
        assertEquals("Segredo#123", copiedText())

        advanceTimeBy(2_000)
        runCurrent()
        assertNull(copiedText())
        assertTrue(context.getSharedPreferences(SecureClipboard.PREFERENCES, Context.MODE_PRIVATE).all.isEmpty())
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test
    fun `segunda copia reinicia o prazo`() = scope.runTest {
        val secure = SecureClipboard(context, backgroundScope, clock)
        secure.copy("Senha", "Primeira", 30)
        advanceTimeBy(20_000)
        clock.elapsed += 20_000

        secure.copy("Senha", "Segunda", 30)
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals("Segunda", copiedText())

        advanceTimeBy(11_000)
        runCurrent()
        assertNull(copiedText())
    }

    @Test
    fun `nao apaga o que o dono copiou depois em outro app`() = scope.runTest {
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 30)
        clipboard.setPrimaryClip(ClipData.newPlainText("outro app", "endereço da loja"))

        advanceTimeBy(31_000)
        runCurrent()

        assertEquals("endereço da loja", copiedText())
    }

    @Test
    fun `pendencia vencida e limpa quando o processo recomeca`() = scope.runTest {
        // O processo morre antes do prazo: o temporizador em memória nunca dispara.
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 30)
        clock.elapsed += 31_000

        SecureClipboard(context, backgroundScope, clock).clearIfOverdue()

        assertNull(copiedText())
    }

    @Test
    fun `pendencia ainda no prazo volta a contar quando o processo recomeca`() = scope.runTest {
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 30)
        clock.elapsed += 10_000
        val restarted = SecureClipboard(context, backgroundScope, clock)

        restarted.clearIfOverdue()
        assertEquals("Segredo#123", copiedText())

        // Avança só o que faltava (20 s); o temporizador da instância antiga levaria 30 s.
        advanceTimeBy(20_001)
        runCurrent()
        assertNull(copiedText())
    }

    @Test
    fun `pendencia de outra inicializacao do aparelho e limpa`() = scope.runTest {
        SecureClipboard(context, backgroundScope, clock).copy("Senha", "Segredo#123", 120)
        clock.boot += 1
        clock.elapsed = 1_000

        SecureClipboard(context, backgroundScope, clock).clearIfOverdue()

        assertNull(copiedText())
    }

    @Test
    fun `o alarme de reserva limpa so depois do prazo`() = scope.runTest {
        val androidClock = AndroidMonotonicClock(context)
        SecureClipboard(context, backgroundScope, androidClock).copy("Senha", "Segredo#123", 30)
        val receiver = ClipboardClearReceiver()

        receiver.onReceive(context, Intent())
        assertEquals("Segredo#123", copiedText())

        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        receiver.onReceive(context, Intent())
        assertNull(copiedText())
    }

    @Test
    fun `so em aparelho Samsung o historico de copias sobrevive a limpeza`() = scope.runTest {
        val secure = SecureClipboard(context, backgroundScope, clock)
        assertFalse(secure.historyOutlivesClear)

        // O valor real vem em minúsculas ("samsung"); a comparação não depende disso.
        ShadowBuild.setManufacturer("Samsung")

        assertTrue(secure.historyOutlivesClear)
    }

    @Test
    fun `o receiver do alarme nao e exportado`() {
        val info = context.packageManager.getReceiverInfo(ComponentName(context, ClipboardClearReceiver::class.java), 0)
        assertFalse(info.exported)
    }
}

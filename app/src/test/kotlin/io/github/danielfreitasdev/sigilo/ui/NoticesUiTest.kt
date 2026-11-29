package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import kotlin.test.assertNull
import org.junit.Test

/** Os avisos que as telas e o backup deixam em `container.notices` precisam chegar ao olho do usuário. */
class NoticesUiTest : ScreenTestBase() {
    private fun string(id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private companion object {
        /** Mais que a duração longa de uma mensagem de rodapé (10 s). */
        const val MESSAGE_LIFETIME_MILLIS = 15_000L
    }

    @Test
    fun `o aviso de backup salvo aparece na tela e depois de exibido o aviso e limpo`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")

        container.notices.value = AppNotice.BACKUP_SAVED

        waitFor("Backup salvo. Ele só abre com a senha mestra de hoje.")
        // O aviso só é dado por visto quando a mensagem sai da tela. Ela sai sozinha depois de
        // alguns segundos, medidos pelo relógio das animações, que nos testes só anda se adiantado.
        rule.mainClock.advanceTimeBy(MESSAGE_LIFETIME_MILLIS)
        awaitUntil(what = "o aviso ser limpo") { container.notices.value == null }
        assertNull(container.notices.value)
    }

    @Test
    fun `o aviso de falha de armazenamento aparece na tela e depois de exibido o aviso e limpo`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")

        container.notices.value = AppNotice.STORAGE_FAILED

        waitFor(string(R.string.error_storage))
        // O aviso só é dado por visto quando a mensagem sai da tela. Ela sai sozinha depois de
        // alguns segundos, medidos pelo relógio das animações, que nos testes só anda se adiantado.
        rule.mainClock.advanceTimeBy(MESSAGE_LIFETIME_MILLIS)
        awaitUntil(what = "o aviso ser limpo") { container.notices.value == null }
        assertNull(container.notices.value)
    }
}

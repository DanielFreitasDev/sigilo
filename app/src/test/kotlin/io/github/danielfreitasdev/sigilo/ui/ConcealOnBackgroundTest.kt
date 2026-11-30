package io.github.danielfreitasdev.sigilo.ui

import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

/**
 * O que fica na tela (e na árvore dos leitores de tela) entre o app sair da frente e a decisão de
 * trancar. No emulador, a versão anterior deixava a lista do cofre visível por alguns segundos na
 * volta depois do prazo.
 */
class ConcealOnBackgroundTest : ScreenTestBase() {
    private fun openWithOneItem() {
        openVaultWith(EntryDetails("Banco", username = "maria") to "Senha-do-banco#1")
        launch()
        waitFor("Banco")
    }

    private fun onScreen() = texts().joinToString(" | ")

    @Test
    fun `com o app fora da frente nenhum dado do cofre fica na arvore da tela`() {
        openWithOneItem()

        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()

        assertFalse(isShown("Banco"), onScreen())
        assertFalse(isShown("maria"), onScreen())
        assertIs<VaultState.Unlocked>(container.vault.state.value)
    }

    @Test
    fun `voltando dentro do prazo o cofre reaparece onde estava`() {
        openWithOneItem()
        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()
        monotonic.elapsed += 20_000

        container.autoLocker.onAppForegrounded()

        waitFor("Banco")
        assertIs<VaultState.Unlocked>(container.vault.state.value)
    }

    @Test
    fun `voltando depois do prazo a tela vai direto para o desbloqueio sem mostrar o cofre`() {
        openWithOneItem()
        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()
        monotonic.elapsed += 61_000
        val seen = mutableListOf<String>()

        container.autoLocker.onAppForegrounded()
        // A cada quadro até a tela de desbloqueio se firmar: o item não pode aparecer em nenhum.
        rule.mainClock.autoAdvance = false
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            seen += onScreen()
        }
        rule.mainClock.autoAdvance = true

        waitFor("Desbloquear")
        assertEquals(VaultState.Locked, container.vault.state.value)
        assertTrue(seen.none { "Banco" in it || "maria" in it }, seen.distinct().toString())
        assertFalse(isShown("Banco"))
    }
}

package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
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
class ConcealOnBackgroundTest : SuggestionsTestBase() {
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

    // Diálogos e folhas são janelas próprias do Android: a cobertura das telas não os alcança.

    @Test
    fun `com o app fora da frente um dialogo aberto some e volta com o app dentro do prazo`() {
        openWithOneItem()
        rule.onNodeWithText("Banco").performClick()
        waitFor("Trocar senha")
        rule.onNodeWithContentDescription("Apagar").performClick()
        waitFor("Apagar “Banco”?")

        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()

        assertFalse(isShown("Apagar “Banco”?"), onScreen())
        assertFalse(isShown("Banco", substring = true), onScreen())
        assertIs<VaultState.Unlocked>(container.vault.state.value)

        monotonic.elapsed += 20_000
        container.autoLocker.onAppForegrounded()

        waitFor("Apagar “Banco”?")
    }

    @Test
    fun `com o app fora da frente a folha de senhas sugeridas some`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Dificuldade")
        awaitSuggestions(use)

        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()

        assertEquals(emptyList(), suggestedPasswords(use), onScreen())
        assertFalse(isShown("Dificuldade"), onScreen())
        assertIs<VaultState.Unlocked>(container.vault.state.value)
    }

    @Test
    fun `com o app fora da frente o dialogo da senha mestra some com o que foi digitado`() {
        runOnMainLooper { container.settings.setBlockScreenshots(true) }
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithContentDescription("Mostrar").performClick()
        val revealed = rule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals(master, revealed, "a senha revelada devia estar à vista antes de o app sair")

        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()

        assertFalse(isShown("Confirme a senha mestra"), onScreen())
        assertEquals(0, rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size, "o campo da senha mestra continua na tela")
    }

    @Test
    fun `ao trancar com o detalhe aberto e a senha revelada nenhum quadro seguinte mostra o item`() {
        openWithOneItem()
        rule.onNodeWithText("Banco").performClick()
        waitFor("Trocar senha")
        rule.onAllNodesWithContentDescription("Mostrar")[0].performClick()
        waitFor("Senha-do-banco#1")
        val seen = mutableListOf<String>()

        rule.mainClock.autoAdvance = false
        runOnMainLooper { container.vault.lock() }
        // A tela de detalhe está com a senha revelada. Depois de trancar, nenhum quadro pode trazer o
        // item, nem os da troca para a tela de desbloqueio.
        repeat(20) {
            rule.mainClock.advanceTimeByFrame()
            seen += onScreen()
        }
        rule.mainClock.autoAdvance = true

        waitFor("Desbloquear")
        assertTrue(seen.none { "Senha-do-banco#1" in it || "maria" in it }, seen.distinct().toString())
    }

    // A tela do cofre continua montada por um quadro depois de trancar. Nesse quadro, um diálogo ou
    // uma folha aberta não pode voltar a existir.

    /** Volta ao app depois do prazo e devolve o que [sample] viu a cada quadro até a tela de desbloqueio. */
    private fun <T> framesWhileLockingOnReturn(sample: () -> T): List<T> {
        container.autoLocker.onAppBackgrounded()
        rule.waitForIdle()
        monotonic.elapsed += 61_000
        val seen = mutableListOf<T>()
        container.autoLocker.onAppForegrounded()
        rule.mainClock.autoAdvance = false
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            seen += sample()
        }
        rule.mainClock.autoAdvance = true
        waitFor("Desbloquear")
        assertEquals(VaultState.Locked, container.vault.state.value)
        return seen
    }

    @Test
    fun `ao trancar na volta depois do prazo a folha de sugestoes nao reaparece em nenhum quadro`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Dificuldade")
        awaitSuggestions(use)

        val seen = framesWhileLockingOnReturn { suggestedPasswords(use) }

        assertTrue(seen.all { it.isEmpty() }, "senhas sugeridas à vista ao trancar: ${seen.filter { it.isNotEmpty() }.distinct()}")
    }

    @Test
    fun `ao trancar na volta depois do prazo o dialogo da senha mestra nao reaparece em nenhum quadro`() {
        runOnMainLooper { container.settings.setBlockScreenshots(true) }
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput(master)

        val seen = framesWhileLockingOnReturn { isShown("Confirme a senha mestra") }

        assertTrue(seen.none { it }, "o diálogo da senha mestra reapareceu ao trancar")
    }
}

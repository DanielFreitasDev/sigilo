package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.components.REVEAL_MILLIS
import kotlin.test.assertEquals
import org.junit.Test

/** Editar, apagar, validade personalizada e os toques duplos nos botões de salvar. */
class EntryManagementUiTest : ScreenTestBase() {
    private fun openDetailOf(title: String) {
        launch()
        waitFor(title)
        rule.onNodeWithText(title).performClick()
        waitFor("Histórico", substring = true)
    }

    // --- editar ---

    @Test
    fun `editar um item muda nome usuario e validade sem mexer na senha nem no historico`() {
        openVaultWith(EntryDetails("GLPI", username = "maria", rotationDays = 60) to "Primeira#1")
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
        val before = entries().single()
        openDetailOf("GLPI")

        rule.onNodeWithContentDescription("Editar").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextReplacement("GLPI novo")
        rule.onNodeWithText("Usuário ou login").performTextReplacement("joao")
        rule.onNodeWithText("90 dias").performScrollTo().performClick()
        rule.onNodeWithText("Salvar").performClick()
        waitFor("GLPI novo")
        waitUntilGone("Validade da senha")

        val after = entries().single()
        assertEquals("GLPI novo", after.title)
        assertEquals("joao", after.username)
        assertEquals(90, after.rotationDays)
        assertEquals("Segunda#2", after.password)
        assertEquals(before.password, after.password)
        assertEquals(before.history, after.history)
        assertEquals(before.passwordSince, after.passwordSince)
        assertEquals(1, after.history.size)
    }

    @Test
    fun `a tela de edicao nao mostra o campo de senha`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openDetailOf("GLPI")

        rule.onNodeWithContentDescription("Editar").performClick()
        waitFor("Validade da senha")

        assertEquals(0, rule.onAllNodesWithText("Sugerir uma senha").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Senha").fetchSemanticsNodes().size)
    }

    @Test
    fun `editar sem nome deixa o botao salvar desligado`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openDetailOf("GLPI")
        rule.onNodeWithContentDescription("Editar").performClick()
        waitFor("Validade da senha")

        rule.onNodeWithText("Nome").performTextReplacement("")

        rule.onNodeWithText("Salvar").assertIsNotEnabled()
        assertEquals("GLPI", entries().single().title)
    }

    // --- apagar ---

    @Test
    fun `apagar um item pede confirmacao e some do cofre`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1", EntryDetails("Banco") to "Senha#2")
        openDetailOf("GLPI")

        rule.onNodeWithContentDescription("Apagar").performClick()
        waitFor("Apagar “GLPI”?")
        rule.onNodeWithText("Apagar").performClick()

        waitFor("Banco")
        waitUntilGone("Apagar “GLPI”?")
        assertEquals(listOf("Banco"), entries().map { it.title })
    }

    @Test
    fun `cancelar a confirmacao nao apaga o item`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openDetailOf("GLPI")

        rule.onNodeWithContentDescription("Apagar").performClick()
        waitFor("Apagar “GLPI”?")
        rule.onNodeWithText("Cancelar").performClick()

        waitUntilGone("Apagar “GLPI”?")
        rule.onNodeWithText("Histórico", substring = true).assertExists()
        assertEquals(listOf("GLPI"), entries().map { it.title })
    }

    @Test
    fun `apagar um registro do historico pede confirmacao e mantem a senha atual`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper {
            container.vault.changePassword(entries().single().id, "Segunda#2")
            container.vault.changePassword(entries().single().id, "Terceira#3")
        }
        openDetailOf("GLPI")
        waitFor("Histórico (2 senhas anteriores)")

        // A lista do histórico mostra a mais recente primeiro: apaga a de cima ("Segunda#2").
        rule.onAllNodesWithContentDescription("Apagar do histórico")[0].performScrollTo().performClick()
        waitFor("Apagar do histórico?")
        rule.onNodeWithText("Apagar").performClick()

        waitFor("Histórico (1 senha anterior)")
        val entry = entries().single()
        assertEquals("Terceira#3", entry.password)
        assertEquals(listOf("Primeira#1"), entry.history.map { it.password })
    }

    @Test
    fun `cancelar a confirmacao nao apaga o registro do historico`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
        openDetailOf("GLPI")

        rule.onNodeWithContentDescription("Apagar do histórico").performScrollTo().performClick()
        waitFor("Apagar do histórico?")
        rule.onNodeWithText("Cancelar").performClick()

        waitUntilGone("Apagar do histórico?")
        assertEquals(listOf("Primeira#1"), entries().single().history.map { it.password })
    }

    // --- validade personalizada ---

    private fun openNewEntryWithCustomRotation() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Senha").performTextInput("Primeira#Senha-1")
        rule.onNodeWithText("Outro").performScrollTo().performClick()
        waitFor("Validade em dias")
    }

    @Test
    fun `validade personalizada vazia nao deixa salvar`() {
        openNewEntryWithCustomRotation()

        rule.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun `validade personalizada zero nao deixa salvar`() {
        openNewEntryWithCustomRotation()

        rule.onNodeWithText("Validade em dias").performTextInput("0")

        rule.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun `validade personalizada acima do maximo nao deixa salvar`() {
        openNewEntryWithCustomRotation()

        rule.onNodeWithText("Validade em dias").performTextInput("3651")

        rule.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun `validade personalizada no maximo deixa salvar`() {
        openNewEntryWithCustomRotation()

        rule.onNodeWithText("Validade em dias").performTextInput("3650")

        rule.onNodeWithText("Salvar").assertIsEnabled()
    }

    @Test
    fun `validade personalizada de 45 dias salva`() {
        openNewEntryWithCustomRotation()

        rule.onNodeWithText("Validade em dias").performTextInput("45")
        rule.onNodeWithText("Salvar").assertIsEnabled()
        rule.onNodeWithText("Salvar").performClick()

        waitFor("Vence em 45 dias")
        assertEquals(45, entries().single().rotationDays)
    }

    // --- toques duplos ---

    @Test
    fun `dois toques seguidos em salvar cadastram um item so`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Senha").performTextInput("Primeira#Senha-1")

        // Segura a animação de saída: é nela que o segundo toque encontrava o botão livre.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Salvar").performClick()
        awaitSaved { entries().size == 1 }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("Salvar").performClick()
        rule.mainClock.autoAdvance = true

        waitFor("Senha atual")
        Thread.sleep(300)
        rule.waitForIdle()
        assertEquals(1, entries().size)
    }

    @Test
    fun `dois toques em salvar e copiar trocam a senha uma vez so e nao derrubam nada`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openDetailOf("GLPI")
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
        rule.onNodeWithText("Nova senha").performTextInput("Segunda#Senha-2")

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Salvar e copiar").performClick()
        awaitSaved { entries().single().history.size == 1 }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("Salvar e copiar").performClick()
        rule.mainClock.autoAdvance = true

        waitFor("Histórico (1 senha anterior)")
        Thread.sleep(300)
        rule.waitForIdle()
        val entry = entries().single()
        assertEquals("Segunda#Senha-2", entry.password)
        assertEquals(listOf("Primeira#1"), entry.history.map { it.password })
    }

    /** Espera, em tempo real, o trabalho em outra thread (a gravação do cofre) terminar. */
    private fun awaitSaved(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "a gravação não terminou" }
            Thread.sleep(20)
        }
    }

    // --- revelar ---

    @Test
    fun `no detalhe a senha atual e a do historico reveladas voltam a se ocultar sozinhas`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
        openDetailOf("GLPI")
        waitFor("Histórico (1 senha anterior)")
        // O primeiro "Mostrar" é o da senha atual; revelada, o que sobra é o do registro do histórico.
        rule.onAllNodesWithContentDescription("Mostrar")[0].performClick()
        waitFor("Segunda#2")
        rule.onAllNodesWithContentDescription("Mostrar")[0].performScrollTo().performClick()
        waitFor("Primeira#1")

        rule.mainClock.advanceTimeBy(REVEAL_MILLIS + 1_000)

        waitUntilGone("Segunda#2")
        waitUntilGone("Primeira#1")
    }
}

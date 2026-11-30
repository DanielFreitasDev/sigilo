package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Pedido do dono: ao trocar a senha o app sugere uma, e ele escolhe a dificuldade. Aqui o caminho
 * inteiro pela tela, na troca de senha de um item e na folha de sugestões do cadastro: abrir as
 * sugestões, mudar a dificuldade, ver a sugestão mudar, aplicar uma ao campo e salvar.
 */
class SuggestionDifficultyUiTest : SuggestionsTestBase() {
    private val symbols = PasswordGenerator.SYMBOLS

    private fun openChangePassword() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch()
        waitFor("GLPI")
        rule.onNodeWithText("GLPI").performClick()
        waitFor("Histórico", substring = true)
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
        awaitSuggestions(use)
    }

    private fun openNewEntrySuggestions() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Dificuldade")
        awaitSuggestions(use)
    }

    /** Confere o que cada nível promete: tamanho, símbolos e caracteres que se confundem (0/O, 1/l). */
    private fun assertLevelsChangeTheSuggestions() {
        // A tela abre na dificuldade Média: 16 caracteres, com símbolos.
        assertTrue(suggestedPasswords(use).all { it.length == 16 }, "Média: ${suggestedPasswords(use).map { it.length }}")
        var before = suggestedPasswords(use).toSet()

        chooseDifficulty("Fácil")
        awaitSuggestions(use) { list -> list.all { it.length == 12 } }
        assertTrue(suggestedPasswords(use).none { p -> p.any { it in symbols } }, "Fácil não leva símbolos")
        assertTrue(suggestedPasswords(use).none { p -> p.any { it in "O0oIl1" } }, "Fácil evita caracteres parecidos")
        assertTrue(suggestedPasswords(use).none { it in before }, "trocar o nível traz sugestões novas")
        before = suggestedPasswords(use).toSet()

        chooseDifficulty("Difícil")
        awaitSuggestions(use) { list -> list.all { it.length == 20 } }
        assertTrue(suggestedPasswords(use).all { p -> p.any { it in symbols } }, "Difícil leva símbolos")
        assertTrue(suggestedPasswords(use).none { it in before })
        before = suggestedPasswords(use).toSet()

        chooseDifficulty("Extrema")
        awaitSuggestions(use) { list -> list.all { it.length == 32 } }
        assertTrue(suggestedPasswords(use).all { p -> p.any { it in symbols } }, "Extrema leva símbolos")
        assertTrue(suggestedPasswords(use).none { it in before })

        chooseDifficulty("Média")
        awaitSuggestions(use) { list -> list.all { it.length == 16 } }
    }

    // --- troca de senha de um item ---

    @Test
    fun `na troca de senha cada nivel de dificuldade muda o tamanho e os tipos das sugestoes`() {
        openChangePassword()

        assertLevelsChangeTheSuggestions()
    }

    @Test
    fun `na troca de senha usar uma sugestao preenche a nova senha e salvar grava exatamente ela`() {
        openChangePassword()
        chooseDifficulty("Extrema")
        awaitSuggestions(use) { list -> list.all { it.length == 32 } }
        val chosen = suggestedPasswords(use)[1]

        pickSuggestion(use, 1)
        rule.onNodeWithText("Salvar e copiar").performClick()

        waitFor("Histórico (1 senha anterior)")
        val entry = entries().single()
        assertEquals(chosen, entry.password)
        assertNotEquals("Primeira#1", entry.password)
        assertEquals(listOf("Primeira#1"), entry.history.map { it.password })
        rule.waitUntil(15_000) { clipboardText() == chosen }
    }

    // --- cadastro: folha de sugestões ---

    @Test
    fun `no cadastro a folha de sugestoes muda de nivel e mostra sugestoes novas`() {
        openNewEntrySuggestions()

        assertLevelsChangeTheSuggestions()
    }

    @Test
    fun `no cadastro usar uma sugestao da folha fecha a folha e salvar grava exatamente ela`() {
        openNewEntrySuggestions()
        chooseDifficulty("Difícil")
        awaitSuggestions(use) { list -> list.all { it.length == 20 } }
        val chosen = suggestedPasswords(use)[2]

        pickSuggestion(use, 2)

        // A folha fecha e o campo "Senha" do cadastro fica preenchido: o medidor passa a mostrar a nota.
        waitUntilGone("Dificuldade")
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }
        rule.onNodeWithText("Salvar").performClick()

        waitFor("Senha atual")
        val entry = entries().single()
        assertEquals("Sistema", entry.title)
        assertEquals(chosen, entry.password)
    }
}

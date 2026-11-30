package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.strength.CrackSeconds
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.strength.StrengthLevel
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Pedidos do dono: mostrar a força da senha (P12) e quanto tempo levaria para quebrá-la (P13).
 * A nota e o tempo aparecem juntos e mudam quando a senha digitada muda.
 */
class StrengthDisplayUiTest : ScreenTestBase() {
    private val weak = "123456"
    private val strong = "kX9#mQ2\$vL7!pR4"
    private val crackTime = Regex("para quebrar$")

    private fun openNewEntry() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
    }

    private fun openChangePassword() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch()
        waitFor("GLPI")
        rule.onNodeWithText("GLPI").performClick()
        waitFor("Histórico", substring = true)
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
    }

    private fun assertNoStrengthShown() {
        assertTrue(!anyTextMatches(crackTime), "o medidor não devia mostrar tempo de quebra sem senha")
    }

    // --- cadastro ---

    @Test
    fun `no cadastro o medidor so aparece depois de digitar a senha`() {
        openNewEntry()

        assertNoStrengthShown()
    }

    @Test
    fun `no cadastro uma senha fraca mostra nota muito fraca e menos de um segundo para quebrar`() {
        openNewEntry()

        rule.onNodeWithText("Senha").performTextInput(weak)

        waitFor("Muito fraca")
        waitFor("menos de 1 segundo para quebrar")
    }

    @Test
    fun `no cadastro trocar a senha fraca por uma forte muda a nota e o tempo`() {
        openNewEntry()
        rule.onNodeWithText("Senha").performTextInput(weak)
        waitFor("Muito fraca")
        waitFor("menos de 1 segundo para quebrar")

        rule.onNodeWithText("Senha").performTextReplacement(strong)

        waitFor("Excelente")
        waitFor("2 mil anos para quebrar")
        waitUntilGone("Muito fraca")
        waitUntilGone("menos de 1 segundo para quebrar")
    }

    @Test
    fun `no cadastro apagar a senha tira o medidor`() {
        openNewEntry()
        rule.onNodeWithText("Senha").performTextInput(weak)
        waitFor("Muito fraca")

        rule.onNodeWithText("Senha").performTextReplacement("")

        rule.waitUntil(15_000) { !anyTextMatches(crackTime) }
    }

    // --- troca de senha ---

    @Test
    fun `na troca de senha a senha nova fraca e a forte mostram notas diferentes`() {
        openChangePassword()
        // As quatro sugestões da tela também têm medidor ("Excelente"); o do campo é o quinto.
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Excelente").fetchSemanticsNodes().size == 4 }
        rule.onNodeWithText("Nova senha").performTextInput(weak)
        waitFor("Muito fraca")
        waitFor("menos de 1 segundo para quebrar")

        rule.onNodeWithText("Nova senha").performTextReplacement(strong)

        waitUntilGone("Muito fraca")
        waitUntilGone("menos de 1 segundo para quebrar")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Excelente").fetchSemanticsNodes().size == 5 }
    }

    // --- detalhe do item ---

    @Test
    fun `o detalhe de um item com senha fraca mostra a nota e o tempo de quebra`() {
        openVaultWith(EntryDetails("Sistema antigo") to weak)
        launch()
        waitFor("Sistema antigo")
        rule.onNodeWithText("Sistema antigo").performClick()

        waitFor("Muito fraca")
        waitFor("menos de 1 segundo para quebrar")
    }

    // --- o texto do tempo em cada faixa, direto no medidor ---

    private fun strength(offlineSlowHash: Double, level: StrengthLevel = StrengthLevel.of(offlineSlowHash)) =
        PasswordStrength(level, 0.0, CrackSeconds(0.0, 0.0, offlineSlowHash, 0.0), warning = null, suggestion = null)

    @Test
    fun `o medidor escreve o tempo de quebra de cada faixa por extenso`() {
        val year = 365.25 * 24 * 3600
        val expected = listOf(
            0.5 to "menos de 1 segundo para quebrar",
            1.0 to "1 segundo para quebrar",
            30.0 to "30 segundos para quebrar",
            90.0 to "1 minuto para quebrar",
            3_600.0 * 5 to "5 horas para quebrar",
            86_400.0 * 12 to "12 dias para quebrar",
            86_400.0 * 190 to "6 meses para quebrar",
            40 * year to "40 anos para quebrar",
            350 * year to "3 séculos para quebrar",
            12_300 * year to "12 mil anos para quebrar",
            40.9e6 * year to "40 milhões de anos para quebrar",
            2.5e9 * year to "2 bilhões de anos para quebrar",
            1e30 to "mais que a idade do universo para quebrar"
        )
        var shown by mutableStateOf(strength(expected.first().first))
        rule.setContent { SigiloTheme { StrengthMeter(shown) } }

        for ((seconds, text) in expected) {
            shown = strength(seconds)
            rule.waitForIdle()
            rule.onNodeWithText(text).assertExistsOrFail("para $seconds s esperava \"$text\"; na tela: ${texts()}")
        }
    }

    @Test
    fun `o medidor escreve a nota de cada nivel`() {
        val labels = mapOf(
            StrengthLevel.VERY_WEAK to "Muito fraca",
            StrengthLevel.WEAK to "Fraca",
            StrengthLevel.FAIR to "Razoável",
            StrengthLevel.STRONG to "Forte",
            StrengthLevel.EXCELLENT to "Excelente"
        )
        var shown by mutableStateOf(strength(1.0, StrengthLevel.VERY_WEAK))
        rule.setContent { SigiloTheme { StrengthMeter(shown) } }

        for ((level, label) in labels) {
            shown = strength(1.0, level)
            rule.waitForIdle()
            rule.onNodeWithText(label).assertExistsOrFail("nível $level devia mostrar \"$label\"; na tela: ${texts()}")
        }
    }

    @Test
    fun `o medidor sem senha nao mostra nota nem tempo`() {
        rule.setContent { SigiloTheme { StrengthMeter(null) } }

        assertNoStrengthShown()
        assertTrue(texts().isEmpty(), "texto inesperado: ${texts()}")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsOrFail(message: String) {
        try {
            assertExists()
        } catch (e: AssertionError) {
            throw AssertionError(message, e)
        }
    }
}

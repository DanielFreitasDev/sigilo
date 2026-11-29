package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import kotlin.test.assertFalse
import org.junit.Test
import org.robolectric.annotation.GraphicsMode

/**
 * Com a fonte do sistema no dobro do tamanho, os rótulos curtos que dividem uma faixa em partes
 * iguais (legendas do resumo, opções de um seletor) têm de aparecer inteiros. Não há como rolar
 * para ler o resto de um rótulo cortado.
 *
 * Modo gráfico nativo: no modo padrão do Robolectric a largura das letras é inventada, e a medida
 * do texto não diria nada sobre o aparelho.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeFontUiTest : ScreenTestBase() {
    private fun assertWhole(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        // "didOverflowWidth" não serve aqui: num texto com reticências ele compara com a largura
        // oferecida, e acusa corte até quando sobra espaço. Compara-se a largura que o texto pede.
        val wanted = layout.multiParagraph.maxIntrinsicWidth
        val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
        val cut = wanted > layout.size.width + 0.5f || layout.didOverflowHeight || ellipsized
        assertFalse(
            cut,
            "\"$label\" aparece cortado com a fonte em 200% (pede $wanted x ${layout.multiParagraph.height} px, tem ${layout.size}, reticências=$ellipsized)"
        )
    }

    @Test
    fun `com a fonte em 200 por cento as legendas do resumo do cofre aparecem inteiras`() {
        openVaultWith(EntryDetails("Banco", rotationDays = 30) to "Senha#1", EntryDetails("E-mail") to "Outra#Senha-2")
        launch(fontScale = 2f)
        waitFor("Seu cofre")

        listOf("senhas", "vencendo", "vencidas").forEach(::assertWhole)
    }

    @Test
    fun `com a fonte em 200 por cento as opcoes dos seletores aparecem inteiras`() {
        openVaultWith()
        launch(fontScale = 2f)
        waitFor("Seu cofre está vazio")

        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        listOf("Aleatória", "Com palavra", "Fácil", "Média", "Difícil", "Extrema").forEach(::assertWhole)

        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Tema")
        listOf("Sistema", "Claro", "Escuro").forEach(::assertWhole)
    }
}

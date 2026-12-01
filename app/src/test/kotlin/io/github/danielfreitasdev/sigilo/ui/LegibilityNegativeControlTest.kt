package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.TOP_VEIL_TAG
import io.github.danielfreitasdev.sigilo.ui.theme.DarkScheme
import io.github.danielfreitasdev.sigilo.ui.theme.LightScheme
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Controle negativo do teste de legibilidade por pixels (pedido P26: letra preta sobre fundo escuro).
 *
 * `LegibilityScreensTest` só prova alguma coisa se `assertLegible` de fato FALHA diante do defeito
 * que motivou o pedido. Aqui o defeito é desenhado de propósito, e o teste exige que a medição o
 * reprove, e que continue aprovando o texto certo (senão ela reprovaria tudo e nada diria).
 */
abstract class LegibilityNegativeControl(private val theme: ThemeMode, private val wrongColor: Color) : LegibilityTestBase(theme) {
    private val scheme get() = if (theme == ThemeMode.DARK) DarkScheme else LightScheme

    /** Quatro linhas de texto sobre o fundo do tema; [color] `null` deixa a cor para o tema (o caso normal). */
    @Composable
    private fun Lines(color: Color?) {
        Column(Modifier.fillMaxSize().background(scheme.background).padding(16.dp)) {
            repeat(4) { index ->
                if (color == null) {
                    Text("Linha de texto número $index")
                } else {
                    Text("Linha de texto número $index", color = color)
                }
            }
        }
    }

    private fun show(color: Color?) = rule.setContent { SigiloTheme(theme) { Lines(color) } }

    /**
     * Oito linhas numa área que rola, como nas telas de verdade. Com [veil], dentro do
     * `FloatingScaffold`, que desenha o véu do alto por cima do começo da área.
     */
    private fun showScrolled(color: Color, veil: Boolean) = rule.setContent {
        SigiloTheme(theme) {
            val lines: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.fillMaxSize().background(scheme.background).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    repeat(8) { index -> Text("Linha de texto número $index", color = color) }
                }
            }
            if (veil) FloatingScaffold(onBack = null) { padding -> lines(Modifier.padding(padding)) } else lines(Modifier)
        }
    }

    private fun assertRejected(screen: String): AssertionError {
        val failure = assertFailsWith<AssertionError> { assertLegible(screen, minimumTexts = 4) }
        assertTrue(
            "abaixo de" in failure.message.orEmpty(),
            "a falha devia dizer que o contraste ficou abaixo do mínimo: ${failure.message}"
        )
        return failure
    }

    @Test
    fun `texto sem cor definida usa a cor do tema e passa`() {
        show(null)

        assertLegible("controle positivo", minimumTexts = 4)
    }

    @Test
    fun `texto com a cor secundaria do tema passa`() {
        show(scheme.onSurfaceVariant)

        assertLegible("controle positivo secundário", minimumTexts = 4)
    }

    @Test
    fun `texto com a cor oposta ao fundo do tema e reprovado`() {
        // Escuro: preto sobre quase preto. Claro: branco sobre quase branco. Perto de 1:1 nos dois.
        show(wrongColor)

        val failure = assertRejected("controle negativo")

        assertTrue("Linha de texto número 0" in failure.message.orEmpty(), "a falha devia nomear o texto: ${failure.message}")
    }

    @Test
    fun `texto ilegivel numa area que rola tambem e reprovado`() {
        // Sem véu nenhum na tela, nada no alto é descontado: a regra do véu não pode servir de desculpa.
        showScrolled(wrongColor, veil = false)

        val failure = assertRejected("controle negativo com rolagem")

        assertTrue("Linha de texto número 0" in failure.message.orEmpty(), "a primeira linha devia ser medida: ${failure.message}")
    }

    @Test
    fun `texto ilegivel logo abaixo do veu do alto tambem e reprovado`() {
        showScrolled(wrongColor, veil = true)
        // A primeira linha começa por baixo do véu e termina abaixo dele: só a parte de baixo é medida,
        // e ela basta para reprovar. Se a linha fosse descartada inteira, o véu esconderia um defeito.
        val veilBottom = rule.onNodeWithTag(TOP_VEIL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom
        val first = rule.onNodeWithText("Linha de texto número 0").fetchSemanticsNode().boundsInRoot
        assertTrue(
            first.top < veilBottom && first.bottom - veilBottom > first.height / 2,
            "a primeira linha devia começar sob o véu: $first, véu até $veilBottom"
        )

        val failure = assertRejected("controle negativo sob o véu")

        for (line in listOf(0, 1)) {
            assertTrue("Linha de texto número $line" in failure.message.orEmpty(), "a linha $line devia ser medida: ${failure.message}")
        }
    }

    @Test
    fun `um controle fixo e alto no pe nao tira da medida o que rola acima da zona do pe`() {
        // Um botão transparente que ocupa os 60% de baixo da tela, com o rótulo no pé. A faixa do pé
        // começa no topo do botão, mas nunca acima da zona do pé: o texto que rola entre o topo do
        // botão e essa zona continua sendo medido e, ilegível, é reprovado.
        rule.setContent {
            SigiloTheme(theme) {
                Box(Modifier.fillMaxSize().background(scheme.background)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        Spacer(Modifier.height(500.dp))
                        repeat(4) { index -> Text("Linha de texto número $index", color = wrongColor) }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.6f).clickable {}) {
                        Text("Rótulo no pé", Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                    }
                }
            }
        }
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val buttonTop = rule.onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot.top
        val first = rule.onNodeWithText("Linha de texto número 0").fetchSemanticsNode().boundsInRoot
        val last = rule.onNodeWithText("Linha de texto número 3").fetchSemanticsNode().boundsInRoot
        assertTrue(
            first.top > buttonTop && last.bottom < screen.height * 0.7f - 40,
            "as linhas deviam ficar entre o topo do botão ($buttonTop) e a zona do pé: $first, $last"
        )

        val failure = assertRejected("controle negativo com um controle alto no pé")

        assertTrue(
            "Linha de texto número 0" in failure.message.orEmpty(),
            "as linhas acima da zona do pé deviam ser medidas: ${failure.message}"
        )
    }

    @Test
    fun `texto legivel numa area que rola sob o veu passa`() {
        showScrolled(scheme.onSurface, veil = true)

        assertLegible("controle positivo sob o véu", minimumTexts = 6)
    }

    @Test
    fun `texto de contraste baixo porem visivel tambem e reprovado`() {
        // Um cinza que quase some no fundo do tema (cerca de 1,5:1 a 2:1): mostra que o corte não é só "preto".
        show(if (theme == ThemeMode.DARK) Color(0xFF3A413E) else Color(0xFFCDD2CE))

        assertRejected("controle de contraste baixo")
    }
}

class LegibilityNegativeControlDarkTest : LegibilityNegativeControl(ThemeMode.DARK, Color.Black) {
    @Test
    fun `o defeito original sem a cor padrao do tema deixa o texto preto e e reprovado`() {
        // Na 1.0.0 o tema não publicava LocalContentColor: texto sem cor, fora de um Surface, saía com o
        // preto padrão do Compose. Aqui o MaterialTheme cru (sem o SigiloTheme) recria essa situação.
        rule.setContent {
            MaterialTheme(colorScheme = DarkScheme) {
                Column(Modifier.fillMaxSize().background(DarkScheme.background).padding(16.dp)) {
                    repeat(4) { Text("Linha de texto número $it") }
                }
            }
        }

        val failure = assertFailsWith<AssertionError> { assertLegible("defeito original", minimumTexts = 4) }

        assertTrue("abaixo de" in failure.message.orEmpty(), "falha inesperada: ${failure.message}")
    }
}

class LegibilityNegativeControlLightTest : LegibilityNegativeControl(ThemeMode.LIGHT, Color.White)

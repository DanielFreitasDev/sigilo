package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.data.ThemeMode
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

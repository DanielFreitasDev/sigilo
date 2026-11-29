package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import io.github.danielfreitasdev.sigilo.testing.Contrast
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Confere, para os dois temas, que todo par texto/fundo declarado em [contrastPairs] atinge o
 * contraste mínimo da WCAG. Roda na JVM, sem tela.
 */
class ThemeContrastTest {
    private fun describe(pair: ContrastPair, ratio: Double) =
        "${pair.name}: contraste %.2f:1, exigido %.1f:1".format(java.util.Locale.ROOT, ratio, pair.minimum)

    private fun failures(scheme: ColorScheme, sigilo: SigiloColors): List<String> = contrastPairs(scheme, sigilo).mapNotNull { pair ->
        val ratio = Contrast.ratio(pair.foreground, pair.background)
        if (ratio < pair.minimum) describe(pair, ratio) else null
    }

    @Test
    fun `o medidor de contraste da WCAG da 21 para preto sobre branco`() {
        assertEquals(21.0, Contrast.ratio(0x000000, 0xFFFFFF), 1e-9)
        assertEquals(21.0, Contrast.ratio(0xFFFFFF, 0x000000), 1e-9)
    }

    @Test
    fun `o medidor de contraste da 1 para cores iguais`() {
        assertEquals(1.0, Contrast.ratio(0x808080, 0x808080), 1e-9)
        assertEquals(1.0, Contrast.ratio(0x0B0D0C, 0x0B0D0C), 1e-9)
    }

    @Test
    fun `o medidor reproduz um valor conhecido da WCAG`() {
        // #767676 sobre branco é o cinza mais claro que passa em 4,5:1 (4,54:1).
        assertEquals(4.54, Contrast.ratio(0x767676, 0xFFFFFF), 0.01)
    }

    @Test
    fun `o medidor acusa texto preto sobre o fundo escuro do tema`() {
        // É o defeito que motivou o redesenho: texto preto no fundo escuro.
        val ratio = Contrast.ratio(Color.Black, DarkScheme.background)

        assertTrue(ratio < 1.2, "preto sobre o fundo escuro deveria dar quase 1:1, deu $ratio")
    }

    @Test
    fun `o tema escuro tem contraste suficiente em todos os pares`() {
        val failed = failures(DarkScheme, DarkSigiloColors)

        assertTrue(failed.isEmpty(), "Pares abaixo do mínimo no tema escuro:\n" + failed.joinToString("\n"))
    }

    @Test
    fun `o tema claro tem contraste suficiente em todos os pares`() {
        val failed = failures(LightScheme, LightSigiloColors)

        assertTrue(failed.isEmpty(), "Pares abaixo do mínimo no tema claro:\n" + failed.joinToString("\n"))
    }

    @Test
    fun `a lista de pares nao esta vazia e traz texto e grafico nos dois temas`() {
        for ((scheme, sigilo) in listOf(DarkScheme to DarkSigiloColors, LightScheme to LightSigiloColors)) {
            val pairs = contrastPairs(scheme, sigilo)

            assertTrue(pairs.size > 50, "poucos pares: ${pairs.size}")
            assertTrue(pairs.any { it.minimum == 4.5 }, "faltam pares de texto")
            assertTrue(pairs.any { it.minimum == 3.0 }, "faltam pares gráficos")
        }
    }

    @Test
    fun `a mensagem de falha diz o par o contraste obtido e o exigido`() {
        val pair = ContrastPair("cinza sobre cinza", Color(0xFF808080), Color(0xFF858585), 4.5)
        val ratio = Contrast.ratio(pair.foreground, pair.background)

        val message = describe(pair, ratio)

        assertTrue(ratio < pair.minimum)
        assertEquals("cinza sobre cinza: contraste 1.07:1, exigido 4.5:1", message)
    }
}

package io.github.danielfreitasdev.sigilo.testing

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * O medidor de pixels que sustenta `LegibilityScreensTest`, testado sozinho com imagens sintéticas:
 * ele precisa dar cerca de 1:1 para texto preto no fundo escuro do tema, e um valor alto para o texto certo.
 */
class TextLegibilityTest {
    private val darkBackground = 0x0B0D0C
    private val lightBackground = 0xF5F6F4
    private val opaque = 0xFF000000.toInt()

    /** Uma "imagem" de 100 pixels: [textPixels] com a cor do texto e o resto com a do fundo. */
    private fun image(background: Int, text: Int, textPixels: Int = 12): IntArray =
        IntArray(100) { if (it < textPixels) opaque or text else opaque or background }

    @Test
    fun `texto preto sobre o fundo escuro do tema da quase 1 para 1`() {
        val reading = TextLegibility.read(image(darkBackground, 0x000000))

        assertTrue(reading.ratio < 1.2, "deveria acusar o defeito, deu ${reading.ratio}")
        assertEquals(darkBackground, reading.background)
        assertEquals(0x000000, reading.foreground)
    }

    @Test
    fun `texto branco sobre o fundo claro do tema da quase 1 para 1`() {
        val reading = TextLegibility.read(image(lightBackground, 0xFFFFFF))

        assertTrue(reading.ratio < 1.2, "deveria acusar o defeito, deu ${reading.ratio}")
    }

    @Test
    fun `o texto certo sobre cada fundo tem contraste alto`() {
        assertTrue(TextLegibility.read(image(darkBackground, 0xECEFED)).ratio > 10)
        assertTrue(TextLegibility.read(image(lightBackground, 0x111412)).ratio > 10)
    }

    @Test
    fun `a cor de fundo e a mais frequente e a do texto a que mais contrasta`() {
        // Bordas suavizadas: pixels de cores intermediárias não podem ser tomados pelo texto.
        val pixels = IntArray(100) { opaque or darkBackground }
        pixels[0] = opaque or 0x7A847F
        pixels[1] = opaque or 0xECEFED
        pixels[2] = opaque or 0x4B514E

        val reading = TextLegibility.read(pixels)

        assertEquals(darkBackground, reading.background)
        assertEquals(0xECEFED, reading.foreground)
    }

    @Test
    fun `uma regiao so de fundo da exatamente 1 para 1`() {
        val reading = TextLegibility.read(IntArray(64) { opaque or darkBackground })

        assertEquals(1.0, reading.ratio, 1e-9)
    }

    @Test
    fun `o canal alfa e ignorado`() {
        val pixels = IntArray(100) { if (it < 10) 0x00000000 else 0x000B0D0C }

        val reading = TextLegibility.read(pixels)

        assertEquals(darkBackground, reading.background)
        assertTrue(reading.ratio < 1.2)
    }
}

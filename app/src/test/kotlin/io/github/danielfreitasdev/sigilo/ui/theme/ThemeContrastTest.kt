package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import io.github.danielfreitasdev.sigilo.testing.Contrast
import kotlin.math.roundToInt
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

    // --- window_background: o fundo antes de o Compose desenhar (tela de abertura) ---

    private fun resourceColor(file: String): Int {
        // O diretório de trabalho dos testes do módulo é o próprio app/.
        val text = java.io.File("src/main/res/$file").readText()
        val hex =
            checkNotNull(Regex("""name="window_background">#([0-9A-Fa-f]{6})</color>""").find(text)) {
                "window_background não achada em $file"
            }
        return hex.groupValues[1].toInt(16)
    }

    @Test
    fun `o fundo da janela no tema claro e o fundo do tema`() {
        assertEquals(LightScheme.background.toRgb(), resourceColor("values/colors.xml"))
    }

    @Test
    fun `o fundo da janela no tema escuro e o fundo do tema`() {
        assertEquals(DarkScheme.background.toRgb(), resourceColor("values-night/colors.xml"))
    }

    private fun Color.toRgb(): Int = (red * 255).roundToInt() shl 16 or ((green * 255).roundToInt() shl 8) or (blue * 255).roundToInt()

    // --- identidade: uma cor de marca, âmbar para atenção, vermelho para perigo (P28) ---

    private enum class Family { JADE, AMBER, RED, ORANGE, LIME }

    /** Matiz em graus (0 a 360) e saturação (0 a 1) de uma cor. */
    private fun hueAndSaturation(color: Color): Pair<Double, Double> {
        val r = color.red.toDouble()
        val g = color.green.toDouble()
        val b = color.blue.toDouble()
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        if (delta == 0.0) return 0.0 to 0.0
        val hue = when (max) {
            r -> ((g - b) / delta).mod(6.0)
            g -> (b - r) / delta + 2
            else -> (r - g) / delta + 4
        } * 60
        return hue to delta / max
    }

    /** A que família de cor pertence [color]; `null` para neutros (quase sem saturação) e [Family] para os outros. */
    private fun familyOf(color: Color): Result<Family?> {
        val (hue, saturation) = hueAndSaturation(color)
        if (saturation < 0.10) return Result.success(null)
        val family = when {
            hue >= 345 || hue < 12 -> Family.RED

            hue < 32 -> Family.ORANGE

            hue < 52 -> Family.AMBER

            hue in 70.0..100.0 -> Family.LIME

            hue in 135.0..175.0 -> Family.JADE

            else -> return Result.failure(
                IllegalStateException("matiz %.0f° fora da paleta (saturação %.2f)".format(java.util.Locale.ROOT, hue, saturation))
            )
        }
        return Result.success(family)
    }

    private fun schemeRoles(scheme: ColorScheme): Map<String, Color> = mapOf(
        "primary" to scheme.primary, "onPrimary" to scheme.onPrimary, "primaryContainer" to scheme.primaryContainer,
        "onPrimaryContainer" to scheme.onPrimaryContainer, "inversePrimary" to scheme.inversePrimary,
        "secondary" to scheme.secondary, "onSecondary" to scheme.onSecondary, "secondaryContainer" to scheme.secondaryContainer,
        "onSecondaryContainer" to scheme.onSecondaryContainer, "tertiary" to scheme.tertiary, "onTertiary" to scheme.onTertiary,
        "tertiaryContainer" to scheme.tertiaryContainer, "onTertiaryContainer" to scheme.onTertiaryContainer,
        "error" to scheme.error, "onError" to scheme.onError, "errorContainer" to scheme.errorContainer,
        "onErrorContainer" to scheme.onErrorContainer, "background" to scheme.background, "onBackground" to scheme.onBackground,
        "surface" to scheme.surface, "onSurface" to scheme.onSurface, "surfaceVariant" to scheme.surfaceVariant,
        "onSurfaceVariant" to scheme.onSurfaceVariant, "surfaceDim" to scheme.surfaceDim, "surfaceBright" to scheme.surfaceBright,
        "surfaceContainerLowest" to scheme.surfaceContainerLowest, "surfaceContainerLow" to scheme.surfaceContainerLow,
        "surfaceContainer" to scheme.surfaceContainer, "surfaceContainerHigh" to scheme.surfaceContainerHigh,
        "surfaceContainerHighest" to scheme.surfaceContainerHighest, "outline" to scheme.outline,
        "outlineVariant" to scheme.outlineVariant, "inverseSurface" to scheme.inverseSurface,
        "inverseOnSurface" to scheme.inverseOnSurface, "surfaceTint" to scheme.surfaceTint
    )

    private fun sigiloRoles(sigilo: SigiloColors): Map<String, Color> = buildMap {
        put("warning", sigilo.warning)
        put("warningContainer", sigilo.warningContainer)
        put("onWarningContainer", sigilo.onWarningContainer)
        put("passwordDigit", sigilo.passwordDigit)
        put("passwordSymbol", sigilo.passwordSymbol)
        put("sealInk", sigilo.sealInk)
        sigilo.seal.forEachIndexed { i, c -> put("seal[$i]", c) }
        put("glass", sigilo.glass)
        put("glassEdge", sigilo.glassEdge)
    }

    private fun palettes() = listOf(
        Triple("escuro", DarkScheme, DarkSigiloColors),
        Triple("claro", LightScheme, LightSigiloColors)
    )

    @Test
    fun `todo papel de cor da paleta e neutro ou da familia da marca do ambar ou do vermelho`() {
        val foreign = mutableListOf<String>()
        for ((name, scheme, sigilo) in palettes()) {
            for ((role, color) in schemeRoles(scheme) + sigiloRoles(sigilo)) {
                val family = familyOf(color).getOrElse { error ->
                    foreign += "tema $name, $role: ${error.message}"
                    continue
                }
                if (family != null &&
                    family !in setOf(Family.JADE, Family.AMBER, Family.RED)
                ) {
                    foreign += "tema $name, $role: família $family"
                }
            }
        }

        assertTrue(
            foreign.isEmpty(),
            "Cor de destaque nova na paleta. O dono pediu uma cor de marca (jade), âmbar para atenção e vermelho " +
                "para perigo: se a nova cor foi decidida, ensine a família a este teste.\n" + foreign.joinToString("\n")
        )
    }

    @Test
    fun `a escala da nota de forca vai do vermelho ao jade passando por laranja ambar e limao`() {
        for ((name, _, sigilo) in palettes()) {
            val families = sigilo.strength.map { familyOf(it).getOrThrow() }

            assertEquals(
                listOf(Family.RED, Family.ORANGE, Family.AMBER, Family.LIME, Family.JADE),
                families,
                "escala de força do tema $name"
            )
        }
    }

    @Test
    fun `laranja e limao so existem na escala da nota de forca`() {
        val misplaced = mutableListOf<String>()
        for ((name, scheme, sigilo) in palettes()) {
            for ((role, color) in schemeRoles(scheme) + sigiloRoles(sigilo)) {
                val family = familyOf(color).getOrNull()
                if (family == Family.ORANGE || family == Family.LIME) misplaced += "tema $name, $role"
            }
        }

        assertEquals(emptyList(), misplaced)
    }

    @Test
    fun `no total a paleta tem cinco matizes de destaque`() {
        for ((name, scheme, sigilo) in palettes()) {
            val all = schemeRoles(scheme) + sigiloRoles(sigilo) + sigilo.strength.mapIndexed { i, c -> "strength[$i]" to c }
            val families = all.values.mapNotNull { familyOf(it).getOrThrow() }.toSet()

            assertEquals(Family.entries.toSet(), families, "matizes de destaque do tema $name")
        }
    }

    @Test
    fun `a familia da marca no tema escuro e a do claro e o jade e o vermelho e o amber sao distintos`() {
        for ((_, scheme, sigilo) in palettes()) {
            assertEquals(Family.JADE, familyOf(scheme.primary).getOrThrow())
            assertEquals(Family.RED, familyOf(scheme.error).getOrThrow())
            assertEquals(Family.AMBER, familyOf(sigilo.warning).getOrThrow())
        }
    }
}

package io.github.danielfreitasdev.sigilo.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.testing.TextLegibility
import kotlin.math.roundToInt
import kotlin.test.assertTrue
import org.robolectric.annotation.GraphicsMode

/**
 * Legibilidade medida na imagem: renderiza a tela de verdade (gráficos nativos do Robolectric),
 * recorta a região de cada texto habilitado e exige contraste de 3:1 entre o texto e o fundo.
 *
 * O limite é 3:1 e não 4,5:1 porque a suavização das bordas reduz o pico de cor em letras finas;
 * texto preto sobre fundo escuro dá perto de 1:1 e é pego com folga. Texto desabilitado fica de
 * fora, porque a própria norma o isenta. A paleta em si é conferida a 4,5:1 por [ThemeContrastTest].
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class LegibilityTestBase(private val themeMode: ThemeMode) : ScreenTestBase() {
    protected fun launchThemed(pickers: BackupPickers? = null) = launch(pickers, themeMode)

    private class Candidate(val text: String, val bounds: Rect, val inScroll: Boolean, val root: Int)

    private class Sample(val candidate: Candidate, val reading: TextLegibility.Reading)

    /**
     * Confere todos os textos habilitados de todas as janelas abertas (a principal e as de diálogos
     * e folhas).
     *
     * Texto que rola por baixo da navegação ou do botão presos ao pé da tela não é medido: ele fica
     * encoberto de propósito, e o que se vê ali é a barra, não o texto.
     *
     * @param minimumTexts quantos textos medidos, no mínimo, a tela deve ter: impede o teste de
     * "passar" porque não mediu nada.
     */
    protected fun assertLegible(screen: String, minimumTexts: Int = 3) {
        rule.waitForIdle()
        val roots = rule.onAllNodes(isRoot(), useUnmergedTree = true)
        val rootNodes = roots.fetchSemanticsNodes()
        val bitmaps = rootNodes.indices.map { index ->
            if (index == 0) {
                roots[index].captureToImage().asAndroidBitmap().let { image ->
                    if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image
                }
            } else {
                drawWindow(rootNodes[index])
            }
        }
        val candidates = mutableListOf<Candidate>()
        rootNodes.forEachIndexed { index, node -> collect(node, disabled = false, inScroll = false, index, candidates) }

        val samples = mutableListOf<Sample>()
        var covered = 0
        candidates.forEach { c ->
            val bitmap = bitmaps[c.root]
            val bounds = c.bounds
            val inside = bounds.left >= 0f && bounds.top >= 0f && bounds.right <= bitmap.width && bounds.bottom <= bitmap.height
            if (!inside || bounds.width < MIN_SIDE || bounds.height < MIN_SIDE) return@forEach
            // O topo da faixa presa ao pé: o texto mais alto que não rola, na parte de baixo da janela principal.
            val chromeTop = chromeTop(candidates, c.root, bitmap.height)
            if (c.inScroll && chromeTop != null && bounds.bottom > chromeTop) {
                covered++
                return@forEach
            }
            TextLegibility.read(
                bitmap,
                bounds.left.roundToInt(),
                bounds.top.roundToInt(),
                bounds.right.roundToInt(),
                bounds.bottom.roundToInt()
            )
                ?.let { samples += Sample(c, it) }
        }

        assertTrue(samples.size >= minimumTexts, "$screen: só ${samples.size} textos medidos (mínimo $minimumTexts)")
        val worst = samples.minBy { it.reading.ratio }
        println(
            String.format(
                java.util.Locale.ROOT,
                "legibilidade %s (%s): %d textos medidos, %d encobertos pela faixa do pé, %d janelas, pior %.2f:1 (\"%s\")",
                screen,
                themeMode.name,
                samples.size,
                covered,
                rootNodes.size,
                worst.reading.ratio,
                worst.candidate.text.take(30)
            )
        )
        val failures = samples.filter { it.reading.ratio < MINIMUM_RATIO }
        assertTrue(
            failures.isEmpty(),
            String.format(
                java.util.Locale.ROOT,
                "%s (%s): %d de %d textos abaixo de %.1f:1",
                screen,
                themeMode.name,
                failures.size,
                samples.size,
                MINIMUM_RATIO
            ) +
                failures.joinToString("") {
                    String.format(
                        java.util.Locale.ROOT,
                        "\n  \"%s\": %.2f:1 (texto #%06X sobre fundo #%06X) janela %d, região %s",
                        it.candidate.text.take(40),
                        it.reading.ratio,
                        it.reading.foreground,
                        it.reading.background,
                        it.candidate.root,
                        it.candidate.bounds
                    )
                }
        )
    }

    /**
     * Desenha a janela de um diálogo ou folha. `captureToImage` de uma janela que não é a principal
     * devolve o conteúdo da janela principal no tamanho dela, então aqui a view do Compose da própria
     * janela é desenhada direto num bitmap.
     */
    @OptIn(InternalComposeUiApi::class)
    private fun drawWindow(node: SemanticsNode): Bitmap {
        val view = checkNotNull((node.root as? ViewRootForTest)?.view) { "janela sem view do Compose" }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun chromeTop(candidates: List<Candidate>, root: Int, height: Int): Float? = candidates
        .filter { it.root == root && !it.inScroll && it.bounds.top > height * CHROME_ZONE }
        .minOfOrNull { it.bounds.top }
        ?.minus(CHROME_MARGIN_PX)

    private fun collect(node: SemanticsNode, disabled: Boolean, inScroll: Boolean, root: Int, into: MutableList<Candidate>) {
        val isDisabled = disabled || node.config.contains(SemanticsProperties.Disabled)
        val scrolls = inScroll || node.config.contains(SemanticsProperties.VerticalScrollAxisRange)
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        val hidden = node.config.contains(SemanticsProperties.HideFromAccessibility)
        if (!isDisabled && !hidden && text.isNotBlank() && node.children.isEmpty()) {
            into += Candidate(text, node.boundsInRoot, scrolls, root)
        }
        for (child in node.children) collect(child, isDisabled, scrolls, root, into)
    }

    private companion object {
        const val MINIMUM_RATIO = 3.0
        const val MIN_SIDE = 4f
        const val CHROME_ZONE = 0.7f
        const val CHROME_MARGIN_PX = 60f
    }
}

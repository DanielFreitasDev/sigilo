package io.github.danielfreitasdev.sigilo.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.testing.TextLegibility
import io.github.danielfreitasdev.sigilo.ui.components.TOP_VEIL_TAG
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

    /**
     * @property fullHeight a altura do texto inteiro; [bounds] é só a parte que a rolagem deixa à vista.
     * @property controlTop o topo do botão ou da aba em que o texto está, se estiver em algum.
     */
    private class Candidate(
        val text: String,
        val bounds: Rect,
        val fullHeight: Int,
        val controlTop: Float?,
        val inScroll: Boolean,
        val root: Int
    )

    private class Sample(val candidate: Candidate, val reading: TextLegibility.Reading)

    /**
     * Confere todos os textos habilitados de todas as janelas abertas (a principal e as de diálogos
     * e folhas).
     *
     * Três situações em que o que se vê não é o texto. Todas valem só para texto dentro de uma área
     * de rolagem; texto fixo é sempre medido inteiro:
     * - o que rola por baixo da navegação ou do botão presos ao pé da tela fica encoberto de
     *   propósito, e o que se vê ali é a barra: não é medido;
     * - o que rola por baixo do véu do alto (que o `FloatingScaffold` marca com [TOP_VEIL_TAG]) sai
     *   esmaecido de propósito: mede-se só a parte do texto abaixo do véu, e só na janela que o tem;
     * - de um texto cortado pela borda da área de rolagem ou pelo véu, só se mede o que sobra se for
     *   ao menos metade da altura dele. Numa fatia fina sobra a margem da linha, sem tinta nenhuma, e a
     *   medida daria 1:1 para um texto legível.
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
        // Só há véu onde a tela o desenha; sem ele, nada é descontado no alto.
        val veil = rule.onAllNodes(hasTestTag(TOP_VEIL_TAG), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        val veilRoot = veil?.let { tagged -> rootNodes.indexOfFirst { it.root === tagged.root } }
        val veilBottom = veil?.boundsInRoot?.bottom ?: 0f

        val samples = mutableListOf<Sample>()
        var covered = 0
        var cut = 0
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
            // A parte do texto que o véu do alto não esmaece.
            val top = if (c.inScroll && c.root == veilRoot) maxOf(bounds.top, veilBottom) else bounds.top
            if (c.inScroll && bounds.bottom - top < c.fullHeight * MIN_VISIBLE_FRACTION) {
                cut++
                return@forEach
            }
            TextLegibility.read(
                bitmap,
                bounds.left.roundToInt(),
                top.roundToInt(),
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
                "legibilidade %s (%s): %d textos medidos, %d encobertos pela faixa do pé, %d cortados pela rolagem ou pelo véu, %d janelas, pior %.2f:1 (\"%s\")",
                screen,
                themeMode.name,
                samples.size,
                covered,
                cut,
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

    /**
     * Onde começa a faixa presa ao pé. Vale o que der mais alto: uma margem acima do texto da faixa,
     * ou o topo do botão ou da aba em que ele está. Numa aba o ícone fica sobre o rótulo, e a barra
     * começa bem acima do texto: só a margem deixava de fora a borda de cima dela, onde o vidro já
     * esmaece o que passa por trás. O topo do botão não sobe além da zona do pé: um controle fixo e
     * alto não pode tirar da medida a tela inteira.
     */
    private fun chromeTop(candidates: List<Candidate>, root: Int, height: Int): Float? {
        val zone = height * CHROME_ZONE
        return candidates
            .filter { it.root == root && !it.inScroll && it.bounds.top > zone }
            .minOfOrNull { minOf(it.bounds.top - CHROME_MARGIN_PX, maxOf(it.controlTop ?: it.bounds.top, zone) - CONTROL_MARGIN_PX) }
    }

    private fun collect(
        node: SemanticsNode,
        disabled: Boolean,
        inScroll: Boolean,
        root: Int,
        into: MutableList<Candidate>,
        controlTop: Float? = null
    ) {
        val isDisabled = disabled || node.config.contains(SemanticsProperties.Disabled)
        val scrolls = inScroll || node.config.contains(SemanticsProperties.VerticalScrollAxisRange)
        val control = if (node.config.contains(SemanticsActions.OnClick)) node.boundsInRoot.top else controlTop
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        val hidden = node.config.contains(SemanticsProperties.HideFromAccessibility)
        if (!isDisabled && !hidden && text.isNotBlank() && node.children.isEmpty()) {
            into += Candidate(text, node.boundsInRoot, node.size.height, control, scrolls, root)
        }
        for (child in node.children) collect(child, isDisabled, scrolls, root, into, control)
    }

    private companion object {
        const val MINIMUM_RATIO = 3.0
        const val MIN_SIDE = 4f
        const val MIN_VISIBLE_FRACTION = 0.5f
        const val CHROME_ZONE = 0.7f
        const val CHROME_MARGIN_PX = 60f

        /** A cápsula de vidro passa um pouco do botão que ela contém, e a sombra dela mais um pouco. */
        const val CONTROL_MARGIN_PX = 32f
    }
}

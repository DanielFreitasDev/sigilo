package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

/** Menor fração do tamanho original a que um rótulo encolhe; abaixo disso ficaria ilegível. */
private const val SMALLEST_FRACTION = 0.6f

/** Quantas vezes medir e encolher, no máximo. */
private const val PASSES = 4

/** Folga para o arredondamento da medida: sem ela, o rótulo mais largo ficaria a um pixel do corte. */
private const val SAFETY = 0.97f

/**
 * O [style] num tamanho em que o mais largo dos [labels] cabe em [width], numa linha só.
 *
 * Serve a rótulos curtos que dividem uma faixa em partes iguais (opções de um seletor, legendas de
 * um resumo). Com a fonte do sistema ampliada, um deles deixa de caber e seria cortado, sem ter
 * como rolar para ler o resto. Todos encolhem juntos, para a faixa não ficar com letras de tamanhos
 * diferentes. Quando tudo cabe, o estilo volta como veio.
 */
@Composable
fun fittingStyle(labels: List<String>, style: TextStyle, width: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, width, density) {
        val available = with(density) { width.toPx() }
        if (available <= 0f) return@remember style
        var fitted = style
        var fraction = 1f
        // Mais de uma passada: a largura não cai na mesma proporção do tamanho da letra (o Android
        // amplia fontes grandes menos que as pequenas, e o desenho das letras muda com o tamanho).
        repeat(PASSES) {
            val widest = labels.maxOfOrNull { measurer.measure(it, fitted, softWrap = false, maxLines = 1).size.width } ?: 0
            if (widest <= available || fraction <= SMALLEST_FRACTION) return@remember fitted
            fraction = (fraction * available / widest * SAFETY).coerceAtLeast(SMALLEST_FRACTION)
            fitted = style.copy(
                fontSize = style.fontSize * fraction,
                // A altura da linha encolhe junto: dada em sp, ela não acompanha o tamanho da letra.
                lineHeight = if (style.lineHeight.isSp) style.lineHeight * fraction else style.lineHeight
            )
        }
        fitted
    }
}

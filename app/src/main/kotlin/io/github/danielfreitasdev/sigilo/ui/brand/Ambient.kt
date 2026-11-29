package io.github.danielfreitasdev.sigilo.ui.brand

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors

/**
 * Fundo das telas: "papel de segurança". Uma luz de jade muito suave no alto e, no canto, uma
 * grande rosácea de guilhochê em marca-d'água, como a de uma cédula. Dá profundidade e identidade
 * sem competir com o conteúdo, e é desenhado uma vez só (fica guardado numa camada).
 *
 * @param emphasis 1 nas telas de entrada; menor nas telas de trabalho, onde o fundo só dá o tom.
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier, emphasis: Float = 1f, content: @Composable BoxScope.() -> Unit) {
    val dark = LocalSigiloColors.current.isDark
    val glow = MaterialTheme.colorScheme.primary.copy(alpha = (if (dark) 0.14f else 0.11f) * emphasis)
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = (if (dark) 0.055f else 0.050f) * emphasis)
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val light = Offset(size.width * 0.5f, -size.width * 0.18f)
                    val lightRadius = size.width * 1.05f
                    val lightBrush = Brush.radialGradient(listOf(glow, Color.Transparent), light, lightRadius)
                    // A rosácea fica com o centro fora da tela: só um quarto dela aparece.
                    val rosette = Offset(size.width * 0.96f, size.width * 0.10f)
                    val reach = size.width * 0.78f
                    val bands = WATERMARK.map { it.toPath(rosette, reach) }
                    val stroke = Stroke(width = 1f)
                    onDrawBehind {
                        drawCircle(lightBrush, lightRadius, light)
                        for (band in bands) drawPath(band, line, style = stroke)
                    }
                }
        )
        content()
    }
}

private val WATERMARK = listOf(
    GuillocheBand(radius = 0.90f, amplitude = 0.085f, lobes = 36, strands = 8, harmonic = 0.3f),
    GuillocheBand(radius = 0.68f, amplitude = 0.095f, lobes = 24, strands = 7, harmonic = 0.4f),
    GuillocheBand(radius = 0.44f, amplitude = 0.10f, lobes = 16, strands = 6, harmonic = 0.2f),
    GuillocheBand(radius = 0.20f, amplitude = 0.09f, lobes = 9, strands = 5)
)

package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fundo "aurora": três manchas de luz que derivam devagar. Cada mancha é um gradiente radial que
 * some nas bordas, então o efeito não depende de desfoque (que pesa e não existe em todo aparelho).
 * A animação é lida só na fase de desenho: a tela é repintada, mas nada é recomposto.
 *
 * @param intensity 1 nas telas de entrada; menor nas telas de trabalho, onde o fundo só dá o tom.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f, content: @Composable BoxScope.() -> Unit) {
    val colors = LocalSigiloColors.current.aurora.map { it.copy(alpha = it.alpha * intensity) }
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 28_000, easing = LinearEasing)),
        label = "fase"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                val reach = maxOf(size.width, size.height)
                blob(colors[0], x = 0.18f + 0.14f * cos(phase), y = 0.14f + 0.07f * sin(phase), radius = reach * 0.62f)
                blob(
                    colors[1],
                    x = 0.92f + 0.10f * cos(phase + 2.1f),
                    y = 0.46f + 0.10f * sin(2 * phase + 1f),
                    radius =
                        reach * 0.50f
                )
                blob(
                    colors[2],
                    x = 0.30f + 0.20f * sin(phase + 4f),
                    y = 0.98f + 0.05f * cos(phase),
                    radius =
                        reach * 0.58f
                )
            },
        content = content
    )
}

private fun DrawScope.blob(color: Color, x: Float, y: Float, radius: Float) {
    val center = Offset(size.width * x, size.height * y)
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
}

/** Símbolo do Sigilo: uma fechadura sobre o gradiente da marca, com um halo que pulsa de leve. */
@Composable
fun SigiloMark(modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val colors = LocalSigiloColors.current
    val transition = rememberInfiniteTransition(label = "marca")
    val pulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulso"
    )
    Canvas(modifier.size(size)) {
        val side = this.size.minDimension
        val center = Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(colors.brand[1].copy(alpha = 0.45f * pulse), Color.Transparent),
                center,
                side / 2
            ),
            radius = side / 2,
            center = center
        )
        val body = side * 0.60f
        val corner = body * 0.30f
        val origin = Offset(center.x - body / 2, center.y - body / 2)
        drawRoundRect(
            brush = Brush.linearGradient(colors.brand, start = origin, end = Offset(origin.x + body, origin.y + body)),
            topLeft = origin,
            size = Size(body, body),
            cornerRadius = CornerRadius(corner)
        )
        // Brilho no canto superior, para dar volume.
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                origin.y,
                center.y
            ),
            topLeft = origin,
            size = Size(body, body),
            cornerRadius = CornerRadius(corner)
        )
        keyhole(center, unit = body / 2)
    }
}

/** Fechadura: um círculo com uma haste que alarga para baixo. [unit] é meio lado do quadrado. */
private fun DrawScope.keyhole(center: Offset, unit: Float) {
    val head = Offset(center.x, center.y - unit * 0.22f)
    val radius = unit * 0.30f
    drawCircle(Color.White, radius, head)
    val stem = Path().apply {
        moveTo(center.x - radius * 0.50f, head.y + radius * 0.60f)
        lineTo(center.x + radius * 0.50f, head.y + radius * 0.60f)
        lineTo(center.x + radius * 0.92f, center.y + unit * 0.50f)
        lineTo(center.x - radius * 0.92f, center.y + unit * 0.50f)
        close()
    }
    drawPath(stem, Color.White)
    drawPath(stem, Color.White, style = Stroke(width = radius * 0.24f, join = StrokeJoin.Round))
}

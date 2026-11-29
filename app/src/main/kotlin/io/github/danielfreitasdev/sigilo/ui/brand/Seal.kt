package io.github.danielfreitasdev.sigilo.ui.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.danielfreitasdev.sigilo.ui.theme.FrauncesTitle
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import kotlin.coroutines.coroutineContext

/** Liga os pontos unitários numa curva fechada, centrada em [center], com [radius] pixels de raio. */
internal fun FloatArray.toPath(center: Offset, radius: Float, into: Path = Path()): Path {
    into.moveTo(center.x + this[0] * radius, center.y + this[1] * radius)
    for (index in 2 until size step 2) into.lineTo(center.x + this[index] * radius, center.y + this[index + 1] * radius)
    into.close()
    return into
}

/** Todos os fios de uma faixa num único desenho. */
internal fun GuillocheBand.toPath(center: Offset, radius: Float, stepsPerLobe: Int = GuillocheBand.DEFAULT_STEPS_PER_LOBE): Path {
    val path = Path()
    for (strand in 0 until strands) strandPoints(strand, stepsPerLobe).toPath(center, radius, path)
    return path
}

/**
 * Ângulo, em graus, que cresce sozinho a cada quadro. Fica mais rápido enquanto [active], para o
 * selo "trabalhar" durante uma espera (a derivação da chave ao desbloquear, por exemplo).
 *
 * Usa o relógio das animações infinitas: os testes de tela o desligam, e o Android o para quando o
 * usuário desativa as animações nas opções de acessibilidade.
 */
@Composable
internal fun rememberSpin(active: Boolean = false): FloatState {
    val angle = remember { mutableFloatStateOf(0f) }
    val speed by animateFloatAsState(if (active) ACTIVE_SPEED else IDLE_SPEED, tween(durationMillis = 500), label = "giro do selo")
    val currentSpeed = rememberUpdatedState(speed)
    LaunchedEffect(Unit) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            withInfiniteAnimationFrameNanos { now ->
                // O ângulo dá a volta num múltiplo de 360 que também fecha para os giros fracionários.
                angle.floatValue = (angle.floatValue + currentSpeed.value * (now - last) / NANOS_PER_SECOND) % SPIN_WRAP
                last = now
            }
        }
    }
    return angle
}

private const val IDLE_SPEED = 5f
private const val ACTIVE_SPEED = 70f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val SPIN_WRAP = 3_600f

/**
 * A marca do Sigilo: o selo de jade com a fechadura, cercado por duas faixas de guilhochê que
 * giram devagar em sentidos opostos. O cruzamento das linhas produz um brilho que caminha (efeito
 * moiré), como o de um mostrador de relógio gravado.
 *
 * @param rings desenha as faixas ao redor. Sem elas o selo ocupa o tamanho todo (usos pequenos).
 * @param active acelera o giro enquanto algo está sendo processado.
 */
@Composable
fun SealMark(modifier: Modifier = Modifier, size: Dp = 132.dp, rings: Boolean = true, active: Boolean = false) {
    val colors = LocalSigiloColors.current
    val line = MaterialTheme.colorScheme.primary
    Box(modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (rings) {
            val spin = rememberSpin(active)
            GuillocheRing(OUTER_RING, line.copy(alpha = if (colors.isDark) 0.42f else 0.50f)) { spin.floatValue }
            GuillocheRing(INNER_RING, line.copy(alpha = if (colors.isDark) 0.62f else 0.70f)) { -spin.floatValue * 1.5f }
        }
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2, this.size.height / 2)
            val radius = this.size.minDimension / 2 * if (rings) SEAL_SHARE_WITH_RINGS else SEAL_SHARE_ALONE
            drawSeal(center, radius, colors.seal, colors.sealInk, shadow = if (colors.isDark) 0.45f else 0.22f)
        }
    }
}

private const val SEAL_SHARE_WITH_RINGS = 0.50f
private const val SEAL_SHARE_ALONE = 0.94f
private val OUTER_RING = GuillocheBand(radius = 0.90f, amplitude = 0.075f, lobes = 24, strands = 6, harmonic = 0.25f)
private val INNER_RING = GuillocheBand(radius = 0.70f, amplitude = 0.085f, lobes = 16, strands = 5, harmonic = 0.35f)

/**
 * Uma faixa de guilhochê que gira. O desenho é feito uma vez numa camada própria e depois só a
 * camada gira, na placa de vídeo: redesenhar milhares de segmentos a cada quadro pesaria.
 */
@Composable
private fun GuillocheRing(band: GuillocheBand, color: Color, degrees: () -> Float) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationZ = degrees()
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val center = Offset(size.width / 2, size.height / 2)
                val path = band.toPath(center, size.minDimension / 2)
                val stroke = Stroke(width = (size.minDimension * 0.0042f).coerceAtLeast(1f))
                onDrawBehind { drawPath(path, color, style = stroke) }
            }
    )
}

/** O selo em si: disco de borda ondulada, em relevo, com a fechadura vazada no centro. */
internal fun DrawScope.drawSeal(center: Offset, radius: Float, relief: List<Color>, ink: Color, shadow: Float) {
    val outline = sealOutline().toPath(center, radius)
    // Sombra projetada, para o selo descolar do fundo.
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color.Black.copy(alpha = shadow), Color.Transparent),
            center = Offset(center.x, center.y + radius * 0.16f),
            radius = radius * 1.22f
        ),
        radius = radius * 1.22f,
        center = Offset(center.x, center.y + radius * 0.16f)
    )
    drawPath(
        outline,
        Brush.linearGradient(
            relief,
            start = Offset(center.x - radius, center.y - radius),
            end = Offset(center.x + radius, center.y + radius)
        )
    )
    clipPath(outline) {
        // Ponto de luz no alto, à esquerda: é o que dá o volume de pedra polida.
        val light = Offset(center.x - radius * 0.38f, center.y - radius * 0.46f)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), light, radius * 0.95f),
            radius * 0.95f,
            light
        )
    }
    // Friso gravado acompanhando a borda.
    drawPath(
        sealOutline().toPath(center, radius * 0.84f),
        ink.copy(alpha = 0.26f),
        style = Stroke(width = (radius * 0.028f).coerceAtLeast(1f), join = StrokeJoin.Round)
    )
    drawKeyhole(center, radius, ink)
}

/** Fechadura: um círculo com uma haste que alarga para baixo. */
private fun DrawScope.drawKeyhole(center: Offset, sealRadius: Float, color: Color) {
    val head = Offset(center.x, center.y - sealRadius * 0.15f)
    val headRadius = sealRadius * 0.215f
    drawCircle(color, headRadius, head)
    val stem = Path().apply {
        moveTo(center.x - headRadius * 0.52f, head.y + headRadius * 0.55f)
        lineTo(center.x + headRadius * 0.52f, head.y + headRadius * 0.55f)
        lineTo(center.x + headRadius * 0.98f, center.y + sealRadius * 0.40f)
        lineTo(center.x - headRadius * 0.98f, center.y + sealRadius * 0.40f)
        close()
    }
    drawPath(stem, color)
    // O mesmo contorno, com cantos arredondados, para a base não terminar em quina viva.
    drawPath(stem, color, style = Stroke(width = headRadius * 0.26f, join = StrokeJoin.Round))
}

/**
 * O selo de um item: um medalhão com o guilhochê gerado a partir do nome e a inicial no centro.
 * Substitui o avatar colorido: cada item fica reconhecível pelo desenho, e a tela continua com uma
 * cor só.
 *
 * @param settles ao aparecer, as duas faixas giram em sentidos opostos até se assentarem, como um
 * segredo de cofre parando no lugar. Só no destaque da tela do item.
 */
@Composable
fun EntrySigil(title: String, modifier: Modifier = Modifier, size: Dp = 46.dp, settles: Boolean = false) {
    val name = title.trim()
    val sigil = remember(name) { Sigil.of(name) }
    val line = MaterialTheme.colorScheme.primary
    val detail = if (size >= 72.dp) 24 else 14
    val turn = remember { Animatable(if (settles) 1f else 0f) }
    if (settles) {
        LaunchedEffect(Unit) { turn.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 55f)) }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        SigilBand(sigil.outer, line, detail) { -SETTLE_DEGREES * turn.value }
        SigilBand(sigil.inner, line.copy(alpha = 0.72f), detail) { SETTLE_DEGREES * 1.6f * turn.value }
        Text(
            text = name.firstOrNull()?.uppercase() ?: "?",
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FrauncesTitle,
            fontWeight = FontWeight(540),
            fontSize = (size.value * 0.36f).sp
        )
    }
}

private const val SETTLE_DEGREES = 70f

@Composable
private fun SigilBand(band: GuillocheBand, color: Color, stepsPerLobe: Int, degrees: () -> Float) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { rotationZ = degrees() }
            .drawWithCache {
                val center = Offset(size.width / 2, size.height / 2)
                val path = band.toPath(center, size.minDimension / 2, stepsPerLobe)
                val stroke = Stroke(width = (size.minDimension * 0.009f).coerceIn(1f, 2.4f))
                onDrawBehind { drawPath(path, color, style = stroke) }
            }
    )
}

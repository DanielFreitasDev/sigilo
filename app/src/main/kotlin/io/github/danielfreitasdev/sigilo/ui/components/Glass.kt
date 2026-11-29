package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors

/**
 * De onde sai a imagem que aparece desfocada atrás das barras de vidro. Quem desenha o conteúdo
 * da tela o marca como fonte; as barras, que flutuam por cima, leem daqui.
 */
val LocalGlassSource = staticCompositionLocalOf<HazeState?> { null }

/**
 * Vidro fosco: o que passa por trás aparece desfocado e tingido, com um fio de luz na borda. É o
 * que deixa as barras flutuarem sobre o conteúdo sem esconder que há algo ali.
 *
 * Fora de uma tela que forneça [LocalGlassSource], vira uma superfície opaca comum.
 */
@Composable
fun Modifier.glass(shape: Shape): Modifier {
    val colors = LocalSigiloColors.current
    val scheme = MaterialTheme.colorScheme
    val source = LocalGlassSource.current
    val opaque = scheme.surfaceContainer
    val edge = Brush.verticalGradient(listOf(colors.glassEdge, colors.glassEdge.copy(alpha = colors.glassEdge.alpha * 0.25f)))
    val style = remember(colors, scheme.background, opaque) {
        HazeBlurStyle {
            blurRadius(28.dp)
            backgroundColor(scheme.background)
            colorEffects(listOf(HazeColorEffect.tint(colors.glass)))
            // Onde o desfoque não estiver disponível, a barra fica opaca em vez de transparente.
            fallbackColorEffect(HazeColorEffect.tint(opaque))
            noiseFactor(0.05f)
        }
    }
    val filled = if (source != null) {
        clip(shape).hazeBlur(input = HazeInput.Sources(source), style = style)
    } else {
        clip(shape).background(opaque)
    }
    return filled.border(1.dp, edge, shape)
}

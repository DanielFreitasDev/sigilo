package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Os botões mudam de forma ao toque (de pílula para cantos mais retos), com uma mola: é a resposta
 * tátil do Material 3 "expressivo". Um botão principal por tela, na cor da marca.
 */
@Composable
private fun pressableShapes() = ButtonDefaults.shapes(shape = CircleShape, pressedShape = MaterialTheme.shapes.medium)

private val TallPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
private val CompactPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)

/**
 * Ação principal da tela.
 *
 * @param loading troca o rótulo pelo indicador de espera e ignora toques, sem "apagar" o botão.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null
) {
    Button(
        onClick = { if (!loading) onClick() },
        shapes = pressableShapes(),
        modifier = modifier.defaultMinSize(minHeight = 56.dp),
        enabled = enabled,
        contentPadding = TallPadding
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith fadeOut() },
            label = "rótulo ou espera"
        ) { waiting ->
            if (waiting) {
                LoadingIndicator(Modifier.size(32.dp), color = LocalContentColor.current)
            } else {
                ButtonLabel(text, icon, fontSize = 16)
            }
        }
    }
}

/** Ação secundária: mesma forma, cor discreta. */
@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    FilledTonalButton(
        onClick = onClick,
        shapes = pressableShapes(),
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        enabled = enabled,
        contentPadding = CompactPadding
    ) {
        ButtonLabel(text, icon, fontSize = 14)
    }
}

/** Ação de baixo peso: só o texto, na cor da marca. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    TextButton(onClick = onClick, shapes = pressableShapes(), modifier = modifier, enabled = enabled, contentPadding = CompactPadding) {
        ButtonLabel(text, icon, fontSize = 14)
    }
}

@Composable
private fun ButtonLabel(text: String, icon: ImageVector?, fontSize: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = fontSize.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

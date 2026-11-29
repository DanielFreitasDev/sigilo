package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors

/** Cartão das telas internas: superfície um tom acima do fundo, com um fio de contorno. */
@Composable
fun SigiloCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val body: @Composable () -> Unit = { Column(Modifier.padding(20.dp), content = content) }
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, color = color, border = border, content = body)
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = color, border = border, content = body)
    }
}

/**
 * Posição de uma linha dentro de um grupo. Linhas de um mesmo grupo ficam quase coladas e só as
 * pontas do grupo têm cantos bem arredondados: o olho lê o conjunto como um bloco só, e cada linha
 * continua sendo um alvo de toque próprio.
 */
enum class SegmentPosition {
    ONLY,
    FIRST,
    MIDDLE,
    LAST;

    companion object {
        fun of(index: Int, count: Int): SegmentPosition = when {
            count <= 1 -> ONLY
            index == 0 -> FIRST
            index == count - 1 -> LAST
            else -> MIDDLE
        }
    }
}

private val OuterCorner = 22.dp
private val InnerCorner = 6.dp

private fun SegmentPosition.shape(): Shape = when (this) {
    SegmentPosition.ONLY -> RoundedCornerShape(OuterCorner)
    SegmentPosition.FIRST -> RoundedCornerShape(OuterCorner, OuterCorner, InnerCorner, InnerCorner)
    SegmentPosition.MIDDLE -> RoundedCornerShape(InnerCorner)
    SegmentPosition.LAST -> RoundedCornerShape(InnerCorner, InnerCorner, OuterCorner, OuterCorner)
}

/** Espaço entre as linhas de um mesmo grupo. */
val SegmentGap: Dp = 2.dp

/** Uma linha de um grupo. Veja [SegmentPosition]. */
@Composable
fun Segment(position: SegmentPosition, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = position.shape(), color = color, content = content)
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = position.shape(), color = color, content = content)
    }
}

/** Grupo de linhas de conteúdo fixo (ajustes, por exemplo). Para listas longas, use [Segment] direto. */
@Composable
fun SegmentGroup(modifier: Modifier = Modifier, vararg rows: @Composable (SegmentPosition) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        rows.forEachIndexed { index, row -> row(SegmentPosition.of(index, rows.size)) }
    }
}

/**
 * Rótulo pequeno, em caixa alta, que abre uma seção. A caixa alta é só do desenho: leitores de tela
 * recebem o texto como foi escrito, e o anunciam como título.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp).clearAndSetSemantics {
            this.text = AnnotatedString(text)
            heading()
        }
    )
}

/** Ícone dentro de um disco neutro. A cor fica para o que tem significado, não para enfeite. */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

enum class CalloutTone { WARNING, DANGER, NEUTRAL }

/**
 * Faixa de aviso dentro do conteúdo: ícone e texto sobre um fundo que já diz o tom da mensagem.
 *
 * @param onClick se dado, a faixa inteira leva a algum lugar, e uma seta à direita indica isso.
 */
@Composable
fun Callout(icon: ImageVector, text: String, tone: CalloutTone, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = LocalSigiloColors.current
    val (container, content) = when (tone) {
        CalloutTone.WARNING -> colors.warningContainer to colors.onWarningContainer
        CalloutTone.DANGER -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        CalloutTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
    }
    val body: @Composable () -> Unit = {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (onClick !=
                null
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
    val shape = MaterialTheme.shapes.medium
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = container,
            contentColor = content,
            content = body
        )
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = container, contentColor = content, content = body)
    }
}

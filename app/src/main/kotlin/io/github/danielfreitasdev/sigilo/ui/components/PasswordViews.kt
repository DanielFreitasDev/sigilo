package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.model.Expiry
import io.github.danielfreitasdev.sigilo.core.strength.CrackTime
import io.github.danielfreitasdev.sigilo.core.strength.CrackTimeUnit
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import io.github.danielfreitasdev.sigilo.ui.theme.PasswordTextStyle

/** Sempre o mesmo número de bolinhas: a máscara não entrega nem o tamanho da senha. */
private const val MASK = "••••••••••••"

/** Mostra uma senha em fonte de largura fixa, com números e símbolos coloridos; ou a máscara. */
@Composable
fun PasswordText(password: String, revealed: Boolean, modifier: Modifier = Modifier, style: TextStyle = PasswordTextStyle) {
    val colors = LocalSigiloColors.current
    val letters = MaterialTheme.colorScheme.onSurface
    val hidden = stringResource(R.string.password_hidden)
    val text = remember(password, revealed, colors, letters) {
        if (!revealed) {
            AnnotatedString(MASK)
        } else {
            buildAnnotatedString {
                for (char in password) {
                    val color = when {
                        char.isDigit() -> colors.passwordDigit
                        char.isLetter() -> letters
                        else -> colors.passwordSymbol
                    }
                    withStyle(SpanStyle(color = color)) { append(char) }
                }
            }
        }
    }
    Text(
        text = text,
        modifier = if (revealed) modifier else modifier.semantics { contentDescription = hidden },
        style = style,
        color = letters
    )
}

/** Barra de força em cinco segmentos, com a nota por extenso e o tempo estimado de quebra. */
@Composable
fun StrengthMeter(strength: PasswordStrength?, modifier: Modifier = Modifier, showWarning: Boolean = true) {
    val palette = LocalSigiloColors.current.strength
    val labels = stringArrayResource(R.array.strength_labels)
    val filled = if (strength == null) 0 else strength.level.ordinal + 1
    val color by animateColorAsState(
        targetValue = if (strength ==
            null
        ) {
            MaterialTheme.colorScheme.outlineVariant
        } else {
            palette[strength.level.ordinal]
        },
        label = "cor da força"
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(5) { index ->
                val fraction by animateFloatAsState(
                    targetValue = if (index < filled) 1f else 0f,
                    animationSpec = tween(durationMillis = 260, delayMillis = index * 45),
                    label = "segmento"
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(color))
                }
            }
        }
        if (strength != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(labels[strength.level.ordinal], color = color, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = stringResource(
                        R.string.strength_crack_time,
                        crackTimeLabel(strength.crackSeconds.offlineSlowHash)
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            if (showWarning && strength.warning != null) {
                Text(
                    strength.warning!!,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

/** "3 horas", "12 mil anos", "mais que a idade do universo". */
@Composable
fun crackTimeLabel(seconds: Double): String {
    val time = CrackTime.fromSeconds(seconds)
    val plural = when (time.unit) {
        CrackTimeUnit.INSTANT -> return stringResource(R.string.crack_instant)
        CrackTimeUnit.ETERNITY -> return stringResource(R.string.crack_eternity)
        CrackTimeUnit.SECONDS -> R.plurals.crack_seconds
        CrackTimeUnit.MINUTES -> R.plurals.crack_minutes
        CrackTimeUnit.HOURS -> R.plurals.crack_hours
        CrackTimeUnit.DAYS -> R.plurals.crack_days
        CrackTimeUnit.MONTHS -> R.plurals.crack_months
        CrackTimeUnit.YEARS -> R.plurals.crack_years
        CrackTimeUnit.CENTURIES -> R.plurals.crack_centuries
        CrackTimeUnit.THOUSAND_YEARS -> R.plurals.crack_thousand_years
        CrackTimeUnit.MILLION_YEARS -> R.plurals.crack_million_years
        CrackTimeUnit.BILLION_YEARS -> R.plurals.crack_billion_years
    }
    return pluralStringResource(plural, time.amount, time.amount)
}

/** Etiqueta de validade: discreta quando há folga, âmbar perto do prazo, vermelha quando venceu. */
@Composable
fun ExpiryBadge(expiry: Expiry, modifier: Modifier = Modifier) {
    val colors = LocalSigiloColors.current
    val (text, tint) = when (expiry) {
        Expiry.None -> return

        is Expiry.Valid -> pluralStringResource(R.plurals.expiry_valid, expiry.daysLeft, expiry.daysLeft) to
            MaterialTheme.colorScheme.onSurfaceVariant

        is Expiry.Soon -> pluralStringResource(R.plurals.expiry_soon, expiry.daysLeft, expiry.daysLeft) to
            colors.warning

        is Expiry.Expired -> expiredLabel(expiry) to colors.danger
    }
    Row(
        modifier = modifier.clip(
            CircleShape
        ).background(tint.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(text, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun expiredLabel(expiry: Expiry.Expired): String = if (expiry.daysOverdue == 0) {
    stringResource(R.string.expiry_today)
} else {
    pluralStringResource(R.plurals.expiry_overdue, expiry.daysOverdue, expiry.daysOverdue)
}

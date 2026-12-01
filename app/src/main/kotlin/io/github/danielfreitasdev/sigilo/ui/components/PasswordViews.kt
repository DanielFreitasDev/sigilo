package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.text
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
import io.github.danielfreitasdev.sigilo.ui.theme.TABULAR_FIGURES
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Sempre o mesmo número de bolinhas: a máscara não entrega nem o tamanho da senha. */
private const val MASK = "••••••••••••"

/** Caracteres que passam pela tela enquanto a senha "se decifra". Só os que não se confundem entre si. */
private const val CIPHER_GLYPHS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789#@%&*+=?"
private const val DECIPHER_MILLIS = 420

/** Quanto tempo uma senha fica à mostra depois de revelada, antes de se ocultar sozinha. */
const val REVEAL_MILLIS = 30_000L

/**
 * O estado "revelada" de uma senha, guardada no cofre ou sendo digitada. Começa oculta e, depois de revelada, volta a
 * se ocultar sozinha em [REVEAL_MILLIS]: uma senha esquecida à mostra, com o celular na mesa, não
 * fica na tela até o bloqueio automático chegar.
 */
@Composable
fun rememberReveal(): MutableState<Boolean> {
    val revealed = remember { mutableStateOf(false) }
    LaunchedEffect(revealed.value) {
        if (revealed.value) {
            delay(REVEAL_MILLIS)
            revealed.value = false
        }
    }
    return revealed
}

/**
 * Mostra uma senha em fonte de largura fixa, com números e símbolos coloridos; ou a máscara.
 *
 * Ao ser revelada, a senha "se decifra": cada posição embaralha caracteres por um instante e
 * assenta no valor real, da esquerda para a direita. É o gesto da marca para o momento em que um
 * segredo aparece. Leitores de tela recebem a senha verdadeira desde o início, não o embaralhado.
 */
@Composable
fun PasswordText(password: String, revealed: Boolean, modifier: Modifier = Modifier, style: TextStyle = PasswordTextStyle) {
    val colors = LocalSigiloColors.current
    val letters = MaterialTheme.colorScheme.onSurface
    val hidden = stringResource(R.string.password_hidden)

    // Começa já assentada se nasceu revelada (as sugestões do gerador, por exemplo): o efeito é
    // só para a passagem de oculta a visível.
    val settled = remember { Animatable(if (revealed) 1f else 0f) }
    LaunchedEffect(revealed, password) {
        if (revealed && settled.value < 1f) {
            settled.animateTo(1f, tween(DECIPHER_MILLIS, easing = LinearEasing))
        } else if (!revealed) {
            settled.snapTo(0f)
        }
    }

    val text = if (!revealed) {
        AnnotatedString(MASK)
    } else {
        val settledCount = (settled.value * password.length).toInt()
        // A semente muda a cada poucos milissegundos de animação, então os caracteres "piscam".
        val scramble = Random((settled.value * SCRAMBLE_FRAMES).toInt())
        buildAnnotatedString {
            password.forEachIndexed { index, real ->
                val char = if (index < settledCount || settled.value >= 1f) real else CIPHER_GLYPHS[scramble.nextInt(CIPHER_GLYPHS.length)]
                val color = when {
                    char.isDigit() -> colors.passwordDigit
                    char.isLetter() -> letters
                    else -> colors.passwordSymbol
                }
                withStyle(SpanStyle(color = color)) { append(char) }
            }
        }
    }
    Text(
        text = text,
        modifier = modifier.clearAndSetSemantics {
            if (revealed) {
                this.text = AnnotatedString(password)
                // Leitores de tela continuam lendo; quem não é ferramenta de acessibilidade deixa de ver
                // este texto na árvore da tela (o Android 14 em diante respeita a marca).
                isSensitiveData = true
            } else {
                contentDescription = hidden
            }
        },
        style = style,
        color = letters
    )
}

private const val SCRAMBLE_FRAMES = 14

/**
 * Barra de força em cinco segmentos, com a nota por extenso e o tempo estimado de quebra.
 *
 * @param showBits mostra também a estimativa em bits, que é o mesmo número do tempo em outra unidade.
 */
@Composable
fun StrengthMeter(strength: PasswordStrength?, modifier: Modifier = Modifier, showWarning: Boolean = true, showBits: Boolean = false) {
    val palette = LocalSigiloColors.current.strength
    val labels = stringArrayResource(R.array.strength_labels)
    val filled = if (strength == null) 0 else strength.level.ordinal + 1
    val color by animateColorAsState(
        targetValue = if (strength == null) MaterialTheme.colorScheme.outlineVariant else palette[strength.level.ordinal],
        label = "cor da força"
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(SEGMENTS) { index ->
                val fraction by animateFloatAsState(
                    targetValue = if (index < filled) 1f else 0f,
                    animationSpec = tween(durationMillis = 260, delayMillis = index * 45),
                    label = "segmento"
                )
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(color))
                }
            }
        }
        if (strength != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(labels[strength.level.ordinal], color = color, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = stringResource(R.string.strength_crack_time, crackTimeLabel(strength.crackSeconds.offlineSlowHash)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    // Com os bits ao lado, o tempo ocupa o meio e quebra de linha se precisar.
                    modifier = Modifier.padding(start = 8.dp).then(if (showBits) Modifier.weight(1f) else Modifier)
                )
                if (showBits) {
                    val bits = strength.bits.toInt().coerceAtLeast(0)
                    Text(
                        text = pluralStringResource(R.plurals.strength_bits, bits, bits),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            val warning = strength.warning
            if (showWarning && warning != null) {
                Text(warning, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private const val SEGMENTS = 5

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

/** Etiqueta de validade: neutra quando há folga, âmbar perto do prazo, vermelha quando venceu. */
@Composable
fun ExpiryBadge(expiry: Expiry, modifier: Modifier = Modifier) {
    val colors = LocalSigiloColors.current
    val scheme = MaterialTheme.colorScheme
    val text: String
    val container: Color
    val content: Color
    when (expiry) {
        Expiry.None -> return

        is Expiry.Valid -> {
            text = pluralStringResource(R.plurals.expiry_valid, expiry.daysLeft, expiry.daysLeft)
            container = scheme.surfaceContainerHighest
            content = scheme.onSurfaceVariant
        }

        is Expiry.Soon -> {
            text = pluralStringResource(R.plurals.expiry_soon, expiry.daysLeft, expiry.daysLeft)
            container = colors.warningContainer
            content = colors.onWarningContainer
        }

        is Expiry.Expired -> {
            text = expiredLabel(expiry)
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }
    }
    Row(
        modifier = modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
        Text(text, color = content, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun expiredLabel(expiry: Expiry.Expired): String = if (expiry.daysOverdue == 0) {
    stringResource(R.string.expiry_today)
} else {
    pluralStringResource(R.plurals.expiry_overdue, expiry.daysOverdue, expiry.daysOverdue)
}

package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.ui.components.PasswordText
import io.github.danielfreitasdev.sigilo.ui.components.Segment
import io.github.danielfreitasdev.sigilo.ui.components.SegmentGap
import io.github.danielfreitasdev.sigilo.ui.components.SegmentPosition
import io.github.danielfreitasdev.sigilo.ui.components.SegmentedControl
import io.github.danielfreitasdev.sigilo.ui.components.SigiloField
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.theme.TABULAR_FIGURES
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** O que acontece ao tocar numa sugestão: usá-la no campo de senha ou só copiá-la. */
enum class SuggestionAction { USE, COPY }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneratorPanel(controller: GeneratorController, action: SuggestionAction, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SegmentedControl(
            options = listOf(stringResource(R.string.generator_mode_random), stringResource(R.string.generator_mode_word)),
            selected = controller.mode.ordinal,
            onSelect = { controller.selectMode(GeneratorMode.entries[it]) }
        )

        if (controller.mode == GeneratorMode.WORD) {
            SigiloField(
                state = controller.word,
                label = stringResource(R.string.generator_word_label),
                placeholder = stringResource(R.string.generator_word_placeholder),
                supportingText = stringResource(R.string.generator_word_hint),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                )
            )
        }

        ControlLabel(stringResource(R.string.generator_difficulty))
        SegmentedControl(
            options = stringArrayResource(R.array.difficulty_labels).toList(),
            selected = controller.difficulty.ordinal,
            onSelect = { controller.selectDifficulty(Difficulty.entries[it]) }
        )

        if (controller.mode == GeneratorMode.RANDOM) {
            val spec = controller.randomSpec
            val lengthLabel = stringResource(R.string.generator_length, spec.length)
            ControlLabel(lengthLabel)
            val slider = rememberSliderState(
                value = spec.length.toFloat(),
                trackRange = RandomPasswordSpec.MIN_LENGTH.toFloat()..RandomPasswordSpec.MAX_LENGTH.toFloat()
            )
            // Trocar a dificuldade muda o tamanho por fora do controle deslizante; mantém os dois iguais.
            LaunchedEffect(spec.length) {
                if (slider.value.roundToInt() != spec.length) slider.value = spec.length.toFloat()
            }
            Slider(
                state = slider,
                onValueChange = { controller.setLength(it.roundToInt()) },
                modifier = Modifier.semantics { contentDescription = lengthLabel }
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionChip(R.string.generator_uppercase, spec.uppercase, controller::toggleUppercase)
                OptionChip(R.string.generator_lowercase, spec.lowercase, controller::toggleLowercase)
                OptionChip(R.string.generator_digits, spec.digits, controller::toggleDigits)
                OptionChip(R.string.generator_symbols, spec.symbols, controller::toggleSymbols)
                OptionChip(R.string.generator_avoid_ambiguous, spec.avoidAmbiguous, controller::toggleAvoidAmbiguous)
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionChip(R.string.generator_uppercase, controller.wordUppercase, controller::toggleWordUppercase)
                OptionChip(R.string.generator_digits, controller.wordDigits, controller::toggleWordDigits)
                OptionChip(R.string.generator_symbols, controller.wordSymbols, controller::toggleWordSymbols)
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.generator_suggestions),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            // A seta dá uma volta a cada nova leva: o gesto confirma que as sugestões mudaram.
            val turn = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            TextButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    controller.regenerate()
                    scope.launch { turn.animateTo(turn.targetValue + 360f, spring(dampingRatio = 0.7f, stiffness = 180f)) }
                }
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).graphicsLayer {
                        rotationZ =
                            turn.value
                    }
                )
                Text(
                    stringResource(R.string.generator_regenerate),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        AnimatedContent(
            targetState = controller.round to controller.suggestions,
            // Só anima quando chega uma leva nova; a nota de força chegando depois não conta.
            contentKey = { (round, _) -> round },
            transitionSpec = { (fadeIn() + slideInVertically { it / 8 }) togetherWith fadeOut() },
            label = "sugestões"
        ) { (_, suggestions) ->
            Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
                if (suggestions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.generator_empty_word),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                suggestions.forEachIndexed { index, suggestion ->
                    SuggestionRow(
                        suggestion = suggestion,
                        position = SegmentPosition.of(index, suggestions.size),
                        icon = if (action == SuggestionAction.USE) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        actionLabel = stringResource(if (action == SuggestionAction.USE) R.string.generator_use else R.string.action_copy),
                        onClick = { onPick(suggestion.password) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

@Composable
private fun OptionChip(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        shape = CircleShape,
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        }
    )
}

@Composable
private fun SuggestionRow(suggestion: Suggestion, position: SegmentPosition, icon: ImageVector, actionLabel: String, onClick: () -> Unit) {
    Segment(position = position, onClick = onClick) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PasswordText(suggestion.password, revealed = true, modifier = Modifier.weight(1f))
                Icon(
                    icon,
                    contentDescription = actionLabel,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 12.dp).size(22.dp)
                )
            }
            StrengthMeter(suggestion.strength, modifier = Modifier.padding(top = 10.dp), showWarning = false)
        }
    }
}

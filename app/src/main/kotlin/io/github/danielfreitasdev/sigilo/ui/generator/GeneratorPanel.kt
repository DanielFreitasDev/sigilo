package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import kotlin.math.roundToInt

/** O que acontece ao tocar numa sugestão: usá-la no campo de senha ou só copiá-la. */
enum class SuggestionAction { USE, COPY }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneratorPanel(controller: GeneratorController, action: SuggestionAction, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            GeneratorMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = controller.mode == mode,
                    onClick = { controller.selectMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, GeneratorMode.entries.size)
                ) {
                    Text(
                        stringResource(
                            if (mode ==
                                GeneratorMode.RANDOM
                            ) {
                                R.string.generator_mode_random
                            } else {
                                R.string.generator_mode_word
                            }
                        )
                    )
                }
            }
        }

        if (controller.mode == GeneratorMode.WORD) {
            OutlinedTextField(
                state = controller.word,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.generator_word_label)) },
                placeholder = { Text(stringResource(R.string.generator_word_placeholder)) },
                supportingText = { Text(stringResource(R.string.generator_word_hint)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                shape = MaterialTheme.shapes.medium
            )
        }

        Text(stringResource(R.string.generator_difficulty), style = MaterialTheme.typography.labelLarge)
        val difficultyLabels = stringArrayResource(R.array.difficulty_labels)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Difficulty.entries.forEachIndexed { index, difficulty ->
                SegmentedButton(
                    selected = controller.difficulty == difficulty,
                    onClick = { controller.selectDifficulty(difficulty) },
                    shape = SegmentedButtonDefaults.itemShape(index, Difficulty.entries.size),
                    icon = {}
                ) {
                    Text(difficultyLabels[index], maxLines = 1)
                }
            }
        }

        if (controller.mode == GeneratorMode.RANDOM) {
            val spec = controller.randomSpec
            val lengthLabel = stringResource(R.string.generator_length, spec.length)
            Text(lengthLabel, style = MaterialTheme.typography.labelLarge)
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

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.generator_suggestions),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    controller.regenerate()
                }
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.generator_regenerate), modifier = Modifier.padding(start = 6.dp))
            }
        }

        AnimatedContent(
            targetState = controller.round to controller.suggestions,
            // Só anima quando chega uma leva nova; a nota de força chegando depois não conta.
            contentKey = { (round, _) -> round },
            transitionSpec = { (fadeIn() + slideInVertically { it / 8 }) togetherWith fadeOut() },
            label = "sugestões"
        ) { (_, suggestions) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (suggestions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.generator_empty_word),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                for (suggestion in suggestions) {
                    SuggestionCard(
                        suggestion = suggestion,
                        icon = if (action == SuggestionAction.USE) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        actionLabel = stringResource(
                            if (action ==
                                SuggestionAction.USE
                            ) {
                                R.string.generator_use
                            } else {
                                R.string.action_copy
                            }
                        ),
                        onClick = { onPick(suggestion.password) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionChip(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        }
    )
}

@Composable
private fun SuggestionCard(suggestion: Suggestion, icon: ImageVector, actionLabel: String, onClick: () -> Unit) {
    SigiloCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PasswordText(suggestion.password, revealed = true, modifier = Modifier.weight(1f))
            Icon(
                icon,
                contentDescription = actionLabel,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp).size(22.dp)
            )
        }
        StrengthMeter(suggestion.strength, modifier = Modifier.padding(top = 12.dp), showWarning = false)
    }
}

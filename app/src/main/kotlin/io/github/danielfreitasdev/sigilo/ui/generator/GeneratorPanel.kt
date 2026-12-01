package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.Decoration
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.Placement
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.Separator
import io.github.danielfreitasdev.sigilo.core.generator.Substitution
import io.github.danielfreitasdev.sigilo.core.generator.WordPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.WordSource
import io.github.danielfreitasdev.sigilo.ui.components.Callout
import io.github.danielfreitasdev.sigilo.ui.components.CalloutTone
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

@Composable
fun GeneratorPanel(controller: GeneratorController, action: SuggestionAction, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ModeChooser(controller)

        if (controller.mode == GeneratorMode.CUSTOM) {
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

        val wordSpec = controller.wordSpec
        if (wordSpec == null) RandomControls(controller) else WordControls(controller, wordSpec)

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

        // Senha com cara de complicada e pouca força engana: o aviso diz isso com todas as letras.
        if (controller.weak) {
            val warning = if (controller.mode == GeneratorMode.CUSTOM) R.string.generator_weak_custom else R.string.generator_weak_words
            // Região viva: o leitor de tela anuncia o alerta quando ele aparece, sem o foco ir até lá.
            Callout(
                Icons.Rounded.Warning,
                stringResource(warning),
                CalloutTone.WARNING,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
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
                        // Lista vazia tem duas causas: falta a palavra, ou toda senha que estas opções
                        // conseguem produzir já foi usada no item.
                        text = stringResource(
                            if (controller.needsWord) R.string.generator_empty_word else R.string.generator_empty_options
                        ),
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

/** Os modos são seis: em vez de dividir uma faixa, que cortaria os nomes, ficam em fichas que quebram de linha. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeChooser(controller: GeneratorController) {
    val names = stringArrayResource(R.array.generator_mode_names)
    val descriptions = stringArrayResource(R.array.generator_mode_descriptions)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GeneratorMode.entries.forEach { mode ->
            OptionChip(names[mode.ordinal], selected = mode == controller.mode, singleChoice = true, onClick = {
                controller.selectMode(mode)
            })
        }
    }
    Text(
        text = descriptions[controller.mode.ordinal],
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RandomControls(controller: GeneratorController) {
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
        OptionChip(stringResource(R.string.generator_uppercase), spec.uppercase, onClick = controller::toggleUppercase)
        OptionChip(stringResource(R.string.generator_lowercase), spec.lowercase, onClick = controller::toggleLowercase)
        OptionChip(stringResource(R.string.generator_digits), spec.digits, onClick = controller::toggleDigits)
        OptionChip(stringResource(R.string.generator_symbols), spec.symbols, onClick = controller::toggleSymbols)
        OptionChip(stringResource(R.string.generator_avoid_ambiguous), spec.avoidAmbiguous, onClick = controller::toggleAvoidAmbiguous)
    }
}

/** Os controles dos modos com palavras: a quantidade, os tipos de caractere e, recolhido, o estilo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordControls(controller: GeneratorController, spec: WordPasswordSpec) {
    val counts = controller.mode.strategy?.wordCounts
    val decoration = spec.decoration
    // Cada modo tem o seu intervalo: o controle deslizante de um não serve ao outro.
    key(controller.mode) {
        when (val source = spec.source) {
            is WordSource.Independent -> if (counts != null) WordCountSlider(source.count, counts, controller::setWordCount)

            is WordSource.Natural -> if (counts != null) WordCountSlider(source.count, counts, controller::setWordCount)

            is WordSource.Custom -> if (decoration is Decoration.RandomBlock) {
                IntSlider(
                    label = pluralStringResource(R.plurals.generator_filler, decoration.length, decoration.length),
                    value = decoration.length,
                    range = GeneratorController.FILLER_RANGE,
                    onChange = controller::setFiller
                )
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OptionChip(stringResource(R.string.generator_uppercase), spec.uppercase) { controller.toggleWordUppercase() }
        OptionChip(stringResource(R.string.generator_lowercase), spec.lowercase) { controller.toggleWordLowercase() }
        OptionChip(stringResource(R.string.generator_digits), spec.digits) { controller.toggleWordDigits() }
        OptionChip(stringResource(R.string.generator_symbols), spec.symbols) { controller.toggleWordSymbols() }
    }

    TextButton(onClick = controller::toggleStyle) {
        Icon(
            if (controller.showStyle) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Text(
            stringResource(if (controller.showStyle) R.string.generator_style_hide else R.string.generator_style_show),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
    AnimatedVisibility(visible = controller.showStyle) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Todo separador é um símbolo: com os símbolos desligados não há o que escolher.
            if (spec.symbols) {
                ChoiceGroup(
                    title = stringResource(R.string.generator_separator),
                    labels = stringArrayResource(R.array.generator_separator_labels),
                    selected = spec.separator.ordinal,
                    onSelect = { controller.selectSeparator(Separator.entries[it]) }
                )
            }
            ChoiceGroup(
                title = stringResource(R.string.generator_placement),
                labels = stringArrayResource(R.array.generator_placement_labels),
                selected = spec.placement.ordinal,
                onSelect = { controller.selectPlacement(Placement.entries[it]) }
            )
            ChoiceGroup(
                title = stringResource(R.string.generator_substitution),
                labels = stringArrayResource(R.array.generator_substitution_labels),
                selected = spec.substitution.ordinal,
                onSelect = { controller.selectSubstitution(Substitution.entries[it]) }
            )
            Text(
                text = stringResource(R.string.generator_substitution_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun WordCountSlider(count: Int, range: IntRange, onChange: (Int) -> Unit) =
    IntSlider(pluralStringResource(R.plurals.generator_word_count, count, count), count, range, onChange)

/** Controle deslizante que só para em números inteiros, com o valor escrito no rótulo acima dele. */
@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    ControlLabel(label)
    val slider = rememberSliderState(
        value = value.toFloat(),
        steps = (range.last - range.first - 1).coerceAtLeast(0),
        trackRange = range.first.toFloat()..range.last.toFloat()
    )
    // Trocar a dificuldade muda o valor por fora do controle deslizante; mantém os dois iguais.
    LaunchedEffect(value) {
        if (slider.value.roundToInt() != value) slider.value = value.toFloat()
    }
    Slider(
        state = slider,
        onValueChange = { moved -> moved.roundToInt().let { if (it != value) onChange(it) } },
        modifier = Modifier.semantics { contentDescription = label }
    )
}

/** Escolha única entre opções cujos nomes não cabem lado a lado: fichas que quebram de linha. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceGroup(title: String, labels: Array<String>, selected: Int, onSelect: (Int) -> Unit) {
    ControlLabel(title)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            OptionChip(label, selected = index == selected, singleChoice = true, onClick = { onSelect(index) })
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

/**
 * @param singleChoice a ficha é uma entre várias de que só uma fica marcada (os modos, o separador).
 * O leitor de tela a anuncia como botão de opção; sem isso, a ficha do Material se diz caixa de seleção.
 */
@Composable
private fun OptionChip(label: String, selected: Boolean, singleChoice: Boolean = false, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = if (singleChoice) Modifier.semantics { role = Role.RadioButton } else Modifier,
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
            StrengthMeter(
                strength = suggestion.strength,
                modifier = Modifier.padding(top = 10.dp),
                showWarning = false,
                // Só nas senhas com palavras, em que a entropia da receita é o teto da estimativa.
                showBits = suggestion.entropyBits != null
            )
        }
    }
}

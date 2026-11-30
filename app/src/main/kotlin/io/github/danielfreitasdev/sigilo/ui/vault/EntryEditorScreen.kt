package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.text.isDigitsOnly
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SectionLabel
import io.github.danielfreitasdev.sigilo.ui.components.SigiloBottomSheet
import io.github.danielfreitasdev.sigilo.ui.components.SigiloField
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.TonalButton
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorController
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorPanel
import io.github.danielfreitasdev.sigilo.ui.generator.SuggestionAction
import io.github.danielfreitasdev.sigilo.ui.guardVaultWrite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Validades oferecidas como atalho; 0 é "sem validade". Outros valores entram pelo campo "Outro". */
private val ROTATION_PRESETS = listOf(0, 30, 60, 90, 180)

class EntryEditorViewModel(
    private val vault: VaultRepository,
    private val strengthService: StrengthService,
    generator: PasswordGenerator,
    private val notices: MutableStateFlow<AppNotice?>,
    private val id: String?
) : ViewModel() {
    val isNew = id == null
    private val existing = id?.let { vault.state.value.entry(it) }

    val title = TextFieldState(existing?.title.orEmpty())
    val username = TextFieldState(existing?.username.orEmpty())
    val url = TextFieldState(existing?.url.orEmpty())
    val notes = TextFieldState(existing?.notes.orEmpty())
    val password = TextFieldState()
    var rotationDays by mutableIntStateOf(existing?.rotationDays ?: 0)
        private set
    var customRotation by mutableStateOf(existing != null && existing.rotationDays !in ROTATION_PRESETS)
        private set
    val customDays = TextFieldState(if (customRotation) rotationDays.toString() else "")
    var strength by mutableStateOf<PasswordStrength?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    val suggestions: GeneratorController? = if (isNew) GeneratorController(generator, strengthService, viewModelScope) else null

    /** Ao sair da tela ou trancar o cofre, a senha digitada não fica no campo nem no "desfazer" dele. */
    override fun onCleared() = password.wipe()

    init {
        if (isNew) {
            viewModelScope.launch {
                snapshotFlow {
                    Triple(password.text.toString(), title.text.toString(), username.text.toString())
                }.collectLatest { (secret, name, user) ->
                    strength = if (secret.isEmpty()) null else strengthService.estimate(secret, listOf(name, user))
                }
            }
        }
    }

    private val chosenDays: Int? get() = if (customRotation) customDays.text.toString().toIntOrNull() else rotationDays

    val rotationIsValid: Boolean
        get() = chosenDays?.let { it in 1..EntryDetails.MAX_ROTATION_DAYS || (!customRotation && it == 0) } ?: false

    val canSave: Boolean
        get() = title.text.isNotBlank() && (!isNew || password.text.isNotEmpty()) && rotationIsValid && !saving

    fun selectPreset(days: Int) {
        customRotation = false
        rotationDays = days
    }

    fun selectCustom() {
        customRotation = true
    }

    fun save(onSaved: (id: String) -> Unit) {
        if (!canSave) return
        saving = true
        viewModelScope.launch {
            var saved = false
            try {
                val details = EntryDetails(
                    title = title.text.toString(),
                    username = username.text.toString(),
                    url = url.text.toString(),
                    notes = notes.text.toString(),
                    rotationDays = chosenDays ?: 0
                )
                saved = notices.guardVaultWrite {
                    val entry = if (id == null) vault.addEntry(details, password.text.toString()) else vault.updateDetails(id, details)
                    onSaved(entry.id)
                }
            } finally {
                // Depois de salvar, o botão continua ocupado até a tela sair de cena: liberá-lo durante
                // a animação de saída deixava um segundo toque cadastrar o item em dobro.
                if (!saved) saving = false
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditorScreen(id: String?, onBack: () -> Unit, onSaved: (id: String) -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { EntryEditorViewModel(container.vault, container.strength, container.generator, container.notices, id) }
    var showSuggestions by remember { mutableStateOf(false) }

    FloatingScaffold(
        onBack = onBack,
        dock = {
            PrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = { viewModel.save(onSaved) },
                enabled = viewModel.canSave || viewModel.saving,
                loading = viewModel.saving,
                icon = Icons.Rounded.Check,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenTitle(
                title = stringResource(if (viewModel.isNew) R.string.editor_title_new else R.string.editor_title_edit),
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LineField(viewModel.title, R.string.field_entry_title, R.string.field_entry_title_hint, KeyboardCapitalization.Sentences)
            // Login e endereço são digitados ao pé da letra: o corretor trocaria "daniel" por "Daniel".
            LineField(viewModel.username, R.string.field_entry_username, R.string.field_entry_username_hint, autoCorrect = false)
            LineField(
                viewModel.url,
                R.string.field_entry_url,
                R.string.field_entry_url_hint,
                keyboardType = KeyboardType.Uri,
                autoCorrect = false
            )

            if (viewModel.isNew) {
                SecretField(viewModel.password, stringResource(R.string.label_password), modifier = Modifier.padding(top = 12.dp))
                StrengthMeter(viewModel.strength)
                TonalButton(
                    text = stringResource(R.string.editor_suggest),
                    onClick = { showSuggestions = true },
                    icon = Icons.Rounded.AutoAwesome,
                    modifier = Modifier.align(Alignment.Start)
                )
            }

            SectionLabel(stringResource(R.string.editor_rotation_title))
            Text(
                text = stringResource(R.string.editor_rotation_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (days in ROTATION_PRESETS) {
                    RotationChip(
                        label = if (days ==
                            0
                        ) {
                            stringResource(R.string.editor_rotation_never)
                        } else {
                            pluralStringResource(R.plurals.days, days, days)
                        },
                        selected = !viewModel.customRotation && viewModel.rotationDays == days,
                        onClick = { viewModel.selectPreset(days) }
                    )
                }
                RotationChip(stringResource(R.string.editor_rotation_other), viewModel.customRotation, viewModel::selectCustom)
            }
            if (viewModel.customRotation) {
                SigiloField(
                    state = viewModel.customDays,
                    label = stringResource(R.string.editor_rotation_custom),
                    isError = viewModel.customDays.text.isNotEmpty() && !viewModel.rotationIsValid,
                    inputTransformation = InputTransformation.maxLengthTrim(4).then {
                        if (!asCharSequence().isDigitsOnly()) revertAllChanges()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
                )
            }

            SigiloField(
                state = viewModel.notes,
                label = stringResource(R.string.field_notes),
                modifier = Modifier.padding(top = 12.dp),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )
        }
    }

    val suggestions = viewModel.suggestions
    if (showSuggestions && suggestions != null) {
        // Só "fechada" e "aberta por inteiro": o painel é comprido e não faz sentido parar no meio.
        val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        SigiloBottomSheet(
            onDismissRequest = { showSuggestions = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(bottom = 28.dp)) {
                Text(
                    stringResource(R.string.editor_suggest),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                GeneratorPanel(suggestions, SuggestionAction.USE, onPick = { picked ->
                    viewModel.password.setTextAndPlaceCursorAtEnd(picked)
                    showSuggestions = false
                })
            }
        }
    }
}

@Composable
private fun LineField(
    state: TextFieldState,
    label: Int,
    placeholder: Int,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    autoCorrect: Boolean = true
) {
    SigiloField(
        state = state,
        label = stringResource(label),
        placeholder = stringResource(placeholder),
        inputTransformation = InputTransformation.maxLengthTrim(200),
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrect,
            keyboardType = keyboardType,
            imeAction = ImeAction.Next
        )
    )
}

@Composable
private fun RotationChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) }, shape = CircleShape)
}

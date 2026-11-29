package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.model.PasswordReuse
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.PasswordText
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorController
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorPanel
import io.github.danielfreitasdev.sigilo.ui.generator.SuggestionAction
import io.github.danielfreitasdev.sigilo.ui.guardVaultWrite
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ChangePasswordViewModel(
    private val vault: VaultRepository,
    private val strengthService: StrengthService,
    generator: PasswordGenerator,
    private val notices: MutableStateFlow<AppNotice?>,
    private val id: String
) : ViewModel() {
    /** Retrato do item ao abrir a tela; a troca em si é gravada pelo repositório. */
    val entry: VaultEntry? = vault.state.value.entry(id)
    val newPassword = TextFieldState()
    var strength by mutableStateOf<PasswordStrength?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    // As sugestões nunca repetem a senha atual nem qualquer uma do histórico deste item.
    val suggestions =
        GeneratorController(generator, strengthService, viewModelScope, exclude = { entry?.allPasswords.orEmpty() })

    init {
        viewModelScope.launch {
            snapshotFlow { newPassword.text.toString() }.collectLatest { secret ->
                strength =
                    if (secret.isEmpty()) {
                        null
                    } else {
                        strengthService.estimate(
                            secret,
                            listOfNotNull(entry?.title, entry?.username)
                        )
                    }
            }
        }
    }

    val reuse: PasswordReuse? get() = newPassword.text.toString().takeIf { it.isNotEmpty() }?.let { entry?.reuseOf(it) }

    val canSave: Boolean get() = newPassword.text.isNotEmpty() && reuse != PasswordReuse.Current && !saving

    /** @param onSaved recebe a senha recém-gravada, para ser copiada só depois de estar a salvo. */
    fun save(onSaved: (newPassword: String) -> Unit) {
        if (!canSave) return
        saving = true
        viewModelScope.launch {
            try {
                val chosen = newPassword.text.toString()
                notices.guardVaultWrite {
                    vault.changePassword(id, chosen)
                    onSaved(chosen)
                }
            } finally {
                saving = false
            }
        }
    }
}

@Composable
fun ChangePasswordScreen(id: String, onBack: () -> Unit, onSaved: (newPassword: String) -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { ChangePasswordViewModel(container.vault, container.strength, container.generator, container.notices, id) }
    val copy = rememberSecretCopier()
    val entry = viewModel.entry
    if (entry == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var confirmReuse by remember { mutableStateOf(false) }
    val reuse = viewModel.reuse

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.change_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.change_intro, entry.title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // A senha atual fica à mão: o sistema costuma pedi-la antes de aceitar a nova.
            var revealed by remember { mutableStateOf(false) }
            val currentLabel = stringResource(R.string.label_current_password)
            SigiloCard {
                Text(
                    stringResource(R.string.change_step_current),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PasswordText(entry.password, revealed, modifier = Modifier.weight(1f))
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(
                                if (revealed) R.string.action_hide else R.string.action_show
                            )
                        )
                    }
                    IconButton(onClick = { copy(currentLabel, entry.password) }) {
                        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy_current))
                    }
                }
            }

            val newLabel = stringResource(R.string.label_new_password)
            SigiloCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // De propósito não há "copiar" aqui: a senha nova só vai para a área de
                    // transferência depois de salva. Copiar antes convidaria a trocá-la no sistema e
                    // perdê-la se o cofre trancasse no caminho.
                    SecretField(state = viewModel.newPassword, label = newLabel, isError = reuse != null)
                    StrengthMeter(viewModel.strength)
                    when (reuse) {
                        PasswordReuse.Current -> ReuseWarning(stringResource(R.string.change_same_as_current))

                        is PasswordReuse.Previous -> ReuseWarning(
                            stringResource(R.string.change_already_used, formatDate(reuse.usedUntil))
                        )

                        null -> Unit
                    }
                }
            }

            GradientButton(
                text = stringResource(R.string.change_save),
                onClick = { if (reuse is PasswordReuse.Previous) confirmReuse = true else viewModel.save(onSaved) },
                enabled = viewModel.canSave || viewModel.saving,
                loading = viewModel.saving,
                icon = Icons.Rounded.Check,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                stringResource(R.string.change_suggestions_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 10.dp)
            )
            GeneratorPanel(viewModel.suggestions, SuggestionAction.USE, onPick = {
                viewModel.newPassword.setTextAndPlaceCursorAtEnd(it)
            })
        }
    }

    if (confirmReuse) {
        ConfirmDialog(
            title = stringResource(R.string.change_reuse_title),
            text = stringResource(R.string.change_reuse_text),
            confirm = stringResource(R.string.change_reuse_confirm),
            onConfirm = {
                confirmReuse = false
                viewModel.save(onSaved)
            },
            onDismiss = { confirmReuse = false }
        )
    }
}

@Composable
private fun ReuseWarning(text: String) {
    val tint = LocalSigiloColors.current.danger
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Warning, contentDescription = null, tint = tint)
        Text(text, color = tint, style = MaterialTheme.typography.bodySmall)
    }
}

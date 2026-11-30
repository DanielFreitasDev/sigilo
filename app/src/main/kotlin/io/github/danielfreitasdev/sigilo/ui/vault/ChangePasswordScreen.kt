package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.danielfreitasdev.sigilo.core.model.wellFormed
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.Callout
import io.github.danielfreitasdev.sigilo.ui.components.CalloutTone
import io.github.danielfreitasdev.sigilo.ui.components.CopyButton
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.PasswordText
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SectionLabel
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.rememberReveal
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorController
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorPanel
import io.github.danielfreitasdev.sigilo.ui.generator.SuggestionAction
import io.github.danielfreitasdev.sigilo.ui.guardVaultWrite
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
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

    /** Ao sair da tela ou trancar o cofre, a senha digitada não fica no campo nem no "desfazer" dele. */
    override fun onCleared() = newPassword.wipe()

    init {
        viewModelScope.launch {
            snapshotFlow { newPassword.text.toString() }.collectLatest { secret ->
                // As senhas já usadas no item entram como pistas conhecidas: trocar "Senha@2024" por
                // "Senha@2025" não pode sair como uma senha forte.
                strength = if (secret.isEmpty()) null else strengthService.estimate(secret, knownHints)
            }
        }
    }

    private val knownHints: List<String> = listOfNotNull(entry?.title, entry?.username) + entry?.allPasswords.orEmpty()

    // Compara o texto como ele será gravado (veja `wellFormed`), que é como o histórico o guarda.
    val reuse: PasswordReuse? get() = newPassword.text.toString().takeIf { it.isNotEmpty() }?.let { entry?.reuseOf(it.wellFormed()) }

    val canSave: Boolean get() = newPassword.text.isNotEmpty() && reuse != PasswordReuse.Current && !saving

    /** @param onSaved recebe a senha recém-gravada, para ser copiada só depois de estar a salvo. */
    fun save(onSaved: (newPassword: String) -> Unit) {
        if (!canSave) return
        saving = true
        viewModelScope.launch {
            var saved = false
            try {
                val chosen = newPassword.text.toString()
                saved = notices.guardVaultWrite {
                    // Entrega a senha como ficou gravada, e não como foi digitada: o que o dono cola
                    // no sistema tem de ser exatamente o que o cofre guarda.
                    onSaved(vault.changePassword(id, chosen).password)
                }
            } finally {
                // Depois de salvar, o botão continua ocupado até a tela sair de cena: um segundo
                // toque durante a animação de saída tentaria trocar para a mesma senha.
                if (!saved) saving = false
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

    FloatingScaffold(
        onBack = onBack,
        dock = {
            PrimaryButton(
                text = stringResource(R.string.change_save),
                onClick = { if (reuse is PasswordReuse.Previous) confirmReuse = true else viewModel.save(onSaved) },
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
                title = stringResource(R.string.change_title),
                subtitle = stringResource(R.string.change_intro, entry.title),
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // A senha atual fica à mão: o sistema costuma pedi-la antes de aceitar a nova.
            var revealed by rememberReveal()
            val currentLabel = stringResource(R.string.label_current_password)
            SigiloCard {
                FieldLabel(stringResource(R.string.change_step_current))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PasswordText(entry.password, revealed, modifier = Modifier.weight(1f))
                    RevealButton(revealed) { revealed = !revealed }
                    CopyButton(stringResource(R.string.action_copy_current), { copy(currentLabel, entry.password) })
                }
            }

            // De propósito não há "copiar" aqui: a senha nova só vai para a área de transferência
            // depois de salva. Copiar antes convidaria a trocá-la no sistema e perdê-la se o cofre
            // trancasse no caminho.
            SecretField(
                state = viewModel.newPassword,
                label = stringResource(R.string.label_new_password),
                isError = reuse != null,
                modifier = Modifier.padding(top = 4.dp)
            )
            StrengthMeter(viewModel.strength)
            when (reuse) {
                PasswordReuse.Current -> Callout(Icons.Rounded.Warning, stringResource(R.string.change_same_as_current), CalloutTone.DANGER)

                is PasswordReuse.Previous -> Callout(
                    Icons.Rounded.Warning,
                    stringResource(R.string.change_already_used, formatDate(reuse.usedUntil)),
                    CalloutTone.DANGER
                )

                null -> Unit
            }

            SectionLabel(stringResource(R.string.change_suggestions_title))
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

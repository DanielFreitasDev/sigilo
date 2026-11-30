package io.github.danielfreitasdev.sigilo.ui.settings

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.BuildConfig
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.data.BackupStatus
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.LocalBackupPickers
import io.github.danielfreitasdev.sigilo.ui.LocalSnackbar
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.IconBadge
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SectionLabel
import io.github.danielfreitasdev.sigilo.ui.components.Segment
import io.github.danielfreitasdev.sigilo.ui.components.SegmentGroup
import io.github.danielfreitasdev.sigilo.ui.components.SegmentPosition
import io.github.danielfreitasdev.sigilo.ui.components.SegmentedControl
import io.github.danielfreitasdev.sigilo.ui.components.SigiloAlertDialog
import io.github.danielfreitasdev.sigilo.ui.components.SigiloField
import io.github.danielfreitasdev.sigilo.ui.components.TonalButton
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private enum class Choice { AUTO_LOCK, CLIPBOARD, USERNAME, ABOUT }

@Composable
fun SettingsScreen(onChangeMasterPassword: () -> Unit) {
    val container = LocalAppContainer.current
    val snackbar = LocalSnackbar.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    var dialog by remember { mutableStateOf<Choice?>(null) }
    val masterPasswordGate = viewModel {
        ConfirmMasterPasswordViewModel(
            container.vault,
            container.settings,
            container.monotonicClock,
            container.autoLocker,
            container.notices
        )
    }
    // Reconsulta ao voltar para o app: o usuário pode ter ido cadastrar uma digital no Android.
    var biometricAvailability by remember { mutableStateOf(container.biometrics.availability()) }
    LifecycleResumeEffect(Unit) {
        biometricAvailability = container.biometrics.availability()
        onPauseOrDispose { }
    }

    val backup by container.backup.status.collectAsStateWithLifecycle()
    val pickers = LocalBackupPickers.current

    FloatingScaffold(onBack = null) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = ScreenPadding)
        ) {
            ScreenTitle(stringResource(R.string.settings_title), Modifier.padding(top = 8.dp, bottom = 6.dp))

            SectionLabel(stringResource(R.string.settings_section_appearance))
            Segment(SegmentPosition.ONLY) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.settings_theme),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    SegmentedControl(
                        options = stringArrayResource(R.array.theme_labels).toList(),
                        selected = settings.themeMode.ordinal,
                        onSelect = { index -> scope.launch { container.settings.setThemeMode(ThemeMode.entries[index]) } }
                    )
                }
            }

            SectionLabel(stringResource(R.string.settings_section_security))
            SegmentGroup(
                Modifier,
                { position ->
                    SwitchRow(
                        position = position,
                        icon = Icons.Rounded.Fingerprint,
                        title = stringResource(R.string.settings_biometric),
                        text = stringResource(
                            when (biometricAvailability) {
                                BiometricAvailability.AVAILABLE -> R.string.settings_biometric_text
                                BiometricAvailability.NOT_ENROLLED -> R.string.settings_biometric_not_enrolled
                                BiometricAvailability.UNSUPPORTED -> R.string.settings_biometric_unsupported
                            }
                        ),
                        checked = settings.biometricEnabled,
                        enabled = biometricAvailability == BiometricAvailability.AVAILABLE && activity != null,
                        onChange = { enable ->
                            // Desligar fecha uma porta e não pede nada; ligar abre uma, e pede a senha mestra.
                            if (enable) {
                                masterPasswordGate.ask(ProtectedAction.ENABLE_BIOMETRICS)
                            } else {
                                scope.launch {
                                    container.biometrics.disable()
                                }
                            }
                        }
                    )
                },
                { position ->
                    NavigationRow(
                        position,
                        Icons.Rounded.Timer,
                        stringResource(R.string.settings_auto_lock),
                        autoLockLabel(settings.autoLockSeconds)
                    ) {
                        dialog = Choice.AUTO_LOCK
                    }
                },
                { position ->
                    NavigationRow(
                        position = position,
                        icon = Icons.Rounded.ContentPaste,
                        title = stringResource(R.string.settings_clipboard),
                        text = pluralStringResource(R.plurals.seconds, settings.clipboardClearSeconds, settings.clipboardClearSeconds)
                    ) { dialog = Choice.CLIPBOARD }
                },
                { position ->
                    SwitchRow(
                        position = position,
                        icon = Icons.Rounded.Screenshot,
                        title = stringResource(R.string.settings_screenshots),
                        text = stringResource(R.string.settings_screenshots_text),
                        checked = settings.blockScreenshots,
                        onChange = { block ->
                            if (block) {
                                scope.launch {
                                    container.settings.setBlockScreenshots(true)
                                }
                            } else {
                                masterPasswordGate.ask(ProtectedAction.ALLOW_SCREENSHOTS)
                            }
                        }
                    )
                },
                { position ->
                    NavigationRow(
                        position,
                        Icons.Rounded.Key,
                        stringResource(R.string.settings_master_password),
                        stringResource(R.string.settings_master_password_text),
                        onChangeMasterPassword
                    )
                }
            )

            SectionLabel(stringResource(R.string.settings_section_backup))
            // O cofre só sai do app, mesmo cifrado, com a senha mestra: fora dele o arquivo pode ser
            // atacado sem limite de tentativas, e abre para sempre com a senha de hoje.
            BackupSection(
                backup,
                onEnableAuto = { masterPasswordGate.ask(ProtectedAction.SET_AUTO_BACKUP) },
                onSaveCopy = { masterPasswordGate.ask(ProtectedAction.SAVE_COPY) },
                onSendCopy = { masterPasswordGate.ask(ProtectedAction.SEND_COPY) }
            )

            SectionLabel(stringResource(R.string.settings_section_account))
            SegmentGroup(
                Modifier,
                { position ->
                    NavigationRow(position, Icons.Rounded.Person, stringResource(R.string.field_username), settings.username) {
                        dialog = Choice.USERNAME
                    }
                },
                { position ->
                    NavigationRow(
                        position,
                        Icons.Rounded.WifiOff,
                        stringResource(R.string.settings_offline),
                        stringResource(R.string.settings_offline_text),
                        onClick = null
                    )
                },
                { position ->
                    NavigationRow(
                        position,
                        Icons.Rounded.Info,
                        stringResource(R.string.settings_about),
                        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
                    ) { dialog = Choice.ABOUT }
                }
            )
        }
    }

    ConfirmMasterPasswordDialog(masterPasswordGate) { action ->
        when (action) {
            ProtectedAction.ENABLE_BIOMETRICS -> {
                val key = if (activity == null) null else container.vault.copyOfVaultKey()
                if (activity != null && key != null) {
                    val result = try {
                        container.biometrics.enroll(activity, key)
                    } finally {
                        key.fill(0)
                    }
                    // O aviso não pode prender a confirmação enquanto estiver na tela.
                    if (result is BiometricEnrollResult.Failed) scope.launch { snackbar.showSnackbar(result.message) }
                }
            }

            ProtectedAction.ALLOW_SCREENSHOTS -> container.settings.setBlockScreenshots(false)

            ProtectedAction.SET_AUTO_BACKUP -> pickers.chooseAutoDestination(resources.getString(R.string.backup_auto_file_name))

            ProtectedAction.SAVE_COPY -> pickers.saveCopy(container.backup.suggestedFileName())

            ProtectedAction.SEND_COPY -> container.backup.shareIntent()?.let { send ->
                // Em tarefa própria: dentro da do Sigilo, a tela do app de destino (um e-mail sendo
                // escrito, por exemplo) seria destruída ao reabrir o Sigilo pelo ícone.
                val chooser = Intent.createChooser(send, resources.getString(R.string.settings_backup_share_title))
                activity?.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    when (dialog) {
        Choice.AUTO_LOCK -> OptionsDialog(
            title = stringResource(R.string.settings_auto_lock),
            options = AppSettings.AUTO_LOCK_OPTIONS,
            selected = settings.autoLockSeconds,
            label = { autoLockLabel(it) },
            onSelect = { scope.launch { container.settings.setAutoLockSeconds(it) } },
            onDismiss = { dialog = null }
        )

        Choice.CLIPBOARD -> OptionsDialog(
            title = stringResource(R.string.settings_clipboard),
            options = AppSettings.CLIPBOARD_CLEAR_OPTIONS,
            selected = settings.clipboardClearSeconds,
            label = { pluralStringResource(R.plurals.seconds, it, it) },
            onSelect = { scope.launch { container.settings.setClipboardClearSeconds(it) } },
            onDismiss = { dialog = null }
        )

        Choice.USERNAME -> UsernameDialog(
            current = settings.username,
            onSave = { scope.launch { container.settings.setUsername(it) } },
            onDismiss = { dialog = null }
        )

        Choice.ABOUT -> SigiloAlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_about_title, BuildConfig.VERSION_NAME)) },
            text = { Text(stringResource(R.string.settings_about_text), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.action_close)) } }
        )

        null -> Unit
    }
}

/**
 * Backup e troca de aparelho. Três caminhos para o mesmo arquivo cifrado: mantê-lo em dia sozinho
 * num lugar escolhido uma vez, salvar uma cópia agora, ou mandá-lo direto para outro aparelho.
 */
@Composable
private fun BackupSection(backup: BackupStatus, onEnableAuto: () -> Unit, onSaveCopy: () -> Unit, onSendCopy: () -> Unit) {
    val container = LocalAppContainer.current
    val destination = backup.autoDestination

    SegmentGroup(
        Modifier,
        { position ->
            SwitchRow(
                position = position,
                icon = Icons.Rounded.CloudSync,
                title = stringResource(R.string.settings_auto_backup),
                text = when {
                    destination == null -> stringResource(R.string.settings_auto_backup_off)
                    backup.autoFailed -> stringResource(R.string.settings_auto_backup_failing, destination)
                    backup.pendingChanges -> stringResource(R.string.settings_auto_backup_pending, destination)
                    else -> stringResource(R.string.settings_auto_backup_ok, destination)
                },
                checked = destination != null,
                enabled = backup.hasVault,
                // Ligar passa pela senha mestra: daí em diante o cofre sai do aparelho sozinho.
                onChange = { enable -> if (enable) onEnableAuto() else container.backup.disableAutoBackup() }
            )
        },
        { position ->
            val last = backup.lastBackupAt
            NavigationRow(
                position = position,
                icon = Icons.Rounded.Save,
                title = stringResource(R.string.settings_backup),
                text = if (last ==
                    null
                ) {
                    stringResource(R.string.settings_backup_never)
                } else {
                    stringResource(R.string.settings_backup_last, formatDay(last))
                },
                onClick = onSaveCopy
            )
        },
        { position ->
            NavigationRow(
                position = position,
                icon = Icons.Rounded.Devices,
                title = stringResource(R.string.settings_backup_share),
                text = stringResource(R.string.settings_backup_share_text),
                onClick = onSendCopy
            )
        }
    )
    if (backup.autoFailed) {
        TonalButton(
            text = stringResource(R.string.settings_auto_backup_retry),
            onClick = container.backup::retryAutoBackup,
            icon = Icons.Rounded.Refresh,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
    Text(
        text = stringResource(R.string.settings_backup_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp)
    )
}

private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun formatDay(epochMillis: Long): String = DAY.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

@Composable
private fun autoLockLabel(seconds: Int): String = when {
    seconds == 0 -> stringResource(R.string.settings_auto_lock_immediately)
    seconds < 60 -> pluralStringResource(R.plurals.seconds, seconds, seconds)
    else -> pluralStringResource(R.plurals.minutes, seconds / 60, seconds / 60)
}

@Composable
private fun RowBody(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text.isNotBlank()) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val RowPadding = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)

@Composable
private fun NavigationRow(position: SegmentPosition, icon: ImageVector, title: String, text: String, onClick: (() -> Unit)?) {
    Segment(position = position, onClick = onClick) {
        Row(RowPadding.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RowBody(icon, title, text, Modifier.weight(1f))
            if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    position: SegmentPosition,
    icon: ImageVector,
    title: String,
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Segment(position) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .then(RowPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RowBody(icon, title, text, Modifier.weight(1f).padding(end = 12.dp))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
private fun OptionsDialog(
    title: String,
    options: List<Int>,
    selected: Int,
    label: @Composable (Int) -> String,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    SigiloAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (option in options) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == selected, role = Role.RadioButton) {
                                onSelect(option)
                                onDismiss()
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), modifier = Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun UsernameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val name = rememberTextFieldState(current)
    SigiloAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.field_username)) },
        text = {
            SigiloField(
                state = name,
                label = stringResource(R.string.field_username),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done)
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.text.isNotBlank(),
                onClick = {
                    onSave(name.text.toString())
                    onDismiss()
                }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

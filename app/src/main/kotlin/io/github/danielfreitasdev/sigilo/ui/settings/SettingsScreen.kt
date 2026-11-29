package io.github.danielfreitasdev.sigilo.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import io.github.danielfreitasdev.sigilo.BuildConfig
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.LocalBackupPicker
import io.github.danielfreitasdev.sigilo.ui.LocalSnackbar
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.TintedIcon
import java.time.LocalDate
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
    // Reconsulta ao voltar para o app: o usuário pode ter ido cadastrar uma digital no Android.
    var biometricAvailability by remember { mutableStateOf(container.biometrics.availability()) }
    LifecycleResumeEffect(Unit) {
        biometricAvailability = container.biometrics.availability()
        onPauseOrDispose { }
    }

    val pickBackupDestination = LocalBackupPicker.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Section(R.string.settings_section_appearance)
        SigiloCard {
            Text(
                stringResource(R.string.settings_theme),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            val labels = stringArrayResource(R.array.theme_labels)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { scope.launch { container.settings.setThemeMode(mode) } },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)
                    ) { Text(labels[index]) }
                }
            }
        }

        Section(R.string.settings_section_security)
        SigiloCard {
            SwitchRow(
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
                    scope.launch {
                        if (!enable) {
                            container.biometrics.disable()
                        } else if (activity != null) {
                            val key = container.vault.copyOfVaultKey() ?: return@launch
                            val result = try {
                                container.biometrics.enroll(activity, key)
                            } finally {
                                key.fill(0)
                            }
                            if (result is BiometricEnrollResult.Failed) snackbar.showSnackbar(result.message)
                        }
                    }
                }
            )
            RowDivider()
            NavigationRow(Icons.Rounded.Timer, stringResource(R.string.settings_auto_lock), autoLockLabel(settings.autoLockSeconds)) {
                dialog =
                    Choice.AUTO_LOCK
            }
            RowDivider()
            NavigationRow(
                icon = Icons.Rounded.ContentPaste,
                title = stringResource(R.string.settings_clipboard),
                text = pluralStringResource(R.plurals.seconds, settings.clipboardClearSeconds, settings.clipboardClearSeconds)
            ) { dialog = Choice.CLIPBOARD }
            RowDivider()
            SwitchRow(
                icon = Icons.Rounded.Screenshot,
                title = stringResource(R.string.settings_screenshots),
                text = stringResource(R.string.settings_screenshots_text),
                checked = settings.blockScreenshots,
                onChange = { scope.launch { container.settings.setBlockScreenshots(it) } }
            )
            RowDivider()
            NavigationRow(
                Icons.Rounded.Key,
                stringResource(R.string.settings_master_password),
                stringResource(R.string.settings_master_password_text),
                onChangeMasterPassword
            )
        }

        Section(R.string.settings_section_backup)
        SigiloCard {
            NavigationRow(Icons.Rounded.Save, stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_text)) {
                scope.launch {
                    // Os bytes (já cifrados) ficam com o app, não com esta tela: o cofre pode trancar
                    // enquanto o usuário escolhe a pasta e a gravação acontece do mesmo jeito.
                    container.backupExport.prepare(container.vault.exportBackup())
                    pickBackupDestination(resources.getString(R.string.backup_file_name, LocalDate.now(container.clock).toString()))
                }
            }
        }

        Section(R.string.settings_section_account)
        SigiloCard {
            NavigationRow(Icons.Rounded.Person, stringResource(R.string.field_username), settings.username) { dialog = Choice.USERNAME }
            RowDivider()
            NavigationRow(
                Icons.Rounded.WifiOff,
                stringResource(R.string.settings_offline),
                stringResource(R.string.settings_offline_text),
                onClick = null
            )
            RowDivider()
            NavigationRow(
                Icons.Rounded.Info,
                stringResource(R.string.settings_about),
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
            ) {
                dialog = Choice.ABOUT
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

        Choice.ABOUT -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_about_title, BuildConfig.VERSION_NAME)) },
            text = { Text(stringResource(R.string.settings_about_text), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.action_close)) } }
        )

        null -> Unit
    }
}

@Composable
private fun autoLockLabel(seconds: Int): String = when {
    seconds == 0 -> stringResource(R.string.settings_auto_lock_immediately)
    seconds < 60 -> pluralStringResource(R.plurals.seconds, seconds, seconds)
    else -> pluralStringResource(R.plurals.minutes, seconds / 60, seconds / 60)
}

@Composable
private fun Section(title: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp)
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun RowBody(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TintedIcon(icon, MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text.isNotBlank()) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NavigationRow(icon: ImageVector, title: String, text: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().then(
            if (onClick !=
                null
            ) {
                Modifier.clickable(role = Role.Button, onClick = onClick)
            } else {
                Modifier
            }
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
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

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowBody(icon, title, text, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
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
    AlertDialog(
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.field_username)) },
        text = {
            OutlinedTextField(
                state = name,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                shape = MaterialTheme.shapes.medium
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

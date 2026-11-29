package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.model.Expiry
import io.github.danielfreitasdev.sigilo.core.model.PasswordRecord
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.EntryAvatar
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.PasswordText
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.expiredLabel
import io.github.danielfreitasdev.sigilo.ui.guardVaultWrite
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

internal fun formatDate(epochMillis: Long): String = DATE.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

internal fun VaultState.entry(id: String): VaultEntry? = (this as? VaultState.Unlocked)?.entries?.firstOrNull {
    it.id ==
        id
}

class EntryDetailViewModel(
    private val vault: VaultRepository,
    private val strengthService: StrengthService,
    private val notices: MutableStateFlow<AppNotice?>,
    private val id: String
) : ViewModel() {
    val entry: StateFlow<VaultEntry?> =
        vault.state.map { it.entry(id) }.stateIn(viewModelScope, SharingStarted.Eagerly, vault.state.value.entry(id))

    var strength by mutableStateOf<PasswordStrength?>(null)
        private set

    init {
        viewModelScope.launch {
            entry.map {
                it?.let { item -> Triple(item.password, item.title, item.username) }
            }.distinctUntilChanged().collectLatest { current ->
                strength =
                    current?.let { (password, title, username) ->
                        strengthService.estimate(password, listOf(title, username))
                    }
            }
        }
    }

    fun delete() {
        viewModelScope.launch { notices.guardVaultWrite { vault.deleteEntry(id) } }
    }

    fun deleteHistoryRecord(index: Int) {
        viewModelScope.launch { notices.guardVaultWrite { vault.deleteHistoryRecord(id, index) } }
    }
}

@Composable
fun EntryDetailScreen(id: String, onBack: () -> Unit, onEdit: () -> Unit, onChangePassword: () -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { EntryDetailViewModel(container.vault, container.strength, container.notices, id) }
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val copy = rememberSecretCopier()
    var confirmDelete by remember { mutableStateOf(false) }
    var historyToDelete by remember { mutableStateOf<Int?>(null) }

    // O item some quando é apagado (aqui ou em outra tela): não há mais o que mostrar.
    val current = entry
    if (current == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, stringResource(R.string.action_edit)) }
                    IconButton(onClick = {
                        confirmDelete = true
                    }) { Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete)) }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryAvatar(current.title, size = 64.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(
                        current.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (current.url.isNotBlank()) {
                        Text(
                            current.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (current.username.isNotBlank()) {
                val usernameLabel = stringResource(R.string.field_entry_username)
                SigiloCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                usernameLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(current.username, style = MaterialTheme.typography.bodyLarge)
                        }
                        IconButton(onClick = { copy(usernameLabel, current.username) }) {
                            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy_username))
                        }
                    }
                }
            }

            CurrentPasswordCard(current, viewModel.strength, onCopy = copy)

            val expiry = current.expiry(container.clock.millis())
            if (expiry !is Expiry.None) RotationCard(current, expiry)

            GradientButton(
                text = stringResource(R.string.detail_change_password),
                onClick = onChangePassword,
                icon = Icons.Rounded.Autorenew,
                modifier = Modifier.fillMaxWidth()
            )

            if (current.notes.isNotBlank()) {
                SigiloCard {
                    Text(
                        stringResource(R.string.field_notes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        current.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            Text(
                text = if (current.history.isEmpty()) {
                    stringResource(R.string.detail_history)
                } else {
                    pluralStringResource(R.plurals.detail_history_title, current.history.size, current.history.size)
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
            if (current.history.isEmpty()) {
                Text(
                    stringResource(R.string.detail_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            current.history.forEachIndexed { index, record ->
                HistoryRow(record, onCopy = copy, onDelete = { historyToDelete = index })
            }

            Text(
                text = stringResource(
                    R.string.detail_dates,
                    formatDate(current.createdAt),
                    formatDate(current.updatedAt)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_entry_title, current.title),
            text = stringResource(R.string.delete_entry_text),
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false }
        )
    }
    historyToDelete?.let { index ->
        ConfirmDialog(
            title = stringResource(R.string.delete_history_title),
            text = stringResource(R.string.delete_history_text),
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                historyToDelete = null
                viewModel.deleteHistoryRecord(index)
            },
            onDismiss = { historyToDelete = null }
        )
    }
}

@Composable
private fun CurrentPasswordCard(entry: VaultEntry, strength: PasswordStrength?, onCopy: (String, String) -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    val label = stringResource(R.string.label_password)
    SigiloCard {
        Text(
            stringResource(R.string.detail_current_password),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PasswordText(entry.password, revealed, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = { revealed = !revealed }, modifier = Modifier.weight(1f)) {
                Icon(
                    if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    stringResource(if (revealed) R.string.action_hide else R.string.action_show),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            FilledTonalButton(onClick = { onCopy(label, entry.password) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.action_copy), modifier = Modifier.padding(start = 8.dp))
            }
        }
        StrengthMeter(strength, modifier = Modifier.padding(top = 16.dp))
        Text(
            text = stringResource(R.string.detail_in_use_since, formatDate(entry.passwordSince)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

/** Anel que esvazia conforme o prazo de troca se aproxima. */
@Composable
private fun RotationCard(entry: VaultEntry, expiry: Expiry) {
    val colors = LocalSigiloColors.current
    val (daysLeft, tint) = when (expiry) {
        is Expiry.Valid -> expiry.daysLeft to MaterialTheme.colorScheme.primary
        is Expiry.Soon -> expiry.daysLeft to colors.warning
        is Expiry.Expired -> 0 to colors.danger
        Expiry.None -> return
    }
    val remaining by animateFloatAsState(
        targetValue = (daysLeft.toFloat() / entry.rotationDays).coerceIn(0f, 1f),
        animationSpec = tween(700),
        label = "prazo"
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    SigiloCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(64.dp)) {
                    val stroke = 7.dp.toPx()
                    val arc = Size(size.width - stroke, size.height - stroke)
                    val origin = Offset(stroke / 2, stroke / 2)
                    drawArc(track, 0f, 360f, useCenter = false, topLeft = origin, size = arc, style = Stroke(stroke))
                    drawArc(
                        tint,
                        -90f,
                        360f * remaining,
                        useCenter = false,
                        topLeft = origin,
                        size = arc,
                        style = Stroke(stroke, cap = StrokeCap.Round)
                    )
                }
                Text(daysLeft.toString(), style = MaterialTheme.typography.titleMedium, color = tint)
            }
            Column(Modifier.padding(start = 16.dp)) {
                val headline = when (expiry) {
                    is Expiry.Expired -> expiredLabel(expiry)
                    else -> pluralStringResource(R.plurals.expiry_soon, daysLeft, daysLeft)
                }
                Text(
                    headline.replaceFirstChar(Char::uppercaseChar),
                    style = MaterialTheme.typography.titleMedium,
                    color = tint
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.detail_rotation_info,
                        entry.rotationDays,
                        entry.rotationDays,
                        formatDate(entry.expiresAt ?: 0)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(record: PasswordRecord, onCopy: (String, String) -> Unit, onDelete: () -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    val label = stringResource(R.string.label_old_password)
    SigiloCard {
        Text(
            text = stringResource(R.string.detail_history_period, formatDate(record.since), formatDate(record.until)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            PasswordText(record.password, revealed, modifier = Modifier.weight(1f))
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(if (revealed) R.string.action_hide else R.string.action_show)
                )
            }
            IconButton(onClick = {
                onCopy(label, record.password)
            }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy)) }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete_from_history))
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

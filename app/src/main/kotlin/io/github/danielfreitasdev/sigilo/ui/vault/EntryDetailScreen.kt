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
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import io.github.danielfreitasdev.sigilo.ui.brand.EntrySigil
import io.github.danielfreitasdev.sigilo.ui.components.CopyButton
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.GlassIconButton
import io.github.danielfreitasdev.sigilo.ui.components.PasswordText
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.SectionLabel
import io.github.danielfreitasdev.sigilo.ui.components.Segment
import io.github.danielfreitasdev.sigilo.ui.components.SegmentGap
import io.github.danielfreitasdev.sigilo.ui.components.SegmentPosition
import io.github.danielfreitasdev.sigilo.ui.components.SigiloAlertDialog
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.expiredLabel
import io.github.danielfreitasdev.sigilo.ui.components.rememberReveal
import io.github.danielfreitasdev.sigilo.ui.guardVaultWrite
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import io.github.danielfreitasdev.sigilo.ui.theme.PasswordTextStyle
import io.github.danielfreitasdev.sigilo.ui.theme.TABULAR_FIGURES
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

internal fun VaultState.entry(id: String): VaultEntry? = (this as? VaultState.Unlocked)?.entries?.firstOrNull { it.id == id }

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

    FloatingScaffold(
        onBack = onBack,
        actions = {
            GlassIconButton(Icons.Rounded.Edit, stringResource(R.string.action_edit), onEdit)
            GlassIconButton(Icons.Rounded.Delete, stringResource(R.string.action_delete), { confirmDelete = true })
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
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // O selo do item em destaque: é o "rosto" desta senha. Ele se assenta ao abrir a
                // tela e para: uma animação sem fim manteria a tela sendo redesenhada o tempo todo.
                EntrySigil(current.title, size = 112.dp, settles = true)
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 16.dp).semantics { heading() }
                )
                if (current.url.isNotBlank()) {
                    Text(
                        text = current.url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            CurrentPasswordCard(current, viewModel.strength, onCopy = copy)

            if (current.username.isNotBlank()) {
                val usernameLabel = stringResource(R.string.field_entry_username)
                SigiloCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            FieldLabel(usernameLabel)
                            Text(current.username, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 2.dp))
                        }
                        CopyButton(stringResource(R.string.action_copy_username), { copy(usernameLabel, current.username) })
                    }
                }
            }

            val expiry = current.expiry(container.clock.millis())
            if (expiry !is Expiry.None) RotationCard(current, expiry)

            PrimaryButton(
                text = stringResource(R.string.detail_change_password),
                onClick = onChangePassword,
                icon = Icons.Rounded.Autorenew,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            )

            if (current.notes.isNotBlank()) {
                SigiloCard {
                    FieldLabel(stringResource(R.string.field_notes))
                    Text(current.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                }
            }

            SectionLabel(
                if (current.history.isEmpty()) {
                    stringResource(R.string.detail_history)
                } else {
                    pluralStringResource(R.plurals.detail_history_title, current.history.size, current.history.size)
                }
            )
            if (current.history.isEmpty()) {
                Text(
                    stringResource(R.string.detail_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
                    current.history.forEachIndexed { index, record ->
                        // A chave prende o estado "revelado" ao registro. Pela posição, apagar uma
                        // senha do meio da lista deixaria a de baixo aparecer em claro sem pedido.
                        key(record) {
                            HistoryRow(
                                record = record,
                                position = SegmentPosition.of(index, current.history.size),
                                onCopy = copy,
                                onDelete = { historyToDelete = index }
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.detail_dates, formatDate(current.createdAt), formatDate(current.updatedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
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
internal fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
internal fun RevealButton(revealed: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = stringResource(if (revealed) R.string.action_hide else R.string.action_show),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CurrentPasswordCard(entry: VaultEntry, strength: PasswordStrength?, onCopy: (String, String) -> Unit) {
    var revealed by rememberReveal()
    val label = stringResource(R.string.label_password)
    SigiloCard {
        FieldLabel(stringResource(R.string.detail_current_password))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PasswordText(
                password = entry.password,
                revealed = revealed,
                modifier = Modifier.weight(1f),
                style = PasswordTextStyle.copy(fontSize = 20.sp, lineHeight = 30.sp)
            )
            RevealButton(revealed) { revealed = !revealed }
            CopyButton(stringResource(R.string.action_copy), { onCopy(label, entry.password) })
        }
        StrengthMeter(strength, modifier = Modifier.padding(top = 10.dp))
        Text(
            text = stringResource(R.string.detail_in_use_since, formatDate(entry.passwordSince)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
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
        is Expiry.Expired -> 0 to MaterialTheme.colorScheme.error
        Expiry.None -> return
    }
    val remaining by animateFloatAsState(
        targetValue = (daysLeft.toFloat() / entry.rotationDays).coerceIn(0f, 1f),
        animationSpec = tween(900),
        label = "prazo"
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    SigiloCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(60.dp)) {
                    val stroke = 6.dp.toPx()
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
                Text(
                    text = daysLeft.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = tint
                )
            }
            Column(Modifier.padding(start = 16.dp)) {
                val headline = when (expiry) {
                    is Expiry.Expired -> expiredLabel(expiry)
                    else -> pluralStringResource(R.plurals.expiry_soon, daysLeft, daysLeft)
                }
                Text(headline.replaceFirstChar(Char::uppercaseChar), style = MaterialTheme.typography.titleMedium, color = tint)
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
private fun HistoryRow(record: PasswordRecord, position: SegmentPosition, onCopy: (String, String) -> Unit, onDelete: () -> Unit) {
    var revealed by rememberReveal()
    val label = stringResource(R.string.label_old_password)
    Segment(position) {
        Column(Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp, end = 4.dp)) {
            FieldLabel(stringResource(R.string.detail_history_period, formatDate(record.since), formatDate(record.until)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PasswordText(record.password, revealed, modifier = Modifier.weight(1f))
                RevealButton(revealed) { revealed = !revealed }
                CopyButton(stringResource(R.string.action_copy), { onCopy(label, record.password) })
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.action_delete_from_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    SigiloAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

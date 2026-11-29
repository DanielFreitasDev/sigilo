package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.model.Expiry
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.data.BackupStatus
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.brand.EntrySigil
import io.github.danielfreitasdev.sigilo.ui.brand.SealMark
import io.github.danielfreitasdev.sigilo.ui.components.Callout
import io.github.danielfreitasdev.sigilo.ui.components.CalloutTone
import io.github.danielfreitasdev.sigilo.ui.components.CopyButton
import io.github.danielfreitasdev.sigilo.ui.components.ExpiryBadge
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.GlassIconButton
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SectionLabel
import io.github.danielfreitasdev.sigilo.ui.components.Segment
import io.github.danielfreitasdev.sigilo.ui.components.SegmentGap
import io.github.danielfreitasdev.sigilo.ui.components.SegmentPosition
import io.github.danielfreitasdev.sigilo.ui.components.fittingStyle
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import io.github.danielfreitasdev.sigilo.ui.theme.TABULAR_FIGURES
import java.text.Collator
import java.text.Normalizer
import java.time.Clock
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeItem(val entry: VaultEntry, val expiry: Expiry)

data class HomeState(
    val total: Int = 0,
    val expiringSoon: Int = 0,
    val expired: Int = 0,
    /** Itens vencidos ou perto de vencer, os mais urgentes primeiro. */
    val needAttention: List<HomeItem> = emptyList(),
    val others: List<HomeItem> = emptyList(),
    val query: String = ""
)

class HomeViewModel(vault: VaultRepository, private val clock: Clock) : ViewModel() {
    val query = TextFieldState()

    // O valor inicial já sai do cofre aberto: começar de um estado vazio mostraria "seu cofre está
    // vazio" por um quadro a quem tem senhas guardadas.
    val state: StateFlow<HomeState> =
        combine(vault.state, snapshotFlow { query.text.toString() }) { vaultState, text -> build(vaultState.entries(), text.trim()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), build(vault.state.value.entries(), ""))

    private fun VaultState.entries(): List<VaultEntry> = (this as? VaultState.Unlocked)?.entries.orEmpty()

    private fun build(entries: List<VaultEntry>, text: String): HomeState {
        val now = clock.millis()
        val all = entries.map { HomeItem(it, it.expiry(now)) }
        val needle = text.searchable()
        val visible = if (needle.isEmpty()) {
            all
        } else {
            all.filter { item -> listOf(item.entry.title, item.entry.username, item.entry.url).any { needle in it.searchable() } }
        }
        val byTitle = compareBy<HomeItem, String>(TITLE_ORDER) { it.entry.title }
        val (urgent, calm) = visible.partition { it.expiry is Expiry.Expired || it.expiry is Expiry.Soon }
        return HomeState(
            total = all.size,
            expiringSoon = all.count { it.expiry is Expiry.Soon },
            expired = all.count { it.expiry is Expiry.Expired },
            needAttention = urgent.sortedWith(compareBy<HomeItem> { it.entry.expiresAt }.then(byTitle)),
            others = calm.sortedWith(byTitle),
            query = text
        )
    }

    private companion object {
        val COMBINING_MARKS = Regex("\\p{Mn}+")

        /** Ordem alfabética do português: ignora maiúsculas e acentos ("água" perto de "agenda"). */
        val TITLE_ORDER: Collator = Collator.getInstance(Locale.forLanguageTag("pt-BR")).apply { strength = Collator.PRIMARY }

        fun String.searchable(): String = COMBINING_MARKS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase()
    }
}

@Composable
fun HomeScreen(username: String, onOpen: (String) -> Unit, onCreate: () -> Unit, onOpenBackup: () -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { HomeViewModel(container.vault, container.clock) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backup by container.backup.status.collectAsStateWithLifecycle()
    val copy = rememberSecretCopier()
    val passwordLabel = stringResource(R.string.label_password)

    Box(Modifier.fillMaxSize()) {
        FloatingScaffold(onBack = null) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = ScreenPadding,
                    end = ScreenPadding,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(SegmentGap)
            ) {
                item(key = "cabecalho") {
                    Header(username, state, backup, viewModel.query, onLock = container.autoLocker::lockNow, onOpenBackup = onOpenBackup)
                }
                when {
                    state.total == 0 -> item(key = "vazio") { EmptyVault(onCreate, Modifier.fillParentMaxHeight(0.72f)) }

                    state.needAttention.isEmpty() && state.others.isEmpty() -> item(key = "nada") {
                        Text(
                            text = stringResource(R.string.home_no_results, state.query),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 48.dp)
                        )
                    }

                    else -> {
                        if (state.needAttention.isNotEmpty()) {
                            item(key = "titulo-atencao") { SectionLabel(stringResource(R.string.home_section_attention)) }
                            itemsIndexed(state.needAttention, key = { _, item -> entryKey(item.entry.id) }) { index, item ->
                                EntryRow(item, SegmentPosition.of(index, state.needAttention.size), Modifier.animateItem(), onOpen) {
                                    copy(passwordLabel, item.entry.password)
                                }
                            }
                        }
                        if (state.others.isNotEmpty()) {
                            if (state.needAttention.isNotEmpty()) {
                                item(key = "titulo-outras") { SectionLabel(stringResource(R.string.home_section_others)) }
                            } else {
                                item(key = "respiro") { Spacer(Modifier.height(10.dp)) }
                            }
                            itemsIndexed(state.others, key = { _, item -> entryKey(item.entry.id) }) { index, item ->
                                EntryRow(item, SegmentPosition.of(index, state.others.size), Modifier.animateItem(), onOpen) {
                                    copy(passwordLabel, item.entry.password)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    username: String,
    state: HomeState,
    backup: BackupStatus,
    query: TextFieldState,
    onLock: () -> Unit,
    onOpenBackup: () -> Unit
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(
                title = stringResource(R.string.home_title),
                eyebrow = if (username.isNotBlank()) stringResource(R.string.unlock_greeting, username) else null,
                modifier = Modifier.weight(1f)
            )
            GlassIconButton(Icons.Rounded.Lock, stringResource(R.string.action_lock), onLock)
        }
        if (state.total > 0) {
            Summary(state, Modifier.padding(top = 20.dp))
            BackupReminder(backup, onOpenBackup, Modifier.padding(top = 12.dp))
            SearchField(query, Modifier.padding(top = 12.dp, bottom = 4.dp))
        }
    }
}

/**
 * Lembrete de backup. O Android não avisa nenhum app antes de uma formatação, então a proteção é o
 * backup estar em dia, e o app dizer com clareza quando não está. Some quando não há o que avisar.
 */
@Composable
private fun BackupReminder(backup: BackupStatus, onOpenBackup: () -> Unit, modifier: Modifier = Modifier) {
    val lastBackupAt = backup.lastBackupAt
    when {
        backup.autoFailed -> Callout(
            Icons.Rounded.CloudOff,
            stringResource(R.string.home_backup_failing),
            CalloutTone.DANGER,
            modifier,
            onOpenBackup
        )

        lastBackupAt == null -> Callout(
            Icons.Rounded.Warning,
            stringResource(R.string.home_backup_never),
            CalloutTone.WARNING,
            modifier,
            onOpenBackup
        )

        // Com o automático ligado, a alteração pendente já está a caminho: não é caso de aviso.
        backup.pendingChanges && backup.autoDestination == null -> Callout(
            Icons.Rounded.Warning,
            stringResource(R.string.home_backup_stale, formatDate(lastBackupAt)),
            CalloutTone.NEUTRAL,
            modifier,
            onOpenBackup
        )
    }
}

/** Resumo do cofre numa faixa só: quantas senhas há e quantas pedem atenção. */
@Composable
private fun Summary(state: HomeState, modifier: Modifier = Modifier) {
    val colors = LocalSigiloColors.current
    val scheme = MaterialTheme.colorScheme
    val total = pluralStringResource(R.plurals.home_stat_total, state.total)
    val soon = stringResource(R.string.home_stat_soon)
    val expired = pluralStringResource(R.plurals.home_stat_expired, state.expired)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        BoxWithConstraints {
            // As três legendas dividem a faixa em partes iguais. Com a fonte do sistema ampliada,
            // "vencendo" não cabe na sua parte: as três encolhem juntas, em vez de uma ser cortada.
            val column = (maxWidth - StatDividerWidth * 2) / 3 - StatPadding * 2
            val labelStyle = fittingStyle(listOf(total, soon, expired), MaterialTheme.typography.labelMedium, column)
            Row(Modifier.height(IntrinsicSize.Min).padding(vertical = 16.dp)) {
                Stat(state.total, total, scheme.onSurface, labelStyle, Modifier.weight(1f))
                StatDivider()
                Stat(state.expiringSoon, soon, colors.warning, labelStyle, Modifier.weight(1f))
                StatDivider()
                Stat(state.expired, expired, scheme.error, labelStyle, Modifier.weight(1f))
            }
        }
    }
}

private val StatDividerWidth = 1.dp
private val StatPadding = 18.dp

@Composable
private fun StatDivider() {
    Surface(Modifier.fillMaxHeight().width(StatDividerWidth), color = MaterialTheme.colorScheme.outlineVariant) {}
}

/** Número em destaque com legenda; fica apagado quando é zero, para a cor só aparecer quando há o que avisar. */
@Composable
private fun Stat(value: Int, label: String, accent: Color, labelStyle: TextStyle, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = StatPadding)) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = if (value > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(label, style = labelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun SearchField(query: TextFieldState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        state = query,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.home_search)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.text.isNotEmpty()) {
            {
                IconButton(onClick = { query.clearText() }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear))
                }
            }
        } else {
            null
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = scheme.surfaceContainerLow,
            focusedContainerColor = scheme.surfaceContainerLow,
            unfocusedBorderColor = scheme.outline,
            unfocusedPlaceholderColor = scheme.onSurfaceVariant,
            focusedPlaceholderColor = scheme.onSurfaceVariant,
            unfocusedLeadingIconColor = scheme.onSurfaceVariant,
            unfocusedTrailingIconColor = scheme.onSurfaceVariant
        )
    )
}

@Composable
private fun EntryRow(item: HomeItem, position: SegmentPosition, modifier: Modifier, onOpen: (String) -> Unit, onCopy: () -> Unit) {
    Segment(position = position, modifier = modifier, onClick = { onOpen(item.entry.id) }) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            EntrySigil(item.entry.title)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(item.entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = item.entry.username.ifBlank { item.entry.url }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.expiry !is Expiry.None) ExpiryBadge(item.expiry, Modifier.padding(top = 8.dp))
            }
            CopyButton(stringResource(R.string.action_copy_password_of, item.entry.title), onCopy)
        }
    }
}

@Composable
private fun EmptyVault(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SealMark(size = 156.dp)
            Text(
                stringResource(R.string.home_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 12.dp)
            )
            Text(
                text = stringResource(R.string.home_empty_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 24.dp, end = 24.dp)
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton(stringResource(R.string.home_empty_action), onClick = onCreate, icon = Icons.Rounded.Add)
        }
    }
}

/**
 * Chave de um item na lista. O prefixo separa os identificadores dos itens das chaves fixas da
 * própria tela ("vazio", "respiro"...): um item cujo identificador fosse igual a uma delas (o que só
 * um arquivo fabricado traz) derrubava a tela a cada abertura do cofre.
 */
private fun entryKey(id: String) = "item:$id"

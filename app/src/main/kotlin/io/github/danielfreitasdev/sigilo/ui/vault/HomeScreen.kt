package io.github.danielfreitasdev.sigilo.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.EntryAvatar
import io.github.danielfreitasdev.sigilo.ui.components.ExpiryBadge
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.SigiloCard
import io.github.danielfreitasdev.sigilo.ui.components.SigiloMark
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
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

    val state: StateFlow<HomeState> =
        combine(vault.state, snapshotFlow { query.text.toString() }) { vaultState, text ->
            build((vaultState as? VaultState.Unlocked)?.entries.orEmpty(), text.trim())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    private fun build(entries: List<VaultEntry>, text: String): HomeState {
        val now = clock.millis()
        val all = entries.map { HomeItem(it, it.expiry(now)) }
        val needle = text.searchable()
        val visible = if (needle.isEmpty()) {
            all
        } else {
            all.filter { item ->
                listOf(item.entry.title, item.entry.username, item.entry.url).any {
                    needle in
                        it.searchable()
                }
            }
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
        val TITLE_ORDER: Collator = Collator.getInstance(Locale.forLanguageTag("pt-BR")).apply {
            strength =
                Collator.PRIMARY
        }

        fun String.searchable(): String = COMBINING_MARKS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase()
    }
}

@Composable
fun HomeScreen(username: String, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { HomeViewModel(container.vault, container.clock) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val copy = rememberSecretCopier()
    val passwordLabel = stringResource(R.string.label_password)

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (state.total > 0) {
                GradientButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    icon = Icons.Rounded.Add,
                    modifier = Modifier.shadow(
                        14.dp,
                        MaterialTheme.shapes.large,
                        spotColor = LocalSigiloColors.current.action.first()
                    )
                )
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom =
                    padding.calculateBottomPadding() + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "cabecalho") {
                Header(username, state, viewModel.query, onLock = container.autoLocker::lockNow)
            }
            when {
                state.total == 0 -> item(key = "vazio") { EmptyVault(onCreate, Modifier.fillParentMaxHeight(0.7f)) }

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
                        item(key = "titulo-atencao") { SectionTitle(stringResource(R.string.home_section_attention)) }
                        items(state.needAttention, key = { it.entry.id }) { item ->
                            EntryRow(item, Modifier.animateItem(), onOpen) { copy(passwordLabel, item.entry.password) }
                        }
                    }
                    if (state.others.isNotEmpty()) {
                        if (state.needAttention.isNotEmpty()) {
                            item(key = "titulo-outras") { SectionTitle(stringResource(R.string.home_section_others)) }
                        }
                        items(state.others, key = { it.entry.id }) { item ->
                            EntryRow(item, Modifier.animateItem(), onOpen) { copy(passwordLabel, item.entry.password) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(username: String, state: HomeState, query: TextFieldState, onLock: () -> Unit) {
    Column(Modifier.statusBarsPadding().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (username.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.unlock_greeting, username),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineLarge)
            }
            FilledTonalIconButton(onClick = onLock) {
                Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.action_lock))
            }
        }
        if (state.total > 0) {
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val colors = LocalSigiloColors.current
                Stat(
                    state.total,
                    pluralStringResource(R.plurals.home_stat_total, state.total),
                    MaterialTheme.colorScheme.primary,
                    Modifier.weight(1f)
                )
                Stat(state.expiringSoon, stringResource(R.string.home_stat_soon), colors.warning, Modifier.weight(1f))
                Stat(
                    state.expired,
                    pluralStringResource(R.plurals.home_stat_expired, state.expired),
                    colors.danger,
                    Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                state = query,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp),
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
                shape = CircleShape
            )
        }
    }
}

/** Número grande com legenda; fica apagado quando o número é zero, para não gritar à toa. */
@Composable
private fun Stat(value: Int, label: String, accent: Color, modifier: Modifier = Modifier) {
    SigiloCard(modifier) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.headlineSmall,
            color = if (value > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp)
    )
}

@Composable
private fun EntryRow(item: HomeItem, modifier: Modifier, onOpen: (String) -> Unit, onCopy: () -> Unit) {
    SigiloCard(modifier = modifier, onClick = { onOpen(item.entry.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryAvatar(item.entry.title)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    item.entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy_password_of, item.entry.title)
                )
            }
        }
    }
}

@Composable
private fun EmptyVault(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SigiloMark(size = 104.dp)
            Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(R.string.home_empty_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 24.dp, end = 24.dp)
            )
            Spacer(Modifier.height(24.dp))
            GradientButton(stringResource(R.string.home_empty_action), onClick = onCreate, icon = Icons.Rounded.Add)
        }
    }
}

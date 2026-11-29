package io.github.danielfreitasdev.sigilo.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.ui.components.AuroraBackground
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.TintedIcon
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorScreen
import io.github.danielfreitasdev.sigilo.ui.settings.MasterPasswordScreen
import io.github.danielfreitasdev.sigilo.ui.settings.SettingsScreen
import io.github.danielfreitasdev.sigilo.ui.vault.ChangePasswordScreen
import io.github.danielfreitasdev.sigilo.ui.vault.EntryDetailScreen
import io.github.danielfreitasdev.sigilo.ui.vault.EntryEditorScreen
import io.github.danielfreitasdev.sigilo.ui.vault.HomeScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// Destinos de navegação. Só carregam o id do item: nada secreto entra no estado salvo da tela.
@Serializable
data object VaultTab : NavKey

@Serializable
data object GeneratorTab : NavKey

@Serializable
data object SettingsTab : NavKey

@Serializable
data class EntryDetail(val id: String) : NavKey

@Serializable
data class EntryEditor(val id: String? = null) : NavKey

@Serializable
data class ChangePassword(val id: String) : NavKey

@Serializable
data object MasterPassword : NavKey

private data class Tab(val key: NavKey, val icon: ImageVector, val label: Int)

private val TABS = listOf(
    Tab(VaultTab, Icons.Rounded.Shield, R.string.tab_vault),
    Tab(GeneratorTab, Icons.Rounded.AutoAwesome, R.string.tab_generator),
    Tab(SettingsTab, Icons.Rounded.Settings, R.string.tab_settings)
)

/** Tudo o que existe com o cofre aberto: as três abas e as telas de item. */
@Composable
fun MainScreen() {
    val container = LocalAppContainer.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val backStack = rememberNavBackStack(VaultTab)
    val snackbar = remember { SnackbarHostState() }
    val current = backStack.lastOrNull()

    val notice by container.notices.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        val message = when (notice) {
            AppNotice.RECOVERED_FROM_PREVIOUS_VERSION -> R.string.notice_recovered
            AppNotice.BACKUP_SAVED -> R.string.backup_saved
            AppNotice.BACKUP_FAILED -> R.string.backup_failed
            AppNotice.AUTO_BACKUP_ENABLED -> R.string.auto_backup_enabled
            AppNotice.AUTO_BACKUP_SETUP_FAILED -> R.string.auto_backup_setup_failed
            AppNotice.AUTO_BACKUP_FAILED -> R.string.auto_backup_failed
            AppNotice.STORAGE_FAILED -> R.string.error_storage
            null -> return@LaunchedEffect
        }
        container.notices.value = null
        snackbar.showSnackbar(resources.getString(message))
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                AnimatedVisibility(visible = TABS.any { it.key == current }, enter = expandVertically(), exit = shrinkVertically()) {
                    NavigationBar {
                        for (tab in TABS) {
                            NavigationBarItem(
                                selected = current == tab.key,
                                onClick = {
                                    // A aba Cofre é a raiz; as outras ficam por cima dela, então "voltar" leva ao cofre.
                                    backStack.clear()
                                    backStack.add(VaultTab)
                                    if (tab.key != VaultTab) backStack.add(tab.key)
                                },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(stringResource(tab.label)) }
                            )
                        }
                    }
                }
            }
        ) { padding ->
            AuroraBackground(intensity = 0.45f) {
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                    onBack = { backStack.removeLastOrNull() },
                    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
                    entryProvider = entryProvider {
                        entry<VaultTab> {
                            HomeScreen(
                                username = settings.username,
                                onOpen = { id -> backStack.add(EntryDetail(id)) },
                                onCreate = { backStack.add(EntryEditor()) }
                            )
                        }
                        entry<GeneratorTab> { GeneratorScreen() }
                        entry<SettingsTab> { SettingsScreen(onChangeMasterPassword = { backStack.add(MasterPassword) }) }
                        entry<EntryDetail> { key ->
                            EntryDetailScreen(
                                id = key.id,
                                onBack = { backStack.remove(key) },
                                onEdit = { backStack.add(EntryEditor(key.id)) },
                                onChangePassword = { backStack.add(ChangePassword(key.id)) }
                            )
                        }
                        entry<EntryEditor> { key ->
                            EntryEditorScreen(
                                id = key.id,
                                onBack = { backStack.remove(key) },
                                onSaved = { id ->
                                    backStack.remove(key)
                                    // Item novo: depois de salvar, abre o detalhe dele.
                                    if (key.id == null) backStack.add(EntryDetail(id))
                                }
                            )
                        }
                        entry<ChangePassword> { key ->
                            val newPasswordLabel = stringResource(R.string.label_new_password)
                            ChangePasswordScreen(
                                id = key.id,
                                onBack = { backStack.remove(key) },
                                onSaved = { newPassword ->
                                    backStack.remove(key)
                                    // Já está salva; agora sim vai para a área de transferência. Escopo do
                                    // app: o desta tela morre junto com ela, logo acima.
                                    container.scope.launch {
                                        val seconds = container.settings.current().clipboardClearSeconds
                                        container.clipboard.copy(newPasswordLabel, newPassword, seconds)
                                        snackbar.showSnackbar(resources.getString(R.string.change_saved, seconds))
                                    }
                                }
                            )
                        }
                        entry<MasterPassword> { key -> MasterPasswordScreen(onBack = { backStack.remove(key) }) }
                    }
                )
            }
        }

        if (settings.biometricOfferPending) BiometricOffer()
    }
}

/** Logo depois de criar o cofre: convida a ativar a biometria, uma única vez. */
@Composable
private fun BiometricOffer() {
    val container = LocalAppContainer.current
    val activity = LocalActivity.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = { scope.launch { container.settings.setBiometricOfferPending(false) } }

    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TintedIcon(Icons.Rounded.Fingerprint, MaterialTheme.colorScheme.primary, size = 72.dp)
            Text(
                stringResource(R.string.biometric_offer_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = stringResource(R.string.biometric_offer_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 22.dp)
            )
            GradientButton(
                text = stringResource(R.string.biometric_offer_accept),
                icon = Icons.Rounded.Fingerprint,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        val key = container.vault.copyOfVaultKey()
                        if (activity != null && key != null) {
                            val result = try {
                                container.biometrics.enroll(activity, key)
                            } finally {
                                key.fill(0)
                            }
                            if (result is BiometricEnrollResult.Failed) snackbar.showSnackbar(result.message)
                        }
                        container.settings.setBiometricOfferPending(false)
                    }
                }
            )
            Row {
                TextButton(onClick = dismiss, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.biometric_offer_decline))
                }
            }
        }
    }
}

package io.github.danielfreitasdev.sigilo.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.ui.brand.AmbientBackground
import io.github.danielfreitasdev.sigilo.ui.components.FloatingNavBar
import io.github.danielfreitasdev.sigilo.ui.components.FloatingNavBarFootprint
import io.github.danielfreitasdev.sigilo.ui.components.IconBadge
import io.github.danielfreitasdev.sigilo.ui.components.LocalBottomChrome
import io.github.danielfreitasdev.sigilo.ui.components.LocalGlassSource
import io.github.danielfreitasdev.sigilo.ui.components.NavAction
import io.github.danielfreitasdev.sigilo.ui.components.NavTab
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.QuietButton
import io.github.danielfreitasdev.sigilo.ui.components.SigiloBottomSheet
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorScreen
import io.github.danielfreitasdev.sigilo.ui.settings.MasterPasswordScreen
import io.github.danielfreitasdev.sigilo.ui.settings.SettingsScreen
import io.github.danielfreitasdev.sigilo.ui.vault.ChangePasswordScreen
import io.github.danielfreitasdev.sigilo.ui.vault.EntryDetailScreen
import io.github.danielfreitasdev.sigilo.ui.vault.EntryEditorScreen
import io.github.danielfreitasdev.sigilo.ui.vault.HomeScreen
import kotlinx.coroutines.flow.filterNotNull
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

/** Abre um destino, a menos que ele já esteja no topo: dois toques rápidos não empilham duas telas iguais. */
private fun NavBackStack<NavKey>.open(key: NavKey) {
    if (lastOrNull() != key) add(key)
}

// Entrar numa tela: ela vem da direita enquanto a anterior recua. Voltar: o caminho inverso.
private fun forward(): ContentTransform = (slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(220, delayMillis = 50))) togetherWith
    (slideOutHorizontally(tween(320)) { -it / 9 } + fadeOut(tween(140)))

private fun backward(): ContentTransform = (slideInHorizontally(tween(320)) { -it / 9 } + fadeIn(tween(220, delayMillis = 50))) togetherWith
    (slideOutHorizontally(tween(320)) { it / 5 } + fadeOut(tween(140)))

// Trocar de aba não é "ir adiante": uma some e a outra aparece no mesmo lugar.
private fun crossfade(): ContentTransform =
    (fadeIn(tween(240, delayMillis = 70)) + scaleIn(tween(240, delayMillis = 70), initialScale = 0.975f)) togetherWith
        fadeOut(tween(90))

private val TAB_TRANSITIONS = NavDisplay.transitionSpec { crossfade() } +
    NavDisplay.popTransitionSpec { crossfade() } +
    NavDisplay.predictivePopTransitionSpec { crossfade() }

/** Tudo o que existe com o cofre aberto: as três abas e as telas de item. */
@Composable
fun MainScreen() {
    val container = LocalAppContainer.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val backStack = rememberNavBackStack(VaultTab)
    val snackbar = remember { SnackbarHostState() }
    val haze = rememberHazeState()

    val tabIndex = TABS.indexOfFirst { it.key == backStack.lastOrNull() }
    val onTab = tabIndex >= 0
    // Enquanto a barra sai de cena (ao abrir um item), ela continua mostrando a aba de onde se saiu.
    var shownTab by remember { mutableIntStateOf(0) }
    if (onTab) shownTab = tabIndex

    // Os avisos do app (backup salvo, falha de gravação...) viram mensagem no rodapé. O aviso só é
    // dado por visto DEPOIS de exibido: apagá-lo antes cancelava este mesmo efeito, e a mensagem
    // sumia sem aparecer. Só com a tela à vista, para um aviso não passar enquanto o dono está em
    // outro app (no seletor de arquivos, por exemplo).
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            container.notices.filterNotNull().collect { notice ->
                snackbar.showSnackbar(resources.getString(notice.message()), duration = notice.duration())
                container.notices.compareAndSet(notice, null)
            }
        }
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Box(Modifier.fillMaxSize()) {
            AmbientBackground(Modifier.hazeSource(haze), emphasis = 0.8f) {
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize(),
                    onBack = { backStack.removeLastOrNull() },
                    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
                    transitionSpec = { forward() },
                    popTransitionSpec = { backward() },
                    predictivePopTransitionSpec = { backward() },
                    entryProvider = entryProvider {
                        entry<VaultTab>(metadata = TAB_TRANSITIONS) {
                            UnderNavBar {
                                HomeScreen(
                                    username = settings.username,
                                    onOpen = { id -> backStack.open(EntryDetail(id)) },
                                    onCreate = { backStack.open(EntryEditor()) },
                                    onOpenBackup = { backStack.open(SettingsTab) }
                                )
                            }
                        }
                        entry<GeneratorTab>(metadata = TAB_TRANSITIONS) { UnderNavBar { GeneratorScreen() } }
                        entry<SettingsTab>(metadata = TAB_TRANSITIONS) {
                            UnderNavBar { SettingsScreen(onChangeMasterPassword = { backStack.open(MasterPassword) }) }
                        }
                        entry<EntryDetail> { key ->
                            EntryDetailScreen(
                                id = key.id,
                                onBack = { backStack.remove(key) },
                                onEdit = { backStack.open(EntryEditor(key.id)) },
                                onChangePassword = { backStack.open(ChangePassword(key.id)) }
                            )
                        }
                        entry<EntryEditor> { key ->
                            EntryEditorScreen(
                                id = key.id,
                                onBack = { backStack.remove(key) },
                                onSaved = { id ->
                                    backStack.remove(key)
                                    // Item novo: depois de salvar, abre o detalhe dele.
                                    if (key.id == null) backStack.open(EntryDetail(id))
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
                                        val saved = resources.getString(R.string.change_saved, seconds)
                                        snackbar.showCopied(saved, container.clipboard, resources)
                                    }
                                }
                            )
                        }
                        entry<MasterPassword> { key -> MasterPasswordScreen(onBack = { backStack.remove(key) }) }
                    }
                )
            }

            CompositionLocalProvider(LocalGlassSource provides haze) {
                AnimatedVisibility(
                    visible = onTab,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)),
                    exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(160))
                ) {
                    FloatingNavBar(
                        tabs = TABS.map { NavTab(it.icon, stringResource(it.label)) },
                        selected = shownTab,
                        action = if (TABS[shownTab].key == VaultTab) {
                            NavAction(Icons.Rounded.Add, stringResource(R.string.home_new)) { backStack.open(EntryEditor()) }
                        } else {
                            null
                        },
                        onSelect = { index ->
                            val target = TABS[index].key
                            if (backStack.lastOrNull() != target) {
                                // A aba Cofre é a raiz; as outras ficam por cima dela, então "voltar" leva ao cofre.
                                backStack.clear()
                                backStack.add(VaultTab)
                                if (target != VaultTab) backStack.add(target)
                            }
                        }
                    )
                }
            }

            val lift by animateDpAsState(if (onTab) FloatingNavBarFootprint else 0.dp, label = "altura do aviso")
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(bottom = lift)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }

        if (settings.biometricOfferPending) BiometricOffer()
    }
}

private fun AppNotice.message(): Int = when (this) {
    AppNotice.RECOVERED_FROM_PREVIOUS_VERSION -> R.string.notice_recovered
    AppNotice.BACKUP_SAVED -> R.string.backup_saved
    AppNotice.BACKUP_FAILED -> R.string.backup_failed
    AppNotice.STORAGE_FAILED -> R.string.error_storage
    AppNotice.AUTO_BACKUP_ENABLED -> R.string.auto_backup_enabled
    AppNotice.AUTO_BACKUP_SETUP_FAILED -> R.string.auto_backup_setup_failed
    AppNotice.AUTO_BACKUP_FAILED -> R.string.auto_backup_failed
    AppNotice.RESTORE_NEEDS_EMPTY_APP -> R.string.restore_needs_empty_app
}

/** Uma falha fica mais tempo na tela que uma confirmação: ela pede uma atitude. */
private fun AppNotice.duration(): SnackbarDuration = when (this) {
    AppNotice.BACKUP_SAVED, AppNotice.AUTO_BACKUP_ENABLED -> SnackbarDuration.Short
    else -> SnackbarDuration.Long
}

/** Avisa a tela de que a navegação flutuante está por cima dela, para reservar o espaço no pé. */
@Composable
private fun UnderNavBar(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBottomChrome provides FloatingNavBarFootprint, content = content)
}

/** Logo depois de criar o cofre: convida a ativar a biometria, uma única vez. */
@Composable
private fun BiometricOffer() {
    val container = LocalAppContainer.current
    val activity = LocalActivity.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = { scope.launch { container.settings.setBiometricOfferPending(false) } }

    SigiloBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconBadge(Icons.Rounded.Fingerprint, size = 76.dp, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.biometric_offer_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 18.dp)
            )
            Text(
                text = stringResource(R.string.biometric_offer_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
            )
            PrimaryButton(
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
            QuietButton(stringResource(R.string.biometric_offer_decline), onClick = dismiss, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

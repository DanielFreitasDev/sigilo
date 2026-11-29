package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import io.github.danielfreitasdev.sigilo.AppContainer
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.vault.VaultLockedException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Roda uma alteração do cofre pedida por uma tela. Se ela não puder ser gravada (armazenamento
 * cheio, por exemplo), o usuário vê um aviso em vez de o app fechar; como a gravação é atômica, o
 * cofre continua como estava. Se o cofre trancou no meio, não há o que avisar: a tela de
 * desbloqueio já tomou o lugar.
 *
 * @return `true` se a alteração foi gravada.
 */
suspend fun MutableStateFlow<AppNotice?>.guardVaultWrite(write: suspend () -> Unit): Boolean = try {
    write()
    true
} catch (_: IOException) {
    value = AppNotice.STORAGE_FAILED
    false
} catch (_: VaultLockedException) {
    false
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer não fornecido") }

/** Barra de avisos compartilhada pelas telas internas. */
val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("SnackbarHostState não fornecido") }

/**
 * Abre o seletor de arquivos do Android para escolher onde salvar o backup, sugerindo o nome dado.
 * Quem fornece é a Activity, porque o resultado precisa chegar mesmo se as telas forem desmontadas.
 */
val LocalBackupPicker = staticCompositionLocalOf<(suggestedName: String) -> Unit> { {} }

/**
 * Devolve a ação "copiar segredo": copia marcando como sensível, agenda a limpeza da área de
 * transferência e avisa o usuário em quanto tempo ela acontece.
 */
@Composable
fun rememberSecretCopier(): (label: String, secret: String) -> Unit {
    val container = LocalAppContainer.current
    val snackbar = LocalSnackbar.current
    val haptics = LocalHapticFeedback.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    return remember(container, snackbar, resources) {
        { label, secret ->
            scope.launch {
                val seconds = container.settings.current().clipboardClearSeconds
                container.clipboard.copy(label, secret, seconds)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(resources.getString(R.string.copied_message, label, seconds))
            }
        }
    }
}

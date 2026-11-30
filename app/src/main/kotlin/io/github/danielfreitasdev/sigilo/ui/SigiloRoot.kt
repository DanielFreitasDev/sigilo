package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.AppContainer
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.ui.components.LocalConcealed
import io.github.danielfreitasdev.sigilo.ui.components.PrivateKeyboard
import io.github.danielfreitasdev.sigilo.ui.onboarding.OnboardingScreen
import io.github.danielfreitasdev.sigilo.ui.unlock.UnlockScreen

private enum class Stage { LOADING, ONBOARDING, LOCKED, OPEN }

/**
 * Dono dos ViewModels de todas as telas do cofre aberto. Eles guardam senhas em memória (a que
 * está sendo digitada, o item em edição), então não podem sobreviver a um bloqueio: ao trancar,
 * [discard] destrói todos de uma vez. Girar a tela não os afeta.
 */
class OpenVaultViewModels :
    ViewModel(),
    ViewModelStoreOwner {
    override var viewModelStore = ViewModelStore()
        private set

    fun discard() {
        viewModelStore.clear()
        viewModelStore = ViewModelStore()
    }

    override fun onCleared() = viewModelStore.clear()
}

/**
 * Raiz da interface: decide entre primeiro acesso, tela de desbloqueio e cofre aberto olhando só
 * o estado do cofre. Como trancar tira a árvore inteira do cofre aberto de cena, nenhuma tela com
 * dados continua montada por baixo da tela de desbloqueio.
 */
@Composable
fun SigiloRoot(container: AppContainer) {
    val vaultState by container.vault.state.collectAsStateWithLifecycle()
    val stage = when (vaultState) {
        VaultState.Loading -> Stage.LOADING
        VaultState.Missing -> Stage.ONBOARDING
        VaultState.Locked -> Stage.LOCKED
        is VaultState.Unlocked -> Stage.OPEN
    }
    val openVault: OpenVaultViewModels = viewModel()
    LaunchedEffect(stage) {
        if (stage != Stage.OPEN) openVault.discard()
    }
    // Um backup aberto com o Sigilo só é restaurado onde ainda não há cofre. Havendo um, o arquivo
    // é ignorado e o dono fica sabendo por quê, em vez de nada acontecer.
    val incomingBackup by container.incomingBackup.collectAsStateWithLifecycle()
    LaunchedEffect(incomingBackup, stage) {
        if (incomingBackup != null && (stage == Stage.LOCKED || stage == Stage.OPEN)) {
            container.incomingBackup.value = null
            container.notices.value = AppNotice.RESTORE_NEEDS_EMPTY_APP
        }
    }
    // Sem esperar o ciclo de vida da tela: precisa valer já no primeiro quadro da volta ao app.
    val concealed by container.autoLocker.concealed.collectAsState()
    CompositionLocalProvider(LocalAppContainer provides container) {
        PrivateKeyboard {
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    // O cofre aberto some no primeiro quadro ao trancar. Um esmaecer, por curto que
                    // fosse, ainda desenharia as senhas depois de o cofre já estar trancado.
                    val leaving = if (initialState == Stage.OPEN) fadeOut(snap()) else fadeOut(tween(180))
                    (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.97f)) togetherWith leaving
                },
                label = "etapa do app"
            ) { current ->
                when (current) {
                    Stage.LOADING -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))

                    Stage.ONBOARDING -> OnboardingScreen()

                    Stage.LOCKED -> UnlockScreen()

                    // A tela do cofre continua montada por um quadro depois de trancar, enquanto sai
                    // de cena. Nesse quadro ela também conta como coberta: senão um diálogo ou uma
                    // folha aberta voltaria a existir, já com o cofre trancado.
                    Stage.OPEN -> CompositionLocalProvider(LocalViewModelStoreOwner provides openVault) {
                        OpenVault(concealed || stage != Stage.OPEN)
                    }
                }
            }
        }
    }
}

/**
 * O cofre aberto. Com [concealed], as telas continuam montadas (quem volta dentro do prazo retoma de
 * onde parou), mas ficam cobertas, fora do alcance do toque e fora da árvore dos leitores de tela.
 * Diálogos e folhas, que são janelas à parte, somem até a cobertura sair.
 */
@Composable
private fun OpenVault(concealed: Boolean) {
    Box {
        Box(if (concealed) Modifier.clearAndSetSemantics { } else Modifier) {
            // Diálogos e folhas são janelas à parte, que a cobertura abaixo não alcança: eles leem este
            // valor e deixam de existir enquanto o cofre está coberto.
            CompositionLocalProvider(LocalConcealed provides concealed) { MainScreen() }
        }
        if (concealed) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
            )
        }
    }
}

package io.github.danielfreitasdev.sigilo.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.vault.VaultLockedException
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.security.AutoLocker
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SigiloAlertDialog
import io.github.danielfreitasdev.sigilo.ui.components.secretChars
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Ajustes que só mudam depois de a senha mestra ser digitada de novo. São os que deixariam uma
 * porta aberta para depois: quem pega o celular com o cofre aberto já vê o que está na tela, mas não
 * pode sair dali com um jeito próprio de voltar.
 */
enum class ProtectedAction {
    /** Qualquer digital cadastrada no aparelho passa a abrir o cofre. */
    ENABLE_BIOMETRICS,

    /** Outros apps passam a poder fotografar e gravar as telas do cofre. */
    ALLOW_SCREENSHOTS,

    /** Toda versão futura do cofre (cifrada) passa a ser enviada ao arquivo escolhido. */
    SET_AUTO_BACKUP,

    /** Uma cópia do cofre (cifrada) é gravada num arquivo fora do app. */
    SAVE_COPY,

    /** Uma cópia do cofre (cifrada) é entregue a outro app, pelo compartilhamento do Android. */
    SEND_COPY
}

class ConfirmMasterPasswordViewModel(
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val clock: MonotonicClock,
    private val autoLocker: AutoLocker,
    private val notices: MutableStateFlow<AppNotice?>
) : ViewModel() {
    val password = TextFieldState()

    /** A ação à espera da senha mestra; `null` com o diálogo fechado. */
    var pending by mutableStateOf<ProtectedAction?>(null)
        private set
    var wrong by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set

    /** Ao trancar o cofre (ou sair dos Ajustes), a senha digitada não fica no campo nem no "desfazer" dele. */
    override fun onCleared() = password.wipe()

    fun ask(action: ProtectedAction) {
        password.wipe()
        wrong = false
        pending = action
    }

    fun dismiss() {
        password.wipe()
        wrong = false
        pending = null
    }

    /**
     * Confere a senha digitada e, se for a senha mestra, executa [onConfirmed] aqui mesmo: a ação
     * confirmada (pedir a digital, gravar o ajuste) termina antes de o diálogo aceitar outro toque.
     */
    fun confirm(onConfirmed: suspend (ProtectedAction) -> Unit) {
        val action = pending ?: return
        if (checking || password.text.isEmpty()) return
        checking = true
        viewModelScope.launch {
            val secret = password.secretChars()
            var counted = false
            var refuted = false
            try {
                // O mesmo freio da tela de desbloqueio: com o cofre aberto na mão, ninguém fica
                // testando senhas mestras à vontade por aqui. Com espera a cumprir, o cofre tranca.
                if (!settings.recordUnlockAttempt(clock.elapsedMillis(), clock.bootCount())) {
                    autoLocker.lockNow()
                    return@launch
                }
                counted = true
                if (vault.verifyMasterPassword(secret)) {
                    settings.resetFailedUnlocks()
                    pending = null
                    onConfirmed(action)
                } else {
                    refuted = true
                    wrong = true
                    if (settings.current().blockRemainingMillis(clock.elapsedMillis(), clock.bootCount()) > 0) autoLocker.lockNow()
                }
            } catch (_: IOException) {
                // As preferências não gravaram (ao contar a tentativa ou ao aplicar o ajuste). Sem
                // este tratamento a exceção derrubava o app. O diálogo fecha e o app avisa.
                settings.forgiveAttemptAfterStorageFailure(counted, refuted)
                pending = null
                notices.value = AppNotice.STORAGE_FAILED
            } catch (_: VaultLockedException) {
                // O cofre trancou no meio; a tela de desbloqueio já tomou o lugar desta.
            } finally {
                secret.fill('\u0000')
                password.wipe()
                checking = false
            }
        }
    }
}

@Composable
fun ConfirmMasterPasswordDialog(viewModel: ConfirmMasterPasswordViewModel, onConfirmed: suspend (ProtectedAction) -> Unit) {
    val action = viewModel.pending ?: return
    SigiloAlertDialog(
        onDismissRequest = viewModel::dismiss,
        // Por padrão, a janela de um diálogo não muda de tamanho quando o teclado sobe: com a fonte
        // do sistema ampliada, os botões ficavam atrás dele. Aqui a janela ocupa a tela inteira e o
        // diálogo desconta por conta própria as barras do sistema e o teclado; o que não couber no
        // espaço que sobra rola (o texto e o campo), e os botões ficam sempre à vista.
        modifier = Modifier.safeDrawingPadding().padding(vertical = 16.dp),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(R.string.confirm_master_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(
                        when (action) {
                            ProtectedAction.ENABLE_BIOMETRICS -> R.string.confirm_master_biometrics
                            ProtectedAction.ALLOW_SCREENSHOTS -> R.string.confirm_master_screenshots
                            ProtectedAction.SET_AUTO_BACKUP -> R.string.confirm_master_auto_backup
                            ProtectedAction.SAVE_COPY -> R.string.confirm_master_save_copy
                            ProtectedAction.SEND_COPY -> R.string.confirm_master_send_copy
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                SecretField(
                    state = viewModel.password,
                    label = stringResource(R.string.field_master_password),
                    enabled = !viewModel.checking,
                    isError = viewModel.wrong,
                    supportingText = if (viewModel.wrong) stringResource(R.string.confirm_master_wrong) else null,
                    imeAction = ImeAction.Done,
                    onImeAction = { viewModel.confirm(onConfirmed) }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = viewModel.password.text.isNotEmpty() && !viewModel.checking,
                onClick = { viewModel.confirm(onConfirmed) }
            ) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = { TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

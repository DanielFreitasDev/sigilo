package io.github.danielfreitasdev.sigilo.ui.settings

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.vault.VaultLockedException
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.security.AutoLocker
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.LocalSnackbar
import io.github.danielfreitasdev.sigilo.ui.components.FloatingScaffold
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenPadding
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.secretChars
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import io.github.danielfreitasdev.sigilo.ui.onboarding.OnboardingViewModel
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

enum class MasterPasswordOutcome { CHANGED, CHANGED_BIOMETRICS_OFF }

class MasterPasswordViewModel(
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val biometrics: BiometricUnlock,
    private val strengthService: StrengthService,
    private val clock: MonotonicClock,
    private val autoLocker: AutoLocker,
    private val notices: MutableStateFlow<AppNotice?>
) : ViewModel() {
    val current = TextFieldState()
    val new = TextFieldState()
    val confirmation = TextFieldState()
    var strength by mutableStateOf<PasswordStrength?>(null)
        private set
    private var measuredPassword by mutableStateOf<String?>(null)
    var wrongCurrent by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            snapshotFlow { new.text.toString() }.collectLatest { secret ->
                strength = if (secret.isEmpty()) null else strengthService.estimate(secret, listOf(settings.current().username, "sigilo"))
                measuredPassword = secret
            }
        }
        viewModelScope.launch {
            // O aviso de "senha atual incorreta" vale para o que foi enviado; ao corrigir, ele some.
            snapshotFlow { current.text.toString() }.drop(1).collect { wrongCurrent = false }
        }
    }

    val mismatch: Boolean get() = confirmation.text.isNotEmpty() && new.text.toString() != confirmation.text.toString()

    /** Trocar a senha mestra por ela mesma gastaria uma derivação de chave para não mudar nada. */
    val sameAsCurrent: Boolean get() = new.text.isNotEmpty() && new.text.toString() == current.text.toString()

    val canSave: Boolean
        get() = current.text.isNotEmpty() &&
            new.text.length >= OnboardingViewModel.MIN_MASTER_PASSWORD_LENGTH &&
            measuredPassword == new.text.toString() &&
            with(OnboardingViewModel) { strength.isEnoughForMasterPassword() } &&
            new.text.toString() == confirmation.text.toString() &&
            !sameAsCurrent &&
            !saving

    fun save(activity: Activity?, onDone: (MasterPasswordOutcome) -> Unit) {
        if (!canSave) return
        saving = true
        viewModelScope.launch {
            val old = current.secretChars()
            val next = new.secretChars()
            var counted = false
            var refuted = false
            try {
                // A senha atual passa pelo mesmo freio da tela de desbloqueio: com o cofre aberto na
                // mão, ninguém fica testando senhas mestras à vontade por aqui.
                if (!settings.recordUnlockAttempt(clock.elapsedMillis(), clock.bootCount())) {
                    // Ainda há espera a cumprir: a senha não é testada, e o cofre tranca.
                    autoLocker.lockNow()
                    return@launch
                }
                counted = true
                if (!vault.changeMasterPassword(old, next)) {
                    refuted = true
                    wrongCurrent = true
                    if (settings.current().blockRemainingMillis(clock.elapsedMillis(), clock.bootCount()) > 0) autoLocker.lockNow()
                    return@launch
                }
                settings.resetFailedUnlocks()
                current.wipe()
                new.wipe()
                confirmation.wipe()
                onDone(renewBiometrics(activity))
            } catch (_: IOException) {
                // O armazenamento falhou. Se a senha atual não chegou a ser recusada, esta tentativa
                // sai da contagem; as anteriores ficam. Zerar tudo aqui, como antes, apagava erros
                // verdadeiros sempre que a falha vinha da própria contagem.
                settings.forgiveAttemptAfterStorageFailure(counted, refuted)
                notices.value = AppNotice.STORAGE_FAILED
            } catch (_: VaultLockedException) {
                // O cofre trancou no meio; a tela de desbloqueio já tomou o lugar desta.
            } finally {
                old.fill('\u0000')
                next.fill('\u0000')
                saving = false
            }
        }
    }

    /**
     * Trocar a senha mestra troca também a chave do cofre, então o que a biometria guardava não
     * abre mais nada. Se ela estava ativa, pede a digital de novo para guardar a chave nova.
     */
    private suspend fun renewBiometrics(activity: Activity?): MasterPasswordOutcome {
        if (!settings.current().biometricEnabled) return MasterPasswordOutcome.CHANGED
        biometrics.disable()
        val key = vault.copyOfVaultKey()
        if (activity == null || key == null) return MasterPasswordOutcome.CHANGED_BIOMETRICS_OFF
        return try {
            if (biometrics.enroll(activity, key) is BiometricEnrollResult.Enrolled) {
                MasterPasswordOutcome.CHANGED
            } else {
                MasterPasswordOutcome.CHANGED_BIOMETRICS_OFF
            }
        } finally {
            key.fill(0)
        }
    }
}

@Composable
fun MasterPasswordScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val viewModel = viewModel {
        MasterPasswordViewModel(
            container.vault,
            container.settings,
            container.biometrics,
            container.strength,
            container.monotonicClock,
            container.autoLocker,
            container.notices
        )
    }
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val snackbar = LocalSnackbar.current

    FloatingScaffold(
        onBack = onBack,
        dock = {
            PrimaryButton(
                text = stringResource(R.string.master_save),
                onClick = {
                    viewModel.save(activity) { outcome ->
                        val message = when (outcome) {
                            MasterPasswordOutcome.CHANGED -> R.string.master_changed
                            MasterPasswordOutcome.CHANGED_BIOMETRICS_OFF -> R.string.master_changed_biometrics_off
                        }
                        onBack()
                        container.scope.launch { snackbar.showSnackbar(resources.getString(message)) }
                    }
                },
                enabled = viewModel.canSave || viewModel.saving,
                loading = viewModel.saving,
                icon = Icons.Rounded.Check,
                modifier = Modifier.fillMaxWidth()
            )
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
            ScreenTitle(
                title = stringResource(R.string.settings_master_password),
                subtitle = stringResource(R.string.master_change_intro),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            SecretField(
                state = viewModel.current,
                label = stringResource(R.string.master_current),
                enabled = !viewModel.saving,
                isError = viewModel.wrongCurrent,
                supportingText = if (viewModel.wrongCurrent) stringResource(R.string.master_wrong_current) else null,
                imeAction = ImeAction.Next
            )
            SecretField(
                state = viewModel.new,
                label = stringResource(R.string.master_new),
                enabled = !viewModel.saving,
                isError = viewModel.sameAsCurrent,
                supportingText = if (viewModel.sameAsCurrent) {
                    stringResource(R.string.master_same_as_current)
                } else {
                    stringResource(R.string.master_password_rule, OnboardingViewModel.MIN_MASTER_PASSWORD_LENGTH)
                },
                imeAction = ImeAction.Next
            )
            StrengthMeter(viewModel.strength)
            SecretField(
                state = viewModel.confirmation,
                label = stringResource(R.string.field_confirm_password),
                enabled = !viewModel.saving,
                isError = viewModel.mismatch,
                supportingText = if (viewModel.mismatch) stringResource(R.string.error_password_mismatch) else null
            )
        }
    }
}

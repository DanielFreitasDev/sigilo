package io.github.danielfreitasdev.sigilo.ui.unlock

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.brand.AmbientBackground
import io.github.danielfreitasdev.sigilo.ui.brand.SealMark
import io.github.danielfreitasdev.sigilo.ui.components.IconBadge
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun UnlockScreen() {
    val container = LocalAppContainer.current
    val viewModel = viewModel {
        UnlockViewModel(container.vault, container.settings, container.biometrics, container.notices, container.monotonicClock)
    }
    val activity = LocalActivity.current
    val haptics = LocalHapticFeedback.current
    val settings = viewModel.settingsState
    val passwordFocus = remember { FocusRequester() }

    // Ao abrir a tela com biometria ativa, o leitor já é chamado, sem toque extra. Sem biometria, o
    // campo de senha já recebe o foco: o caminho mais curto até o cofre, nos dois casos.
    var greeted by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel.settingsLoaded, settings.biometricEnabled) {
        if (!viewModel.settingsLoaded || greeted) return@LaunchedEffect
        greeted = true
        if (settings.biometricEnabled && activity != null) {
            viewModel.unlockWithBiometrics(activity)
        } else {
            runCatching { passwordFocus.requestFocus() }
        }
    }

    // Senha errada: o campo balança de um lado para o outro, como quem diz "não". Só reage a uma
    // recusa nova; voltar a esta tela depois de um erro antigo não repete o gesto.
    val shake = remember { Animatable(0f) }
    var seenRejections by remember { mutableIntStateOf(viewModel.rejections) }
    LaunchedEffect(viewModel.rejections) {
        if (viewModel.rejections != seenRejections) {
            seenRejections = viewModel.rejections
            haptics.performHapticFeedback(HapticFeedbackType.Reject)
            for (target in listOf(-18f, 16f, -12f, 8f, -4f, 0f)) shake.animateTo(target, tween(45))
        }
    }

    // Contagem regressiva do bloqueio por tentativas.
    var blockedSeconds by remember { mutableLongStateOf(0) }
    LaunchedEffect(settings.blockWaitMillis, settings.blockStartedElapsed, settings.blockBootCount) {
        while (true) {
            blockedSeconds = (viewModel.blockedFor() + 999) / 1000
            if (blockedSeconds <= 0) break
            delay(1000)
        }
    }

    AmbientBackground {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    // Altura mínima igual à da tela: sobra espaço, o conteúdo fica no centro; falta
                    // espaço (teclado aberto), ele rola.
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Column(Modifier.widthIn(max = 440.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SealMark(size = 176.dp, active = viewModel.busy)
                    Text(
                        text = if (settings.username.isBlank()) {
                            stringResource(
                                R.string.app_name
                            )
                        } else {
                            stringResource(R.string.unlock_greeting, settings.username)
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() }
                    )
                    Text(
                        text = stringResource(R.string.unlock_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp, bottom = 28.dp)
                    )
                    SecretField(
                        state = viewModel.password,
                        label = stringResource(R.string.field_master_password),
                        modifier = Modifier.focusRequester(passwordFocus).offset { IntOffset(shake.value.dp.toPx().roundToInt(), 0) },
                        enabled = !viewModel.busy && blockedSeconds == 0L,
                        isError = viewModel.error is UnlockError.WrongPassword,
                        onImeAction = viewModel::unlockWithPassword
                    )
                    val message = when {
                        // Enquanto a senha é conferida não se mostra aviso: a tentativa já foi
                        // contada, mas ela ainda pode estar certa.
                        viewModel.busy -> null

                        blockedSeconds > 0 -> stringResource(R.string.unlock_blocked, formatCountdown(blockedSeconds))

                        else -> when (val error = viewModel.error) {
                            is UnlockError.WrongPassword -> if (error.attemptsLeft > 0) {
                                pluralStringResource(R.plurals.unlock_wrong_password, error.attemptsLeft, error.attemptsLeft)
                            } else {
                                stringResource(R.string.unlock_wrong_password_last)
                            }

                            UnlockError.Damaged -> stringResource(R.string.unlock_damaged)

                            UnlockError.NewerVersion -> stringResource(R.string.unlock_newer_version)

                            UnlockError.Storage -> stringResource(R.string.error_storage)

                            UnlockError.BiometricInvalidated -> stringResource(R.string.unlock_biometric_invalidated)

                            is UnlockError.BiometricFailed -> error.message

                            null -> null
                        }
                    }
                    if (message != null) {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp).semantics {
                                liveRegion =
                                    LiveRegionMode.Polite
                            }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = stringResource(R.string.unlock_action),
                        onClick = viewModel::unlockWithPassword,
                        enabled = (viewModel.password.text.isNotEmpty() && blockedSeconds == 0L) || viewModel.busy,
                        loading = viewModel.busy,
                        icon = Icons.Rounded.LockOpen,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (settings.biometricEnabled && activity != null) {
                        Spacer(Modifier.height(24.dp))
                        // Ícone e legenda formam um botão só: um leitor de tela anuncia "Usar
                        // biometria, botão" uma vez, em vez de um botão e depois um texto solto.
                        Column(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.large)
                                .clickable(enabled = !viewModel.busy, role = Role.Button) { viewModel.unlockWithBiometrics(activity) }
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBadge(Icons.Rounded.Fingerprint, size = 64.dp, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = stringResource(R.string.unlock_with_biometrics),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCountdown(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

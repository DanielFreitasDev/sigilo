package io.github.danielfreitasdev.sigilo.ui.unlock

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.AuroraBackground
import io.github.danielfreitasdev.sigilo.ui.components.GlassCard
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SigiloMark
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

    // Ao abrir a tela com biometria ativa, o leitor já é chamado, sem toque extra.
    var prompted by remember { mutableStateOf(false) }
    LaunchedEffect(settings.biometricEnabled) {
        if (settings.biometricEnabled && !prompted && activity != null) {
            prompted = true
            viewModel.unlockWithBiometrics(activity)
        }
    }

    // Senha errada: o cartão balança de um lado para o outro, como quem diz "não".
    val shake = remember { Animatable(0f) }
    LaunchedEffect(viewModel.rejections) {
        if (viewModel.rejections > 0) {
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

    AuroraBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(Modifier.widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SigiloMark(size = 116.dp)
                Text(
                    text = if (settings.username.isBlank()) {
                        stringResource(
                            R.string.app_name
                        )
                    } else {
                        stringResource(R.string.unlock_greeting, settings.username)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.unlock_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 26.dp)
                )
                GlassCard(Modifier.offset { IntOffset(shake.value.dp.toPx().roundToInt(), 0) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        SecretField(
                            state = viewModel.password,
                            label = stringResource(R.string.field_master_password),
                            enabled = !viewModel.busy && blockedSeconds == 0L,
                            isError = viewModel.error is UnlockError.WrongPassword,
                            onImeAction = viewModel::unlockWithPassword
                        )
                        val message = when {
                            // Enquanto a senha é conferida não se mostra aviso: a tentativa já foi
                            // contada, mas ela ainda pode estar certa.
                            viewModel.busy -> null

                            blockedSeconds > 0 -> stringResource(
                                R.string.unlock_blocked,
                                formatCountdown(blockedSeconds)
                            )

                            else -> when (val error = viewModel.error) {
                                is UnlockError.WrongPassword -> if (error.attemptsLeft > 0) {
                                    pluralStringResource(
                                        R.plurals.unlock_wrong_password,
                                        error.attemptsLeft,
                                        error.attemptsLeft
                                    )
                                } else {
                                    stringResource(R.string.unlock_wrong_password_last)
                                }

                                UnlockError.Damaged -> stringResource(R.string.unlock_damaged)

                                UnlockError.Storage -> stringResource(R.string.error_storage)

                                UnlockError.BiometricInvalidated -> stringResource(
                                    R.string.unlock_biometric_invalidated
                                )

                                is UnlockError.BiometricFailed -> error.message

                                null -> null
                            }
                        }
                        if (message != null) {
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                        GradientButton(
                            text = stringResource(R.string.unlock_action),
                            onClick = viewModel::unlockWithPassword,
                            enabled = (viewModel.password.text.isNotEmpty() && blockedSeconds == 0L) || viewModel.busy,
                            loading = viewModel.busy,
                            icon = Icons.Rounded.LockOpen,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (settings.biometricEnabled && activity != null) {
                    Spacer(Modifier.height(22.dp))
                    FilledTonalIconButton(
                        onClick = { viewModel.unlockWithBiometrics(activity) },
                        enabled = !viewModel.busy,
                        modifier = Modifier.size(68.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = stringResource(R.string.unlock_with_biometrics),
                            modifier = Modifier.size(36.dp)
                        )
                    }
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

private fun formatCountdown(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

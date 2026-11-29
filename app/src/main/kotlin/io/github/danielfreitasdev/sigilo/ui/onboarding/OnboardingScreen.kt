package io.github.danielfreitasdev.sigilo.ui.onboarding

import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.components.AuroraBackground
import io.github.danielfreitasdev.sigilo.ui.components.GlassCard
import io.github.danielfreitasdev.sigilo.ui.components.GradientButton
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.SigiloMark
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter
import io.github.danielfreitasdev.sigilo.ui.components.TintedIcon
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors

@Composable
fun OnboardingScreen() {
    val container = LocalAppContainer.current
    val viewModel =
        viewModel { OnboardingViewModel(container.vault, container.settings, container.biometrics, container.strength) }
    val context = LocalContext.current
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            viewModel.loadBackup(context.contentResolver, uri, name ?: uri.lastPathSegment.orEmpty())
        }
    }
    BackHandler(enabled = viewModel.step != OnboardingStep.WELCOME && !viewModel.busy) {
        viewModel.goTo(OnboardingStep.WELCOME)
    }

    AuroraBackground {
        AnimatedContent(
            targetState = viewModel.step,
            transitionSpec = {
                val direction = if (targetState == OnboardingStep.WELCOME) -1 else 1
                (slideInHorizontally { it / 4 * direction } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 * direction } + fadeOut())
            },
            label = "passo do primeiro acesso"
        ) { step ->
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        // Altura mínima igual à da tela: sobra espaço, o conteúdo fica no centro;
                        // falta espaço (teclado aberto), ele rola.
                        .heightIn(min = maxHeight)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Column(Modifier.widthIn(max = 520.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        when (step) {
                            OnboardingStep.WELCOME -> Welcome(
                                error = viewModel.error,
                                onCreate = { viewModel.goTo(OnboardingStep.CREATE) },
                                // "*/*": o arquivo de backup não tem um tipo que o Android reconheça.
                                onRestore = { pickBackup.launch(arrayOf("*/*")) }
                            )

                            OnboardingStep.CREATE -> CreateVault(viewModel)

                            OnboardingStep.RESTORE -> RestoreVault(viewModel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Welcome(error: OnboardingError?, onCreate: () -> Unit, onRestore: () -> Unit) {
    val colors = LocalSigiloColors.current
    SigiloMark(size = 132.dp)
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
    Text(
        text = stringResource(R.string.onboarding_tagline),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 6.dp, bottom = 28.dp)
    )
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Feature(
                Icons.Rounded.Lock,
                MaterialTheme.colorScheme.primary,
                R.string.feature_crypto_title,
                R.string.feature_crypto_text
            )
            Feature(
                Icons.Rounded.WifiOff,
                MaterialTheme.colorScheme.secondary,
                R.string.feature_offline_title,
                R.string.feature_offline_text
            )
            Feature(
                Icons.Rounded.Fingerprint,
                colors.success,
                R.string.feature_biometric_title,
                R.string.feature_biometric_text
            )
        }
    }
    Spacer(Modifier.height(28.dp))
    GradientButton(stringResource(R.string.onboarding_create), onClick = onCreate, modifier = Modifier.fillMaxWidth())
    TextButton(onClick = onRestore, modifier = Modifier.padding(top = 4.dp)) {
        Text(stringResource(R.string.onboarding_restore))
    }
    if (error == OnboardingError.UNREADABLE_FILE) ErrorText(R.string.error_unreadable_file)
}

@Composable
private fun Feature(icon: ImageVector, tint: Color, title: Int, text: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        TintedIcon(icon, tint)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StepHeader(title: Int, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
        }
    }
    Text(
        stringResource(title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 20.dp)
    )
}

@Composable
private fun UsernameField(viewModel: OnboardingViewModel) {
    OutlinedTextField(
        state = viewModel.username,
        modifier = Modifier.fillMaxWidth(),
        enabled = !viewModel.busy,
        label = { Text(stringResource(R.string.field_username)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        shape = MaterialTheme.shapes.medium
    )
}

@Composable
private fun CreateVault(viewModel: OnboardingViewModel) {
    StepHeader(R.string.create_title, stringResource(R.string.create_subtitle), onBack = {
        viewModel.goTo(OnboardingStep.WELCOME)
    })
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            UsernameField(viewModel)
            SecretField(
                state = viewModel.password,
                label = stringResource(R.string.field_master_password),
                enabled = !viewModel.busy,
                imeAction = ImeAction.Next,
                supportingText = stringResource(
                    R.string.master_password_rule,
                    OnboardingViewModel.MIN_MASTER_PASSWORD_LENGTH
                )
            )
            StrengthMeter(viewModel.strength)
            val mismatch = viewModel.confirmation.text.isNotEmpty() && !viewModel.passwordsMatch
            SecretField(
                state = viewModel.confirmation,
                label = stringResource(R.string.field_confirm_password),
                enabled = !viewModel.busy,
                isError = mismatch,
                supportingText = if (mismatch) stringResource(R.string.error_password_mismatch) else null
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    GlassCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = LocalSigiloColors.current.warning)
            Text(stringResource(R.string.no_recovery_warning), style = MaterialTheme.typography.bodySmall)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .toggleable(viewModel.acknowledged, enabled = !viewModel.busy, role = Role.Checkbox) {
                    viewModel.acknowledged =
                        it
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = viewModel.acknowledged, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            Text(stringResource(R.string.no_recovery_ack), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Spacer(Modifier.height(24.dp))
    if (viewModel.error == OnboardingError.STORAGE) ErrorText(R.string.error_storage)
    GradientButton(
        text = stringResource(R.string.create_action),
        onClick = viewModel::create,
        enabled = viewModel.canCreate || viewModel.busy,
        loading = viewModel.busy,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun RestoreVault(viewModel: OnboardingViewModel) {
    StepHeader(
        title = R.string.restore_title,
        subtitle = stringResource(R.string.restore_subtitle, viewModel.backupName.orEmpty()),
        onBack = { viewModel.goTo(OnboardingStep.WELCOME) }
    )
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            UsernameField(viewModel)
            SecretField(
                state = viewModel.password,
                label = stringResource(R.string.field_backup_password),
                enabled = !viewModel.busy,
                isError = viewModel.error == OnboardingError.WRONG_BACKUP_PASSWORD,
                onImeAction = viewModel::restore
            )
            when (viewModel.error) {
                OnboardingError.WRONG_BACKUP_PASSWORD -> ErrorText(R.string.error_wrong_backup_password)
                OnboardingError.INVALID_BACKUP -> ErrorText(R.string.error_invalid_backup)
                OnboardingError.STORAGE -> ErrorText(R.string.error_storage)
                else -> Unit
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    GradientButton(
        text = stringResource(R.string.restore_action),
        onClick = viewModel::restore,
        enabled = viewModel.canRestore || viewModel.busy,
        loading = viewModel.busy,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ErrorText(message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

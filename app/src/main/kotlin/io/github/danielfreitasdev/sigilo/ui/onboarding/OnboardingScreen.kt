package io.github.danielfreitasdev.sigilo.ui.onboarding

import android.content.ContentResolver
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.brand.AmbientBackground
import io.github.danielfreitasdev.sigilo.ui.brand.SealMark
import io.github.danielfreitasdev.sigilo.ui.components.Callout
import io.github.danielfreitasdev.sigilo.ui.components.CalloutTone
import io.github.danielfreitasdev.sigilo.ui.components.GlassIconButton
import io.github.danielfreitasdev.sigilo.ui.components.IconBadge
import io.github.danielfreitasdev.sigilo.ui.components.PrimaryButton
import io.github.danielfreitasdev.sigilo.ui.components.QuietButton
import io.github.danielfreitasdev.sigilo.ui.components.ScreenTitle
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.Segment
import io.github.danielfreitasdev.sigilo.ui.components.SegmentGroup
import io.github.danielfreitasdev.sigilo.ui.components.SegmentPosition
import io.github.danielfreitasdev.sigilo.ui.components.SigiloField
import io.github.danielfreitasdev.sigilo.ui.components.StrengthMeter

@Composable
fun OnboardingScreen() {
    val container = LocalAppContainer.current
    val viewModel =
        viewModel { OnboardingViewModel(container.vault, container.settings, container.biometrics, container.strength) }
    val context = LocalContext.current
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.loadBackup(context.contentResolver, uri, displayName(context.contentResolver, uri))
    }
    // Arquivo que chegou por "abrir com o Sigilo": vai direto para o passo de restauração.
    val incoming by container.incomingBackup.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        val uri = incoming ?: return@LaunchedEffect
        container.incomingBackup.value = null
        viewModel.loadBackup(context.contentResolver, uri, displayName(context.contentResolver, uri))
    }
    BackHandler(enabled = viewModel.step != OnboardingStep.WELCOME && !viewModel.busy) {
        viewModel.goTo(OnboardingStep.WELCOME)
    }

    AmbientBackground {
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
                    verticalArrangement = if (step == OnboardingStep.WELCOME) Arrangement.Center else Arrangement.Top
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

/** Nome do arquivo como o provedor o mostra; se ele não informar, o fim do endereço. */
private fun displayName(resolver: ContentResolver, uri: Uri): String {
    val name = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return name ?: uri.lastPathSegment.orEmpty()
}

@Composable
private fun Welcome(error: OnboardingError?, onCreate: () -> Unit, onRestore: () -> Unit) {
    SealMark(size = 208.dp)
    Text(
        stringResource(R.string.app_name),
        style = MaterialTheme.typography.displayMedium,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() }
    )
    Text(
        text = stringResource(R.string.onboarding_tagline),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 6.dp, bottom = 32.dp)
    )
    SegmentGroup(
        Modifier,
        { position -> Feature(position, Icons.Rounded.Lock, R.string.feature_crypto_title, R.string.feature_crypto_text) },
        { position -> Feature(position, Icons.Rounded.WifiOff, R.string.feature_offline_title, R.string.feature_offline_text) },
        { position -> Feature(position, Icons.Rounded.Fingerprint, R.string.feature_biometric_title, R.string.feature_biometric_text) }
    )
    Spacer(Modifier.height(28.dp))
    PrimaryButton(stringResource(R.string.onboarding_create), onClick = onCreate, modifier = Modifier.fillMaxWidth())
    QuietButton(stringResource(R.string.onboarding_restore), onClick = onRestore, modifier = Modifier.padding(top = 6.dp))
    if (error == OnboardingError.UNREADABLE_FILE) ErrorText(R.string.error_unreadable_file)
}

@Composable
private fun Feature(position: SegmentPosition, icon: ImageVector, title: Int, text: Int) {
    Segment(position) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StepHeader(title: Int, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), onBack)
    }
    ScreenTitle(title = stringResource(title), subtitle = subtitle, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp))
}

@Composable
private fun UsernameField(viewModel: OnboardingViewModel) {
    SigiloField(
        state = viewModel.username,
        label = stringResource(R.string.field_username),
        enabled = !viewModel.busy,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
    )
}

@Composable
private fun CreateVault(viewModel: OnboardingViewModel) {
    StepHeader(R.string.create_title, stringResource(R.string.create_subtitle), onBack = { viewModel.goTo(OnboardingStep.WELCOME) })
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        UsernameField(viewModel)
        SecretField(
            state = viewModel.password,
            label = stringResource(R.string.field_master_password),
            enabled = !viewModel.busy,
            imeAction = ImeAction.Next,
            supportingText = stringResource(R.string.master_password_rule, OnboardingViewModel.MIN_MASTER_PASSWORD_LENGTH)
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
        Callout(Icons.Rounded.Warning, stringResource(R.string.no_recovery_warning), CalloutTone.WARNING)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .toggleable(viewModel.acknowledged, enabled = !viewModel.busy, role = Role.Checkbox) { viewModel.acknowledged = it }
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = viewModel.acknowledged, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            Text(stringResource(R.string.no_recovery_ack), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (viewModel.error == OnboardingError.STORAGE) ErrorText(R.string.error_storage)
    PrimaryButton(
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            OnboardingError.NEWER_BACKUP -> ErrorText(R.string.error_newer_backup)
            OnboardingError.STORAGE -> ErrorText(R.string.error_storage)
            else -> Unit
        }
    }
    Spacer(Modifier.height(24.dp))
    PrimaryButton(
        text = stringResource(R.string.restore_action),
        onClick = viewModel::restore,
        enabled = viewModel.canRestore || viewModel.busy,
        loading = viewModel.busy,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ErrorText(message: Int) {
    Text(
        stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    )
}

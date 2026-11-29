package io.github.danielfreitasdev.sigilo

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.data.BackupManager
import io.github.danielfreitasdev.sigilo.ui.BackupPickers
import io.github.danielfreitasdev.sigilo.ui.LocalBackupPickers
import io.github.danielfreitasdev.sigilo.ui.SigiloRoot
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import io.github.danielfreitasdev.sigilo.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val container get() = (application as SigiloApp).container

    // Os seletores de arquivo são registrados na Activity (e não numa tela) para o resultado chegar
    // mesmo se o cofre trancar enquanto o usuário escolhe onde salvar.
    private val saveCopyPicker = registerForActivityResult(CreateBackupDocument()) { destination ->
        container.backup.exportTo(destination)
    }
    private val autoDestinationPicker = registerForActivityResult(CreateBackupDocument()) { destination ->
        container.backup.enableAutoBackup(destination)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val container = container

        // Cofre de senhas não participa do preenchimento automático nem da captura de conteúdo do
        // sistema: sem isto, o serviço de autopreenchimento (ex.: o do Google) poderia oferecer
        // "salvar" a senha mestra ou as senhas do cofre na nuvem dele.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        window.decorView.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS

        // Nenhum outro app desenha por cima do cofre. Uma janela sobreposta quase transparente
        // poderia induzir o dono a tocar no que não vê (desligar uma proteção, por exemplo).
        window.setHideOverlayWindows(true)

        // Até as preferências carregarem, vale o padrão seguro: sem captura de tela e sem prévia do
        // app na lista de recentes.
        if (AppSettings.DEFAULT_BLOCK_SCREENSHOTS) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        // A prévia na lista de recentes fica sempre escondida, mesmo com as capturas liberadas nos
        // Ajustes: o Android a fotografa quando o app sai da frente, antes de o cofre trancar, e ela
        // continuaria mostrando o cofre aberto. No Android 12 só o bloqueio de capturas a esconde.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)

        // Só na primeira criação: ao girar a tela, o mesmo intent voltaria a ser entregue.
        if (savedInstanceState == null) receiveBackupFile(intent)

        // A tela de abertura fica até se saber o tema escolhido e se há cofre; evita um piscar de
        // tema claro para quem usa o escuro (e vice-versa).
        var ready = false
        splash.setKeepOnScreenCondition { !ready }

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val vaultState by container.vault.state.collectAsStateWithLifecycle()
            val loaded = settings
            ready = loaded != null && vaultState != VaultState.Loading
            val current = loaded ?: AppSettings()
            val dark = current.themeMode.isDark()

            // Ícones da barra de status claros ou escuros conforme o tema do app, que pode ser
            // diferente do tema do sistema.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            LaunchedEffect(loaded?.blockScreenshots) {
                if (current.blockScreenshots) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            val pickers =
                remember { BackupPickers(saveCopy = saveCopyPicker::launch, chooseAutoDestination = autoDestinationPicker::launch) }
            SigiloTheme(current.themeMode) {
                CompositionLocalProvider(LocalBackupPickers provides pickers) {
                    if (loaded != null) SigiloRoot(container)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveBackupFile(intent)
    }

    /**
     * "Abrir com o Sigilo" num arquivo de backup. Só o endereço é guardado; quem lê e decide o que
     * fazer é a tela de primeiro acesso. O conteúdo é tratado como não confiável, igual a qualquer
     * backup: nada é restaurado sem a senha mestra dele.
     */
    private fun receiveBackupFile(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) container.incomingBackup.value = uri
    }
}

/**
 * Seletor "criar documento" para o backup. Pede também a permissão persistente, que o backup
 * automático precisa para continuar gravando no mesmo arquivo depois que o app for fechado.
 */
private class CreateBackupDocument : ActivityResultContracts.CreateDocument(BackupManager.BACKUP_MIME_TYPE) {
    override fun createIntent(context: Context, input: String): Intent = super.createIntent(context, input).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    )
}

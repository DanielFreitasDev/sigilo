package io.github.danielfreitasdev.sigilo

import android.graphics.Color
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
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.data.AppSettings
import io.github.danielfreitasdev.sigilo.ui.LocalBackupPicker
import io.github.danielfreitasdev.sigilo.ui.SigiloRoot
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import io.github.danielfreitasdev.sigilo.ui.theme.isDark

class MainActivity : ComponentActivity() {
    // Registrado na Activity (e não numa tela) para o resultado chegar mesmo se o cofre trancar
    // enquanto o usuário escolhe onde salvar.
    private val backupDestinationPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { destination ->
            (application as SigiloApp).container.backupExport.onDestinationChosen(destination)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val container = (application as SigiloApp).container

        // Cofre de senhas não participa do preenchimento automático nem da captura de conteúdo do
        // sistema: sem isto, o serviço de autopreenchimento (ex.: o do Google) poderia oferecer
        // "salvar" a senha mestra ou as senhas do cofre na nuvem dele.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        window.decorView.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS

        // Até as preferências carregarem, vale o padrão seguro: sem captura de tela e sem prévia do
        // app na lista de recentes.
        if (AppSettings.DEFAULT_BLOCK_SCREENSHOTS) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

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
                val style = if (dark) {
                    SystemBarStyle.dark(
                        Color.TRANSPARENT
                    )
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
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

            SigiloTheme(current.themeMode) {
                CompositionLocalProvider(LocalBackupPicker provides backupDestinationPicker::launch) {
                    if (loaded != null) SigiloRoot(container)
                }
            }
        }
    }
}

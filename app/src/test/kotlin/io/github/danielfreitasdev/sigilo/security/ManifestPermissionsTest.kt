package io.github.danielfreitasdev.sigilo.security

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.MainActivity
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pedido do dono: cofre local, sem nuvem. A garantia mais forte disso é o Android impedir o app de
 * abrir qualquer conexão, o que só vale enquanto o manifesto mesclado (o do app mais o de cada
 * biblioteca) não pedir a permissão de rede. Este teste lê o manifesto mesclado, não só o do app:
 * uma dependência nova que injetasse `INTERNET` na mesclagem seria pega aqui.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ManifestPermissionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val info: PackageInfo = context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or
            PackageManager.GET_SERVICES
    )

    private val requested: Set<String> = info.requestedPermissions.orEmpty().toSet()

    @Test
    fun `o manifesto mesclado pede so a biometria e a protecao contra sobreposicao`() {
        // A terceira é a permissão interna que o AndroidX cria para receivers de runtime não exportados.
        val internal = requested.filter { it.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }

        assertEquals(1, internal.size, "permissão interna do AndroidX: $internal")
        assertEquals(
            setOf("android.permission.USE_BIOMETRIC", "android.permission.HIDE_OVERLAY_WINDOWS") + internal,
            requested,
            "o app declara EXATAMENTE estas permissões; outra exige uma razão em docs/SEGURANCA.md"
        )
    }

    @Test
    fun `nenhuma permissao de rede nem de armazenamento esta no manifesto mesclado`() {
        val forbidden = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_WIFI_STATE",
            "android.permission.CHANGE_NETWORK_STATE",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )

        assertEquals(emptyList(), forbidden.filter { it in requested })
    }

    @Test
    fun `a unica activity exportada e a principal`() {
        // Só existem no manifesto de debug: a Activity vazia da regra de teste do Compose e a de prévia do ui-tooling.
        val debugOnly = setOf("androidx.activity.ComponentActivity", "androidx.compose.ui.tooling.PreviewActivity")

        val exported = info.activities.orEmpty().filter { it.exported && it.name !in debugOnly }.map { it.name }

        assertEquals(listOf(MainActivity::class.java.name), exported)
    }

    @Test
    fun `o unico receiver exportado e o do profileinstaller e so o shell consegue aciona-lo`() {
        // O androidx.profileinstaller (dependência do Compose) declara este receiver exportado de propósito,
        // protegido pela permissão DUMP, que só o shell (adb) e o sistema têm. Um app comum não o aciona.
        val exported = info.receivers.orEmpty().filter { it.exported }

        assertEquals(listOf("androidx.profileinstaller.ProfileInstallReceiver"), exported.map { it.name })
        assertEquals("android.permission.DUMP", exported.single().permission)
        assertTrue(info.receivers.orEmpty().any { it.name.endsWith("ClipboardClearReceiver") && !it.exported })
    }

    @Test
    fun `nenhum provedor nem servico e exportado`() {
        val providers = info.providers.orEmpty()

        assertTrue(providers.any { it.authority.endsWith(".backup") }, "o FileProvider do backup deve estar declarado")
        assertEquals(emptyList(), providers.filter { it.exported }.map { it.name })
        assertEquals(emptyList(), info.services.orEmpty().filter { it.exported }.map { it.name })
    }

    @Test
    fun `o provedor de arquivos do backup so concede acesso por permissao de uri`() {
        val provider = info.providers.orEmpty().single { it.authority.endsWith(".backup") }

        assertEquals("androidx.core.content.FileProvider", provider.name)
        assertTrue(provider.grantUriPermissions)
        assertFalse(provider.exported)
    }

    @Test
    fun `o backup automatico do Android esta desligado`() {
        val flags = info.applicationInfo!!.flags

        assertEquals(0, flags and ApplicationInfo.FLAG_ALLOW_BACKUP, "allowBackup deve ser falso: o cofre não vai para o backup do Google")
    }
}

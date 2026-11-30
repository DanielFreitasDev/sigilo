package io.github.danielfreitasdev.sigilo

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Pedido do dono: um jeito fácil de levar o cofre para outro telefone (P35). O arquivo de backup
 * recebido por "Abrir com" (Quick Share, e-mail, gerenciador de arquivos) chega à `MainActivity` num
 * intent `VIEW`; ela guarda só o endereço, e só se for `content://`. Aqui a Activity de verdade, com a
 * `SigiloApp` de verdade por baixo (e o manifesto de verdade para saber quem o Android entrega o arquivo).
 *
 * A Activity só é criada, não retomada: depois de retomada, a tela de primeiro acesso consome o endereço.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
class MainActivityIntentTest {
    private val container get() = ApplicationProvider.getApplicationContext<SigiloApp>().container
    private val backupUri = Uri.parse("content://com.exemplo.mensagens.arquivos/backup/sigilo-backup.sgl")

    @Before
    fun grantTheManifestPermission() {
        // O Robolectric não concede sozinho as permissões do manifesto, e a Activity pede ao sistema
        // (setHideOverlayWindows) que nenhum app desenhe por cima dela.
        shadowOf(ApplicationProvider.getApplicationContext<SigiloApp>()).grantPermissions("android.permission.HIDE_OVERLAY_WINDOWS")
    }

    private fun view(uri: Uri?, type: String? = "application/octet-stream"): Intent = Intent(Intent.ACTION_VIEW).apply {
        if (uri != null && type != null) {
            setDataAndType(uri, type)
        } else if (uri != null) {
            data = uri
        }
    }

    private fun createWith(intent: Intent, savedState: Bundle? = null) =
        Robolectric.buildActivity(MainActivity::class.java, intent).create(savedState)

    @Test
    fun `abrir um arquivo content pelo Android entrega o endereco ao app`() {
        createWith(view(backupUri))

        assertEquals(backupUri, container.incomingBackup.value)
    }

    @Test
    fun `um arquivo content sem tipo tambem e entregue`() {
        createWith(view(backupUri, type = null))

        assertEquals(backupUri, container.incomingBackup.value)
    }

    @Test
    fun `arquivo com esquema file e ignorado`() {
        createWith(view(Uri.parse("file:///sdcard/Download/sigilo-backup.sgl")))

        assertNull(container.incomingBackup.value)
    }

    @Test
    fun `outros esquemas sao ignorados`() {
        for (scheme in listOf(
            "http://exemplo.com/backup.sgl",
            "https://exemplo.com/backup.sgl",
            "ftp://exemplo.com/backup.sgl",
            "android.resource://x/1"
        )) {
            createWith(view(Uri.parse(scheme)))

            assertNull(container.incomingBackup.value, "esquema aceito sem querer: $scheme")
        }
    }

    @Test
    fun `intent sem dados nao quebra e nao entrega nada`() {
        createWith(view(null))
        createWith(Intent(Intent.ACTION_MAIN))

        assertNull(container.incomingBackup.value)
    }

    @Test
    fun `endereco content com outra acao que nao seja abrir e ignorado`() {
        createWith(Intent(Intent.ACTION_SEND).setData(backupUri))
        createWith(Intent(Intent.ACTION_EDIT).setData(backupUri))

        assertNull(container.incomingBackup.value)
    }

    @Test
    fun `ao girar a tela o mesmo intent nao e entregue de novo`() {
        createWith(view(backupUri), savedState = Bundle())

        assertNull(container.incomingBackup.value)
    }

    @Test
    fun `com o app ja aberto um novo arquivo chega por onNewIntent`() {
        val controller = createWith(Intent(Intent.ACTION_MAIN))
        assertNull(container.incomingBackup.value)

        controller.newIntent(view(backupUri))

        assertEquals(backupUri, container.incomingBackup.value)
    }

    @Test
    fun `um arquivo file que chega por onNewIntent tambem e ignorado`() {
        val controller = createWith(Intent(Intent.ACTION_MAIN))

        controller.newIntent(view(Uri.parse("file:///sdcard/Download/sigilo-backup.sgl")))

        assertNull(container.incomingBackup.value)
    }

    // --- o manifesto: quem o Android oferece "Abrir com" ---

    @Test
    fun `o Android oferece o Sigilo para abrir um arquivo content generico e nao um file`() {
        val packageManager = ApplicationProvider.getApplicationContext<SigiloApp>().packageManager

        val forContent = packageManager.queryIntentActivities(view(backupUri), 0).map { it.activityInfo.name }
        val forFile = packageManager.queryIntentActivities(view(Uri.parse("file:///sdcard/sigilo-backup.sgl")), 0).map {
            it.activityInfo.name
        }

        assertTrue(MainActivity::class.java.name in forContent, "o filtro do manifesto não casa com um arquivo content: $forContent")
        assertTrue(MainActivity::class.java.name !in forFile, "o filtro do manifesto aceitou file://: $forFile")
    }

    @Test
    fun `o Android oferece o Sigilo com o tipo que o gerenciador de arquivos da a extensao sgl`() {
        // O gerenciador de arquivos não manda "dados binários": ele olha a extensão, e ".sgl" está na
        // tabela do Android como o tipo de um formato antigo de editor de texto. Sem esse tipo no
        // filtro, tocar no backup recebido não oferecia o Sigilo (visto no emulador, na 1.1.0).
        val packageManager = ApplicationProvider.getApplicationContext<SigiloApp>().packageManager
        val asFileManagerSends = view(backupUri, type = "application/vnd.stardivision.writer-global")

        val offered = packageManager.queryIntentActivities(asFileManagerSends, 0).map { it.activityInfo.name }

        assertTrue(MainActivity::class.java.name in offered, "o filtro do manifesto não casa com o tipo da extensão .sgl: $offered")
    }

    @Test
    fun `o Android nao oferece o Sigilo para tipos que nao sao de backup`() {
        val packageManager = ApplicationProvider.getApplicationContext<SigiloApp>().packageManager

        for (type in listOf("image/png", "text/plain", "application/pdf", "application/zip")) {
            val offered = packageManager.queryIntentActivities(view(backupUri, type = type), 0).map { it.activityInfo.name }
            assertTrue(MainActivity::class.java.name !in offered, "o filtro do manifesto aceitou $type")
        }
    }
}

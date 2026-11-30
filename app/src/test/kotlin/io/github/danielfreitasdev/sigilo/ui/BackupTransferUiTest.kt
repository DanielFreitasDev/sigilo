package io.github.danielfreitasdev.sigilo.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import java.io.ByteArrayInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Pedidos do dono: trocar de celular sem perder nada (P34) e um jeito fácil de levar o cofre para
 * outro telefone (P35). Aqui os botões de verdade: "Restaurar um backup" do primeiro acesso e "Enviar
 * para outro aparelho" dos Ajustes, e a oferta de biometria depois de restaurar. O Android (seletor
 * de arquivos e compartilhamento) é o do Robolectric; o cofre e a criptografia são os de verdade.
 */
class BackupTransferUiTest : ScreenTestBase() {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val chosen = Uri.parse("content://provedor.teste/document/escolhido.sgl")

    @Before
    fun forgetFileProviderFolders() {
        // O FileProvider guarda a pasta entre os testes, e o Robolectric dá uma nova a cada um
        // (docs/learning/gotcha-fileprovider-robolectric.md).
        FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() }
    }

    private fun activity(): Activity = (rule as AndroidComposeTestRule<*, *>).activity

    private fun registerChosenFile(bytes: ByteArray) {
        shadowOf(context.contentResolver).registerInputStream(chosen, ByteArrayInputStream(bytes))
    }

    /** Toca em "Restaurar um backup" e devolve o pedido que o app mandou ao seletor de arquivos do Android. */
    private fun tapRestoreAndGetPickerRequest(): Intent {
        launch()
        waitFor("Restaurar um backup")
        rule.onNodeWithText("Restaurar um backup").performScrollTo().performClick()
        val request = assertNotNull(shadowOf(activity()).nextStartedActivityForResult, "o botão não abriu o seletor de arquivos")
        return request.intent
    }

    private fun fillRestoreStepAndRestore(password: String) {
        waitFor("Restaurar backup")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")
        rule.onNodeWithText("Senha mestra do backup").performTextInput(password)
        rule.onNodeWithText("Restaurar").performClick()
    }

    // --- "Restaurar um backup" no primeiro acesso ---

    @Test
    fun `o botao Restaurar um backup abre o seletor de documentos e o arquivo escolhido leva ao cofre restaurado`() {
        registerChosenFile(otherDeviceBackup())
        val request = tapRestoreAndGetPickerRequest()

        // O seletor é o do sistema, para abrir (nunca criar) um documento qualquer: o backup não tem tipo conhecido.
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.action)
        assertEquals("*/*", request.type)
        assertEquals(listOf("*/*"), request.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList())
        shadowOf(activity()).receiveResult(request, Activity.RESULT_OK, Intent().setData(chosen))

        waitFor("Arquivo: escolhido.sgl", substring = true)
        fillRestoreStepAndRestore(master)
        waitFor("Banco")
        val entry = entries().single()
        assertEquals("Banco", entry.title)
        assertEquals("Senha-do-banco#1", entry.password)
        assertEquals("Daniel", runOnMainLooper { container.settings.current().username })
    }

    @Test
    fun `fechar o seletor sem escolher nada deixa o primeiro acesso como estava`() {
        val request = tapRestoreAndGetPickerRequest()

        shadowOf(activity()).receiveResult(request, Activity.RESULT_CANCELED, null)

        rule.waitForIdle()
        waitFor("Criar meu cofre")
        assertTrue(!isShown("Restaurar backup"))
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `escolher um arquivo que nao e backup mostra o erro e nao cria o cofre`() {
        registerChosenFile(ByteArray(200) { (it * 7).toByte() })
        val request = tapRestoreAndGetPickerRequest()
        shadowOf(activity()).receiveResult(request, Activity.RESULT_OK, Intent().setData(chosen))

        fillRestoreStepAndRestore(master)

        waitFor("O arquivo não é um backup do Sigilo ou está corrompido.")
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    // --- depois de restaurar: a oferta de biometria ---

    private fun restoreThroughIncomingFile(password: String = master) {
        launch()
        waitFor("Criar meu cofre")
        registerChosenFile(otherDeviceBackup())
        container.incomingBackup.value = chosen
        fillRestoreStepAndRestore(password)
        waitFor("Banco")
    }

    @Test
    fun `depois de restaurar com biometria disponivel o app oferece ativar a digital e ela abre o cofre restaurado`() {
        biometrics.availability = BiometricAvailability.AVAILABLE

        restoreThroughIncomingFile()

        waitFor("Abrir com a digital?")
        rule.onNodeWithText("Ativar biometria").performClick()
        rule.waitUntil(15_000) { runOnMainLooper { container.settings.current().biometricEnabled } }
        assertNotNull(biometrics.storedKey)
        // A digital guarda a chave do cofre RESTAURADO: trancar e abrir com ela mostra o item do backup.
        runOnMainLooper { container.vault.lock() }
        waitFor("Banco")
        assertIs<VaultState.Unlocked>(container.vault.state.value)
    }

    @Test
    fun `depois de restaurar sem biometria disponivel nenhuma oferta aparece`() {
        biometrics.availability = BiometricAvailability.UNSUPPORTED

        restoreThroughIncomingFile()

        rule.waitForIdle()
        assertTrue(!isShown("Abrir com a digital?"))
        assertEquals(null, biometrics.storedKey)
    }

    // --- "Enviar para outro aparelho" nos Ajustes ---

    private fun openSettings() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch()
        waitFor("GLPI")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Backup e troca de aparelho")
        awaitUntil(what = "o cofre ser lido") { container.backup.status.value.hasVault }
    }

    /** Toca em "Enviar para outro aparelho" e confirma com a senha mestra, que o envio passou a pedir. */
    private fun sendToAnotherDevice() {
        // A linha fica no fim da tela, por baixo da navegação flutuante: aciona o clique pela semântica.
        rule.onNodeWithText("Enviar para outro aparelho").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor("Confirme a senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Confirmar").performClick()
    }

    @Test
    fun `Enviar para outro aparelho sem a senha mestra certa nao abre o compartilhamento`() {
        openSettings()
        rule.onNodeWithText("Enviar para outro aparelho").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor("Confirme a senha mestra")
        assertNull(shadowOf(activity()).peekNextStartedActivity(), "o compartilhamento abriu antes da senha mestra")

        rule.onNodeWithText("Senha mestra").performTextInput("um-palpite-errado-000")
        rule.onNodeWithText("Confirmar").performClick()
        waitFor("Senha mestra incorreta.")
        rule.onNodeWithText("Cancelar").performClick()
        waitUntilGone("Confirme a senha mestra")

        assertNull(shadowOf(activity()).peekNextStartedActivity())
    }

    @Test
    fun `Enviar para outro aparelho abre o compartilhamento do Android com o cofre cifrado so para leitura`() {
        openSettings()

        sendToAnotherDevice()

        awaitUntil(what = "o seletor de compartilhamento abrir") { shadowOf(activity()).peekNextStartedActivity() != null }
        val chooser = shadowOf(activity()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("Enviar backup cifrado", chooser.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString())
        // Em tarefa própria, para a tela do app de destino não ser destruída ao reabrir o Sigilo.
        assertTrue(chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        val send = assertNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/octet-stream", send.type)
        // Quem recebe só LÊ, e só este arquivo: nada de escrita nem de permissão que dure.
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertEquals(0, send.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        val uri = assertNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.backup", uri.authority)
        // O que vai embora é o arquivo cifrado do cofre, byte a byte; a senha mestra não viaja.
        val shared = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        assertContentEquals(runOnMainLooper { container.vault.storedFile() }, shared)
    }

    @Test
    fun `o arquivo enviado para outro aparelho restaura la com a senha mestra`() {
        openSettings()
        sendToAnotherDevice()
        awaitUntil(what = "o seletor de compartilhamento abrir") { shadowOf(activity()).peekNextStartedActivity() != null }
        val chooser = shadowOf(activity()).nextStartedActivity
        val send = assertNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        val uri = assertNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        val bytes = assertNotNull(context.contentResolver.openInputStream(uri)?.use { it.readBytes() })

        // "Outro aparelho": um cofre novo e vazio recebe o arquivo e a senha mestra.
        val other = VaultRepository(
            storage = VaultStorage(folder.newFolder().toPath()),
            dispatcher = Dispatchers.IO,
            kdfParams = fastKdf
        )
        runOnMainLooper { other.initialize() }
        val result = runOnMainLooper { other.restore(bytes, master.toCharArray()) }

        assertIs<RestoreResult.Success>(result)
        assertEquals(listOf("GLPI"), assertIs<VaultState.Unlocked>(other.state.value).entries.map { it.title })
    }
}

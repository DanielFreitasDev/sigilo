package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import java.io.ByteArrayInputStream
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Backup pela interface: o lembrete da tela inicial, a seção dos Ajustes e o "abrir com o Sigilo".
 * Só o provedor de documentos é um dublê; o cofre, a criptografia e o BackupManager são os de verdade.
 */
class BackupUiTest : ScreenTestBase() {
    private val destination = Uri.parse("content://provedor.teste/document/backup-automatico.sgl")
    private val copyDestination = Uri.parse("content://provedor.teste/document/minha-copia.sgl")

    private val never = "Você ainda não tem backup"
    private val stale = "Há alterações que ainda não estão no backup"
    private val failing = "O backup automático não está conseguindo gravar"

    private fun status() = container.backup.status.value

    private fun awaitStatus(what: String, predicate: (io.github.danielfreitasdev.sigilo.data.BackupStatus) -> Boolean) =
        awaitUntil(what = what) { predicate(status()) }

    private fun awaitReminderGone() = awaitUntil(what = "o lembrete sumir") {
        !isShown(never, true) && !isShown(stale, true) && !isShown(failing, true)
    }

    private fun today(): String =
        DateTimeFormatter.ofPattern("dd/MM/yyyy").format(Instant.ofEpochMilli(clock.millis()).atZone(ZoneId.systemDefault()))

    private fun openHomeWithItems() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1", EntryDetails("Banco") to "Senha#2")
        launch()
        waitFor("GLPI")
    }

    // --- lembrete na tela inicial ---

    @Test
    fun `cofre com itens e sem backup mostra o aviso de que ainda nao tem backup`() {
        openHomeWithItems()

        waitFor(never, substring = true)
    }

    @Test
    fun `cofre vazio nao mostra lembrete de backup`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")

        assertTrue(!isShown(never, true) && !isShown(stale, true) && !isShown(failing, true))
    }

    @Test
    fun `depois de um backup conferido o lembrete some`() {
        openHomeWithItems()
        waitFor(never, substring = true)

        container.backup.exportTo(copyDestination)
        awaitStatus("o backup ser conferido") { it.lastBackupAt != null && !it.pendingChanges }

        awaitReminderGone()
        assertNotNull(documents.contents[copyDestination])
    }

    @Test
    fun `depois de uma alteracao o lembrete volta com a data do ultimo backup`() {
        openHomeWithItems()
        container.backup.exportTo(copyDestination)
        awaitStatus("o backup ser conferido") { it.lastBackupAt != null && !it.pendingChanges }
        awaitReminderGone()

        runOnMainLooper { container.vault.addEntry(EntryDetails("Novo"), "Outra#Senha-3") }

        waitFor(stale, substring = true)
        waitFor("O último é de ${today()}.", substring = true)
        assertTrue(!isShown(never, true))
    }

    @Test
    fun `com o automatico ligado e em dia nenhum lembrete aparece`() {
        openHomeWithItems()
        container.backup.enableAutoBackup(destination)
        awaitStatus("o automático ligar") { it.autoDestination != null && !it.pendingChanges }

        awaitReminderGone()
        assertEquals(false, status().autoFailed)
    }

    @Test
    fun `com o automatico ligado uma alteracao nao gera lembrete e a copia acompanha`() {
        openHomeWithItems()
        container.backup.enableAutoBackup(destination)
        awaitStatus("o automático ligar") { it.autoDestination != null && !it.pendingChanges }

        runOnMainLooper { container.vault.addEntry(EntryDetails("Novo"), "Outra#Senha-3") }
        awaitUntil(what = "o destino receber o cofre novo") {
            documents.contents[destination].contentEquals(runOnMainLooper { container.vault.storedFile() })
        }

        awaitStatus("o backup ficar em dia") { !it.pendingChanges }
        assertTrue(!isShown(never, true) && !isShown(stale, true) && !isShown(failing, true))
    }

    @Test
    fun `com o automatico falhando aparece o aviso de falha`() {
        openHomeWithItems()
        container.backup.enableAutoBackup(destination)
        awaitStatus("o automático ligar") { it.autoDestination != null && !it.pendingChanges }
        awaitReminderGone()

        documents.failsWrites = true
        runOnMainLooper { container.vault.addEntry(EntryDetails("Novo"), "Outra#Senha-3") }

        waitFor(failing, substring = true)
        assertTrue(status().autoFailed)
    }

    @Test
    fun `quando o destino volta a funcionar o aviso de falha some`() {
        openHomeWithItems()
        container.backup.enableAutoBackup(destination)
        awaitStatus("o automático ligar") { it.autoDestination != null && !it.pendingChanges }
        documents.failsWrites = true
        runOnMainLooper { container.vault.addEntry(EntryDetails("Novo"), "Outra#Senha-3") }
        waitFor(failing, substring = true)

        documents.failsWrites = false
        container.backup.retryAutoBackup()

        awaitUntil(what = "o aviso de falha sumir") { !isShown(failing, true) }
        assertEquals(false, status().autoFailed)
    }

    // --- seção de backup nos Ajustes ---

    private class Recorder {
        val saveCopyNames = mutableListOf<String>()
        val autoNames = mutableListOf<String>()
        val pickers = BackupPickers(saveCopy = { saveCopyNames += it }, chooseAutoDestination = { autoNames += it })
    }

    private fun openBackupSettings(recorder: Recorder) {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch(recorder.pickers)
        waitFor("GLPI")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Backup e troca de aparelho")
        awaitStatus("o cofre ser lido") { it.hasVault }
    }

    @Test
    fun `a secao de backup mostra as tres linhas e o texto inicial do automatico`() {
        openBackupSettings(Recorder())

        rule.onNodeWithText("Backup automático").performScrollTo().assertExists()
        waitFor("Escolha um arquivo uma vez e o Sigilo o mantém em dia a cada mudança.")
        rule.onNodeWithText("Salvar uma cópia agora").performScrollTo().assertExists()
        rule.onNodeWithText("Enviar para outro aparelho").performScrollTo().assertExists()
        waitFor("Nenhum backup ainda.", substring = true)
    }

    /** Ligar o backup automático pede a senha mestra antes de abrir o seletor de arquivos. */
    private fun turnOnAutoBackupWith(password: String) {
        rule.onNodeWithText("Backup automático").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput(password)
        rule.onNodeWithText("Confirmar").performClick()
    }

    @Test
    fun `ligar o automatico pede a senha mestra e so entao chama o seletor com o nome sugerido`() {
        val recorder = Recorder()
        openBackupSettings(recorder)

        rule.onNodeWithText("Backup automático").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        assertEquals(emptyList(), recorder.autoNames)

        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Confirmar").performClick()

        awaitUntil(what = "o seletor ser chamado") { recorder.autoNames.isNotEmpty() }
        assertEquals(listOf("sigilo-backup.sgl"), recorder.autoNames)
        assertEquals(emptyList(), recorder.saveCopyNames)
    }

    @Test
    fun `com a senha mestra errada o seletor do automatico nao abre`() {
        val recorder = Recorder()
        openBackupSettings(recorder)

        turnOnAutoBackupWith("nao-e-a-senha-mestra-00")

        waitFor("Senha mestra incorreta.")
        assertEquals(emptyList(), recorder.autoNames)
        assertNull(status().autoDestination)
    }

    @Test
    fun `entregue o destino a linha do automatico mostra o arquivo e em dia`() {
        val recorder = Recorder()
        openBackupSettings(recorder)
        turnOnAutoBackupWith(master)
        awaitUntil(what = "o seletor ser chamado") { recorder.autoNames.isNotEmpty() }

        container.backup.enableAutoBackup(destination)

        waitFor("Em dia · backup-automatico.sgl")
        assertEquals(setOf(destination), documents.persisted)
        assertEquals(documents.contents[destination]?.toList(), runOnMainLooper { container.vault.storedFile() }?.toList())
    }

    @Test
    fun `desligar o automatico volta ao texto inicial e devolve a permissao`() {
        val recorder = Recorder()
        openBackupSettings(recorder)
        container.backup.enableAutoBackup(destination)
        waitFor("Em dia · backup-automatico.sgl")

        rule.onNodeWithText("Backup automático").performScrollTo().performClick()

        waitFor("Escolha um arquivo uma vez e o Sigilo o mantém em dia a cada mudança.")
        awaitUntil(what = "a permissão ser devolvida") { documents.persisted.isEmpty() }
        assertNull(status().autoDestination)
        // O arquivo do usuário fica onde está.
        assertNotNull(documents.contents[destination])
    }

    @Test
    fun `quando a gravacao do automatico falha ele nao liga`() {
        val recorder = Recorder()
        openBackupSettings(recorder)
        documents.failsWrites = true

        container.backup.enableAutoBackup(destination)

        // Não depende do aviso (a tela o consome na hora): espera a tentativa de gravação e a devolução da permissão.
        awaitUntil(what = "a tentativa de gravação") { documents.modes.isNotEmpty() }
        awaitUntil(what = "a permissão ser devolvida") { documents.persisted.isEmpty() }
        assertTrue(!isShown("Em dia", true))
        assertNull(status().autoDestination)
    }

    @Test
    fun `salvar uma copia com a senha mestra errada ou sem confirmar nao chama o seletor`() {
        val recorder = Recorder()
        openBackupSettings(recorder)
        rule.onNodeWithText("Salvar uma cópia agora").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")

        rule.onNodeWithText("Senha mestra").performTextInput("um-palpite-errado-000")
        rule.onNodeWithText("Confirmar").performClick()
        waitFor("Senha mestra incorreta.")
        rule.onNodeWithText("Cancelar").performClick()
        waitUntilGone("Confirme a senha mestra")

        assertEquals(0, recorder.saveCopyNames.size)
        assertNull(status().lastBackupAt)
    }

    @Test
    fun `salvar uma copia agora chama o seletor e o arquivo gravado restaura num repositorio novo`() {
        val recorder = Recorder()
        openBackupSettings(recorder)

        rule.onNodeWithText("Salvar uma cópia agora").performScrollTo().performClick()
        // O cofre só sai do app com a senha mestra, mesmo cifrado.
        waitFor("Confirme a senha mestra")
        assertEquals(0, recorder.saveCopyNames.size, "o seletor abriu antes da senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Confirmar").performClick()
        awaitUntil(what = "o seletor de arquivos abrir") { recorder.saveCopyNames.size == 1 }

        assertEquals(1, recorder.saveCopyNames.size)
        val name = recorder.saveCopyNames.single()
        assertTrue(name.startsWith("sigilo-backup-") && name.endsWith(".sgl"), "nome sugerido: $name")
        container.backup.exportTo(copyDestination)
        awaitUntil(what = "o backup ser gravado") { documents.contents[copyDestination] != null && status().lastBackupAt != null }
        waitFor("Último backup: ${today()}")

        val other = VaultRepository(
            storage = VaultStorage(folder.newFolder().toPath()),
            dispatcher = Dispatchers.IO,
            kdfParams = fastKdf
        )
        runOnMainLooper { other.initialize() }
        val result = runOnMainLooper { other.restore(checkNotNull(documents.contents[copyDestination]), master.toCharArray()) }
        assertIs<RestoreResult.Success>(result)
        val restored = assertIs<VaultState.Unlocked>(other.state.value).entries
        assertEquals(listOf("GLPI"), restored.map { it.title })
        assertEquals("Primeira#1", restored.single().password)
    }

    @Test
    fun `a copia gravada nao abre com uma senha mestra errada`() {
        val recorder = Recorder()
        openBackupSettings(recorder)
        container.backup.exportTo(copyDestination)
        awaitUntil(what = "o backup ser gravado") { documents.contents[copyDestination] != null && status().lastBackupAt != null }

        val other = VaultRepository(
            storage = VaultStorage(folder.newFolder().toPath()),
            dispatcher = Dispatchers.IO,
            kdfParams = fastKdf
        )
        runOnMainLooper { other.initialize() }

        assertEquals(
            RestoreResult.WrongPassword,
            runOnMainLooper { other.restore(checkNotNull(documents.contents[copyDestination]), "outra senha qualquer 99".toCharArray()) }
        )
    }

    // --- "abrir com o Sigilo" ---

    private val incoming = Uri.parse("content://provedor.teste/document/vindo-de-fora.sgl")

    private fun deliver(bytes: ByteArray) {
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        shadowOf(resolver).registerInputStream(incoming, ByteArrayInputStream(bytes))
        container.incomingBackup.value = incoming
    }

    private fun restoreThroughTheUi(bytes: ByteArray, password: String) {
        launch()
        waitFor("Criar meu cofre")
        deliver(bytes)
        waitFor("Restaurar backup")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")
        rule.onNodeWithText("Senha mestra do backup").performTextInput(password)
        rule.onNodeWithText("Restaurar").performClick()
    }

    @Test
    fun `sem cofre um arquivo entregue leva ao passo de restauracao`() {
        launch()
        waitFor("Criar meu cofre")

        deliver(otherDeviceBackup())

        waitFor("Restaurar backup")
        waitFor("Arquivo: vindo-de-fora.sgl", substring = true)
        rule.onNodeWithText("Restaurar").assertIsNotEnabled()
        awaitUntil(what = "o arquivo ser consumido") { container.incomingBackup.value == null }
    }

    @Test
    fun `sem cofre um arquivo entregue restaura com a senha certa`() {
        restoreThroughTheUi(otherDeviceBackup(), master)

        waitFor("Banco")
        val entry = entries().single()
        assertEquals("Banco", entry.title)
        assertEquals("maria", entry.username)
        assertEquals("Senha-do-banco#1", entry.password)
        assertEquals("Daniel", runOnMainLooper { container.settings.current().username })
    }

    @Test
    fun `restaurar com a senha errada mostra o erro e nao cria o cofre`() {
        restoreThroughTheUi(otherDeviceBackup(), "senha errada do backup")

        waitFor("Essa não é a senha mestra deste backup.")
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `arquivo que nao e um backup mostra a mensagem de arquivo invalido`() {
        restoreThroughTheUi(ByteArray(200) { (it * 7).toByte() }, master)

        waitFor("O arquivo não é um backup do Sigilo ou está corrompido.")
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `com cofre aberto o arquivo entregue e ignorado e o cofre continua intacto`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch()
        waitFor("GLPI")

        deliver(otherDeviceBackup())

        awaitUntil(what = "o arquivo ser descartado") { container.incomingBackup.value == null }
        waitFor("GLPI")
        assertEquals(listOf("GLPI"), entries().map { it.title })
        assertTrue(!isShown("Restaurar backup"))
    }

    @Test
    fun `com cofre trancado o arquivo entregue e ignorado e sai o aviso de que o app precisa estar vazio`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.lock() }
        launch()
        waitFor("Desbloquear")

        deliver(otherDeviceBackup())

        awaitUntil(what = "o arquivo ser descartado") { container.incomingBackup.value == null }
        assertEquals(AppNotice.RESTORE_NEEDS_EMPTY_APP, container.notices.value)
        assertTrue(!isShown("Restaurar backup"))
        assertEquals(VaultState.Locked, container.vault.state.value)
    }

    // --- versão mais nova ---

    private val newerMessage = "Esse backup foi feito por uma versão mais nova do Sigilo. Atualize o app e tente de novo."

    @Test
    fun `backup com byte de versao de formato 2 mostra a mensagem de versao mais nova`() {
        val newer = otherDeviceBackup().also { it[4] = 2 }

        restoreThroughTheUi(newer, master)

        waitFor(newerMessage)
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `backup com schemaVersion 2 mostra a mensagem de versao mais nova`() {
        val random = SecureRandom()
        val created = VaultFile.newHeader(master.toCharArray(), fastKdf, random, BouncyCastleArgon2id)
        val newer = VaultFile.seal(
            created.header,
            created.vaultKey,
            """{"schemaVersion":2,"entries":[],"campoDoFuturo":"valor"}""".toByteArray(),
            random
        )

        restoreThroughTheUi(newer, master)

        waitFor(newerMessage)
        assertEquals(VaultState.Missing, container.vault.state.value)
    }
}

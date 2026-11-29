package io.github.danielfreitasdev.sigilo.data

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.testing.FakeDocuments
import io.github.danielfreitasdev.sigilo.testing.MutableClock
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BackupManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clock = MutableClock()
    private val documents = FakeDocuments()
    private val master = "cavalo-bateria-grampo-42"
    private val destination = Uri.parse("content://provedor.teste/document/backup-automatico.sgl")
    private val processes = mutableListOf<AppProcess>()

    /**
     * Uma execução do app: preferências, cofre e motor de backup sobre os mesmos arquivos em disco.
     * Criar outra depois de [kill] equivale a fechar o app e abrir de novo.
     */
    private inner class AppProcess(autoDelay: Duration, docs: BackupDocuments, writeTimeout: Duration) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(scope.coroutineContext + Dispatchers.IO)) {
                folder.root.resolve("settings.preferences_pb")
            }
        )
        val vault = VaultRepository(
            storage = VaultStorage(folder.root.toPath().resolve("cofre")),
            dispatcher = Dispatchers.IO,
            clock = clock,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1)
        )
        val notices = MutableStateFlow<AppNotice?>(null)
        val backup = BackupManager(context, vault, settings, docs, scope, notices, clock, Dispatchers.IO, autoDelay, writeTimeout)

        init {
            runBlocking { vault.initialize() }
        }

        fun kill() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun start(
        autoDelay: Duration = 50.milliseconds,
        docs: BackupDocuments = documents,
        writeTimeout: Duration = BackupManager.DEFAULT_WRITE_TIMEOUT
    ) = AppProcess(autoDelay, docs, writeTimeout).also { processes += it }

    @Before
    fun setUp() {
        // O FileProvider guarda numa variável estática a pasta de cada authority. O Robolectric
        // reaproveita a classe entre testes, mas dá a cada teste uma pasta de dados nova.
        FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() }
    }

    @After
    fun tearDown() = processes.forEach { it.kill() }

    private fun AppProcess.createVault() = runBlocking {
        vault.create(master.toCharArray())
        vault.addEntry(EntryDetails(title = "Banco"), "senha-do-banco-1")
    }

    private fun AppProcess.addEntry(title: String) = runBlocking { vault.addEntry(EntryDetails(title = title), "senha-$title") }

    private fun AppProcess.stored(): ByteArray = assertNotNull(runBlocking { vault.storedFile() })

    private fun AppProcess.awaitStatus(predicate: (BackupStatus) -> Boolean): BackupStatus = runBlocking {
        withTimeout(10_000) { backup.status.first(predicate) }
    }

    private fun AppProcess.awaitNotice(): AppNotice = runBlocking {
        val notice = withTimeout(10_000) { notices.first { it != null } }
        notices.value = null
        assertNotNull(notice)
    }

    /** Espera o destino ter exatamente o arquivo do cofre atual. */
    private fun AppProcess.awaitDestinationUpToDate() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!documents.contents[destination].contentEquals(stored())) {
            check(System.currentTimeMillis() < deadline) { "o destino não recebeu o cofre atual" }
            Thread.sleep(20)
        }
    }

    /** Abre o arquivo como um backup num aparelho novo. */
    private fun restoreElsewhere(backup: ByteArray, password: String): RestoreResult = runBlocking {
        val other = VaultRepository(
            storage = VaultStorage(folder.newFolder().toPath()),
            dispatcher = Dispatchers.IO,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1)
        )
        other.initialize()
        other.restore(backup, password.toCharArray())
    }

    // Exportação manual

    @Test
    fun `exportacao manual grava exatamente o cofre em disco mesmo trancado e marca o backup em dia`() {
        val app = start(docs = ContentResolverDocuments(context))
        app.createVault()
        runBlocking { app.vault.lock() }
        val file = File(folder.root, "sigilo-backup.sgl")

        app.backup.exportTo(Uri.fromFile(file))

        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        assertContentEquals(app.stored(), file.readBytes())
        val status = app.awaitStatus { !it.pendingChanges }
        assertTrue(status.hasVault)
        assertEquals(clock.millis(), status.lastBackupAt)
    }

    @Test
    fun `o arquivo exportado restaura o cofre em outro aparelho com a senha mestra`() {
        val app = start(docs = ContentResolverDocuments(context))
        app.createVault()
        app.addEntry("Email")
        val file = File(folder.root, "sigilo-backup.sgl")

        app.backup.exportTo(Uri.fromFile(file))
        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())

        assertEquals(RestoreResult.Success(entryCount = 2), restoreElsewhere(file.readBytes(), master))
    }

    @Test
    fun `provedor que grava conteudo diferente e falha, o documento e descartado e o estado nao muda`() {
        val app = start()
        app.createVault()
        documents.corruptsWrites = true

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, app.awaitNotice())
        assertEquals(listOf(destination), documents.deleted.toList())
        val status = app.awaitStatus { it.hasVault }
        assertNull(status.lastBackupAt)
        assertTrue(status.pendingChanges)
    }

    @Test
    fun `provedor que nao trunca e deixa sobra do conteudo antigo e falha`() {
        val app = start()
        app.createVault()
        documents.ignoresTruncation = true
        documents.contents[destination] = ByteArray(64 * 1024) { 7 }

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, app.awaitNotice())
        assertTrue(destination in documents.deleted)
        assertNull(app.awaitStatus { it.hasVault }.lastBackupAt)
    }

    @Test
    fun `gravacao interrompida e falha`() {
        val app = start()
        app.createVault()
        documents.failsWrites = true

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, app.awaitNotice())
        assertNull(app.awaitStatus { it.hasVault }.lastBackupAt)
    }

    @Test
    fun `provedor que nao deixa reler conta como gravado`() {
        val app = start()
        app.createVault()
        documents.unreadable = true

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        assertContentEquals(app.stored(), documents.contents[destination])
        assertEquals(clock.millis(), app.awaitStatus { !it.pendingChanges }.lastBackupAt)
    }

    @Test
    fun `provedor que recusa o modo de truncar recebe a gravacao no modo simples`() {
        val app = start()
        app.createVault()
        documents.rejectsTruncateMode = true

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        assertEquals(listOf("w"), documents.modes.toList())
        assertContentEquals(app.stored(), documents.contents[destination])
    }

    @Test
    fun `desistir da escolha nao grava nem avisa nada`() {
        val app = start()
        app.createVault()

        assertNull(app.backup.exportTo(null))
        assertNull(app.backup.enableAutoBackup(null))

        assertTrue(documents.modes.isEmpty())
        assertNull(app.notices.value)
    }

    @Test
    fun `alteracao no cofre deixa o backup pendente ate o proximo backup`() {
        val app = start()
        app.createVault()
        assertTrue(app.awaitStatus { it.hasVault }.pendingChanges, "cofre que nunca teve backup está pendente")

        app.backup.exportTo(destination)
        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        app.awaitStatus { !it.pendingChanges }

        app.addEntry("Email")
        app.awaitStatus { it.pendingChanges }

        app.backup.exportTo(destination)
        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        app.awaitStatus { !it.pendingChanges }
    }

    // Backup automático

    @Test
    fun `automatico leva cada gravacao ao destino, inclusive a troca de senha mestra`() {
        val app = start()
        app.createVault()

        app.backup.enableAutoBackup(destination)

        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        assertTrue(destination in documents.persisted)
        assertContentEquals(app.stored(), documents.contents[destination])
        assertEquals("backup-automatico.sgl", app.awaitStatus { !it.pendingChanges }.autoDestination)

        app.addEntry("Email")
        app.awaitDestinationUpToDate()

        assertTrue(runBlocking { app.vault.changeMasterPassword(master.toCharArray(), "nova-senha-mestra-77".toCharArray()) })
        app.awaitDestinationUpToDate()
        val status = app.awaitStatus { !it.pendingChanges }
        assertFalse(status.autoFailed)
        assertEquals(
            RestoreResult.Success(entryCount = 2),
            restoreElsewhere(documents.contents.getValue(destination), "nova-senha-mestra-77")
        )
    }

    @Test
    fun `alteracoes em rajada terminam no destino com o conteudo final`() {
        val app = start(autoDelay = 300.milliseconds)
        app.createVault()
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        val writesBefore = documents.modes.size

        repeat(5) { app.addEntry("Item $it") }

        app.awaitDestinationUpToDate()
        assertEquals(RestoreResult.Success(entryCount = 6), restoreElsewhere(documents.contents.getValue(destination), master))
        assertTrue(documents.modes.size - writesBefore < 5, "a rajada deveria virar menos gravações que alterações")
    }

    @Test
    fun `falha do automatico marca o estado sem tocar no destino e o sucesso seguinte limpa`() {
        val app = start()
        app.createVault()
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        val lastGood = documents.contents.getValue(destination)
        val lastBackupAt = app.awaitStatus { !it.pendingChanges }.lastBackupAt

        // O usuário revogou a permissão (ou o documento sumiu do provedor).
        documents.revoked += destination
        clock.advanceDays(1)
        app.addEntry("Email")

        val failed = app.awaitStatus { it.autoFailed }
        assertEquals(AppNotice.AUTO_BACKUP_FAILED, app.awaitNotice())
        assertContentEquals(lastGood, documents.contents[destination])
        assertTrue(documents.deleted.isEmpty())
        assertEquals(lastBackupAt, failed.lastBackupAt)
        assertTrue(failed.pendingChanges)
        assertEquals("backup-automatico.sgl", failed.autoDestination, "a falha não desliga o automático sozinha")

        documents.revoked -= destination
        clock.advanceDays(1)
        app.backup.retryAutoBackup()

        val recovered = app.awaitStatus { !it.autoFailed && !it.pendingChanges }
        app.awaitDestinationUpToDate()
        assertEquals(clock.millis(), recovered.lastBackupAt)
    }

    @Test
    fun `provedor travado e abandonado e nao prende os backups seguintes`() {
        val app = start(writeTimeout = 300.milliseconds)
        app.createVault()
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        app.awaitStatus { !it.pendingChanges }
        val other = Uri.parse("content://provedor.teste/document/outro.sgl")

        // O app dono do destino para de responder (a nuvem sem rede, por exemplo).
        val release = CountDownLatch(1)
        documents.hang = release
        app.addEntry("Email")

        // Passado o limite, a tentativa vira falha visível, em vez de "atualizando" para sempre.
        app.awaitStatus { it.autoFailed }
        assertEquals(AppNotice.AUTO_BACKUP_FAILED, app.awaitNotice())

        // A vez de gravar foi liberada: um backup manual em outro lugar não fica esperando o travado.
        documents.hang = null
        app.backup.exportTo(other)
        assertEquals(AppNotice.BACKUP_SAVED, app.awaitNotice())
        assertContentEquals(app.stored(), documents.contents[other])

        // Enquanto a gravação antiga continuar presa, nada novo vai para aquele destino: quando ela
        // destravasse, poria o conteúdo velho por cima do novo sem ninguém perceber.
        app.addEntry("Wi-Fi")
        app.backup.retryAutoBackup()
        Thread.sleep(400)
        assertTrue(app.backup.status.value.autoFailed)

        // O provedor volta; a gravação presa termina e a próxima tentativa põe o destino em dia.
        release.countDown()
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            app.backup.retryAutoBackup()
            val status = app.backup.status.value
            if (!status.autoFailed && !status.pendingChanges) break
            check(System.currentTimeMillis() < deadline) { "o backup automático não se recuperou" }
            Thread.sleep(100)
        }
        app.awaitDestinationUpToDate()
    }

    @Test
    fun `documento que some depois de gravado nao conta como backup`() {
        // Não é "o provedor não deixa reler": a releitura diz que o documento não existe.
        val vanishing = object : BackupDocuments by documents {
            override fun openInput(uri: Uri) = throw java.io.FileNotFoundException(uri.toString())
        }
        val app = start(docs = vanishing)
        app.createVault()

        app.backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, app.awaitNotice())
        assertNull(app.backup.status.value.lastBackupAt)
    }

    @Test
    fun `pendencia do automatico e retomada quando o app abre de novo`() {
        // O processo morre antes de o atraso vencer: a alteração nunca chegou ao destino.
        val first = start(autoDelay = 1.hours)
        first.createVault()
        first.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, first.awaitNotice())
        first.addEntry("Email")
        first.awaitStatus { it.pendingChanges }
        first.kill()

        val second = start()

        val status = second.awaitStatus { it.hasVault && !it.pendingChanges }
        second.awaitDestinationUpToDate()
        assertEquals("backup-automatico.sgl", status.autoDestination)
    }

    @Test
    fun `ligar com o primeiro backup falhando nao liga o automatico`() {
        val app = start()
        app.createVault()
        documents.corruptsWrites = true

        app.backup.enableAutoBackup(destination)

        assertEquals(AppNotice.AUTO_BACKUP_SETUP_FAILED, app.awaitNotice())
        val status = app.awaitStatus { it.hasVault }
        assertNull(status.autoDestination)
        assertNull(status.lastBackupAt)
        assertFalse(destination in documents.persisted, "a permissão do destino que falhou é devolvida")
        assertTrue(documents.deleted.isEmpty(), "o documento escolhido pode ter um backup antigo: não se apaga")
    }

    @Test
    fun `trocar de destino devolve a permissao do anterior`() {
        val app = start()
        app.createVault()
        val other = Uri.parse("content://provedor.teste/document/outro.sgl")
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())

        app.backup.enableAutoBackup(other)

        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        assertEquals(setOf(other), documents.persisted.toSet())
        assertEquals("outro.sgl", app.awaitStatus { it.autoDestination == "outro.sgl" }.autoDestination)
    }

    @Test
    fun `desligar para de gravar, devolve a permissao e nao apaga o arquivo`() {
        val app = start()
        app.createVault()
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, app.awaitNotice())
        val lastCopy = documents.contents.getValue(destination)

        runBlocking { app.backup.disableAutoBackup().join() }
        app.addEntry("Email")
        app.backup.retryAutoBackup()
        Thread.sleep(500)

        assertNull(app.awaitStatus { it.pendingChanges }.autoDestination)
        assertTrue(documents.persisted.isEmpty())
        assertContentEquals(lastCopy, documents.contents[destination])
    }

    // Compartilhar e cofre ausente

    @Test
    fun `compartilhar entrega o cofre cifrado so para leitura e nao conta como backup`() {
        val app = start()
        app.createVault()
        val stale = File(context.cacheDir, "share/antigo.sgl").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }

        val intent = assertNotNull(runBlocking { app.backup.shareIntent() })

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("application/octet-stream", intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        val uri = assertNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("content", uri.scheme)
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
        val shared = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        assertContentEquals(app.stored(), shared)
        assertFalse(stale.exists(), "cópias antigas para compartilhar são apagadas")
        assertNull(app.awaitStatus { it.hasVault }.lastBackupAt)
    }

    @Test
    fun `copia para compartilhar some quando a senha mestra muda`() {
        val app = start()
        app.createVault()
        val intent = assertNotNull(runBlocking { app.backup.shareIntent() })
        val uri = assertNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        val copy = File(context.cacheDir, "share/${uri.lastPathSegment}")
        assertTrue(copy.exists())

        assertTrue(runBlocking { app.vault.changeMasterPassword(master.toCharArray(), "nova-senha-mestra-77".toCharArray()) })

        // Nada no aparelho pode continuar abrindo com a senha antiga.
        val deadline = System.currentTimeMillis() + 10_000
        while (copy.exists()) {
            check(System.currentTimeMillis() < deadline) { "a cópia antiga continua no cache" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `sem cofre o estado diz isso e nada e gravado`() {
        val app = start()
        assertIs<VaultState.Missing>(app.vault.state.value)

        app.backup.exportTo(destination)
        assertEquals(AppNotice.BACKUP_FAILED, app.awaitNotice())
        app.backup.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_SETUP_FAILED, app.awaitNotice())

        assertNull(runBlocking { app.backup.shareIntent() })
        val status = app.backup.status.value
        assertFalse(status.hasVault)
        assertFalse(status.pendingChanges)
        assertNull(status.lastBackupAt)
        assertNull(status.autoDestination)
        assertTrue(documents.contents.isEmpty())
        assertTrue(documents.modes.isEmpty())
    }

    @Test
    fun `apagar o cofre deixa o estado sem cofre`() {
        val app = start()
        app.createVault()
        app.awaitStatus { it.hasVault }

        runBlocking { app.vault.destroy() }

        val status = app.awaitStatus { !it.hasVault }
        assertFalse(status.pendingChanges)
    }
}

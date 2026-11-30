package io.github.danielfreitasdev.sigilo.data

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.testing.FakeDocuments
import io.github.danielfreitasdev.sigilo.testing.MutableClock
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineExceptionHandler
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Provedores de documentos que falham de jeitos que um arquivo local nunca falha: exceções fora do
 * contrato do `ContentResolver`, travamentos em chamadas que não são a gravação, releitura que cai
 * no meio, destino apagado por fora. Em todos, o backup tem de dar falha visível, nunca "em dia".
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BackupProviderFailuresTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clock = MutableClock()
    private val fake = FakeDocuments()
    private val master = "senha-inventada-de-teste-913"
    private val destination = Uri.parse("content://provedor.teste/document/backup.sgl")

    /** O que escaparia do BackupManager para o tratador de exceções do processo (no app, uma queda). */
    private val uncaught = AtomicReference<Throwable?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> uncaught.set(e) })
    private val settings by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(scope.coroutineContext + Dispatchers.IO)) {
                folder.root.resolve("settings.preferences_pb")
            }
        )
    }
    private val vault by lazy {
        VaultRepository(
            storage = VaultStorage(folder.root.toPath().resolve("cofre")),
            dispatcher = Dispatchers.IO,
            clock = clock,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1)
        )
    }
    private val notices = MutableStateFlow<AppNotice?>(null)

    /** Um [BackupManager] novo sobre as mesmas preferências e o mesmo cofre equivale a abrir o app de novo. */
    private fun manager(docs: BackupDocuments, writeTimeout: Duration = BackupManager.DEFAULT_WRITE_TIMEOUT) =
        BackupManager(context, vault, settings, docs, scope, notices, clock, Dispatchers.IO, 50.milliseconds, writeTimeout)

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        assertNull(uncaught.get(), "nenhuma exceção pode escapar do BackupManager")
    }

    private fun createVault() = runBlocking {
        vault.initialize()
        vault.create(master.toCharArray())
        vault.addEntry(EntryDetails(title = "Exemplo"), "senha-exemplo-1")
    }

    private fun addEntry(title: String) = runBlocking { vault.addEntry(EntryDetails(title = title), "senha-$title") }

    private fun stored() = assertNotNull(runBlocking { vault.storedFile() })

    private fun awaitNotice(): AppNotice = runBlocking {
        val notice = withTimeout(10_000) { notices.first { it != null } }
        notices.value = null
        assertNotNull(notice)
    }

    private fun BackupManager.awaitStatus(predicate: (BackupStatus) -> Boolean): BackupStatus = runBlocking {
        withTimeout(10_000) { status.first(predicate) }
    }

    private fun awaitDestinationUpToDate() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!fake.contents[destination].contentEquals(stored())) {
            check(System.currentTimeMillis() < deadline) { "o destino não recebeu o cofre atual" }
            Thread.sleep(20)
        }
    }

    private fun enabled(docs: BackupDocuments = fake): BackupManager = manager(docs).also {
        it.enableAutoBackup(destination)
        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, awaitNotice())
        it.awaitStatus { status -> !status.pendingChanges }
    }

    /** Dublê que lança, em qualquer chamada ao documento, o erro que estiver em [failure]. */
    private inner class FlakyDocuments : BackupDocuments by fake {
        @Volatile var failure: (() -> RuntimeException)? = null

        private fun maybeFail() {
            failure?.let { throw it() }
        }

        override fun openOutput(uri: Uri, mode: String): OutputStream? {
            maybeFail()
            return fake.openOutput(uri, mode)
        }

        override fun openInput(uri: Uri): InputStream? {
            maybeFail()
            return fake.openInput(uri)
        }

        override fun displayName(uri: Uri): String? {
            maybeFail()
            return fake.displayName(uri)
        }
    }

    // Exceções fora do contrato do ContentResolver (BKP-01)

    @Test
    fun `IllegalStateException do provedor vira falha avisada e o automatico volta quando ele se recupera`() {
        createVault()
        val flaky = FlakyDocuments()
        val backup = enabled(flaky)

        // IllegalStateException e NullPointerException atravessam o Binder com o mesmo tipo.
        flaky.failure = { IllegalStateException("provedor com defeito") }
        addEntry("Outro")

        assertEquals(AppNotice.AUTO_BACKUP_FAILED, awaitNotice())
        assertTrue(backup.awaitStatus { it.autoFailed }.pendingChanges)

        flaky.failure = null
        addEntry("Terceiro")
        val recovered = backup.awaitStatus { !it.autoFailed && !it.pendingChanges }
        awaitDestinationUpToDate()
        assertEquals("backup.sgl", recovered.autoDestination)
    }

    @Test
    fun `NullPointerException do provedor na exportacao manual vira BACKUP_FAILED`() {
        createVault()
        val flaky = FlakyDocuments().apply { failure = { NullPointerException("provedor com defeito") } }

        manager(flaky).exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
    }

    @Test
    fun `nome do destino que lanca ao consultar nao impede ligar o automatico`() {
        createVault()
        val nameless = object : BackupDocuments by fake {
            override fun displayName(uri: Uri): String = throw IllegalStateException("cursor com defeito")
        }
        val backup = manager(nameless)

        backup.enableAutoBackup(destination)

        assertEquals(AppNotice.AUTO_BACKUP_ENABLED, awaitNotice())
        assertEquals("backup.sgl", backup.awaitStatus { it.autoDestination != null }.autoDestination)
    }

    @Test
    fun `ContentResolverDocuments devolve nome nulo quando o provedor lanca IllegalStateException`() {
        Robolectric.setupContentProvider(ThrowingProvider::class.java, "provedor.defeituoso")

        assertNull(ContentResolverDocuments(context).displayName(Uri.parse("content://provedor.defeituoso/document/x.sgl")))
    }

    // Provedor travado fora da gravação (BKP-02)

    @Test
    fun `provedor travado na exportacao manual avisa a falha no limite e nao prende a copia para outro destino`() {
        createVault()
        val gate = CountDownLatch(1)
        val hung = Uri.parse("content://provedor.travado/document/copia.sgl")
        val docs = object : BackupDocuments by fake {
            private fun block() {
                // Não responde à interrupção, como uma chamada por Binder a um app que não responde.
                while (gate.count > 0) runCatching { gate.await() }
            }

            override fun openOutput(uri: Uri, mode: String): OutputStream? {
                if (uri == hung) block()
                return fake.openOutput(uri, mode)
            }

            override fun delete(uri: Uri): Boolean {
                if (uri == hung) block()
                return fake.delete(uri)
            }
        }
        val backup = manager(docs, writeTimeout = 300.milliseconds)

        try {
            backup.exportTo(hung)
            assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
            assertTrue(hung !in fake.deleted, "não se chama de novo um provedor que está preso")

            backup.exportTo(destination)
            assertEquals(AppNotice.BACKUP_SAVED, awaitNotice())
            assertContentEquals(stored(), fake.contents[destination])
        } finally {
            gate.countDown()
        }
    }

    // Releitura (BKP-03)

    @Test
    fun `gravacao pela metade com releitura que cai no meio nao conta como backup`() {
        createVault()
        val halfWriter = object : BackupDocuments by fake {
            override fun openOutput(uri: Uri, mode: String): OutputStream = object : ByteArrayOutputStream() {
                override fun close() {
                    val all = toByteArray()
                    fake.contents[uri] = all.copyOf(all.size / 2)
                }
            }

            override fun openInput(uri: Uri): InputStream = object : InputStream() {
                override fun read(): Int = throw IOException("a conexão caiu durante a releitura")
            }
        }
        val backup = manager(halfWriter)

        backup.exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
        assertNull(backup.awaitStatus { it.hasVault }.lastBackupAt)
    }

    @Test
    fun `releitura que devolve fluxo nulo nao conta como backup`() {
        createVault()
        val blackHole = object : BackupDocuments by fake {
            override fun openOutput(uri: Uri, mode: String): OutputStream = OutputStream.nullOutputStream()
            override fun openInput(uri: Uri): InputStream? = null
        }

        manager(blackHole).exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
    }

    // Destino apagado por fora (BKP-04)

    /** Como um provedor de verdade: abrir um documento que não existe mais dá FileNotFoundException. */
    private val strict = object : BackupDocuments by fake {
        override fun openOutput(uri: Uri, mode: String): OutputStream? {
            if (!fake.contents.containsKey(uri)) throw FileNotFoundException(uri.toString())
            return fake.openOutput(uri, mode)
        }
    }

    @Test
    fun `destino apagado por fora vira falha quando o app abre de novo`() {
        createVault()
        fake.contents[destination] = ByteArray(0)
        enabled(strict)
        fake.contents.remove(destination)

        val reopened = manager(strict)

        assertEquals(AppNotice.AUTO_BACKUP_FAILED, awaitNotice())
        assertTrue(reopened.awaitStatus { it.autoFailed }.hasVault)
    }

    @Test
    fun `destino apagado por fora vira falha ao tentar de novo`() {
        createVault()
        fake.contents[destination] = ByteArray(0)
        val backup = enabled(strict)
        fake.contents.remove(destination)

        backup.retryAutoBackup()

        assertEquals(AppNotice.AUTO_BACKUP_FAILED, awaitNotice())
        assertTrue(backup.awaitStatus { it.autoFailed }.autoFailed)
    }

    @Test
    fun `destino que perdeu a permissao vira falha quando o app abre de novo`() {
        // O Android revoga a permissão sobre um documento apagado pelo gerenciador de arquivos: dali
        // em diante abrir para ler ou para gravar dá SecurityException. Não é passageiro, e o app não
        // pode continuar dizendo "em dia".
        createVault()
        enabled()
        fake.revoked += destination

        val reopened = manager(fake)

        assertEquals(AppNotice.AUTO_BACKUP_FAILED, awaitNotice())
        assertTrue(reopened.awaitStatus { it.autoFailed }.hasVault)
    }

    @Test
    fun `destino que so recusa a leitura com a permissao ainda guardada nao e regravado nem vira falha`() {
        // Provedor que deixa gravar e não deixa ler. A permissão continua guardada, então a recusa
        // não quer dizer que o arquivo sumiu: regravá-lo a cada abertura do app seria arriscar à toa
        // um backup que pode estar bom.
        createVault()
        enabled()
        val readAttempts = AtomicInteger()
        val writeOnly = object : BackupDocuments by fake {
            override fun openInput(uri: Uri): InputStream? {
                readAttempts.incrementAndGet()
                throw SecurityException("leitura recusada")
            }
        }
        val writesBefore = fake.modes.size

        val reopened = manager(writeOnly)
        val status = reopened.awaitStatus { it.hasVault && !it.pendingChanges }
        // A regravação, se houvesse, viria logo depois da leitura recusada: a espera começa dela.
        val deadline = System.currentTimeMillis() + 10_000
        while (readAttempts.get() == 0) {
            check(System.currentTimeMillis() < deadline) { "o destino não foi relido ao abrir o app" }
            Thread.sleep(20)
        }
        Thread.sleep(500)

        assertFalse(status.autoFailed)
        assertFalse(reopened.status.value.autoFailed)
        assertEquals(writesBefore, fake.modes.size, "o destino foi regravado sem motivo")
        assertNull(notices.value)
    }

    @Test
    fun `provedor que recusa a leitura de um arquivo apagado sem revogar a permissao vira falha`() {
        // Há provedor que responde "sem permissão", e não "não existe", para um arquivo apagado, e a
        // permissão guardada continua lá. O documento não é mais reconhecido: o app tenta regravar,
        // não consegue e avisa, em vez de continuar dizendo "em dia".
        createVault()
        enabled()
        val gone = object : BackupDocuments by fake {
            override fun openInput(uri: Uri): InputStream? = throw SecurityException("sem permissão")

            override fun displayName(uri: Uri): String? = null

            override fun openOutput(uri: Uri, mode: String): OutputStream? = throw FileNotFoundException(uri.toString())
        }

        val reopened = manager(gone)

        assertEquals(AppNotice.AUTO_BACKUP_FAILED, awaitNotice())
        assertTrue(reopened.awaitStatus { it.autoFailed }.hasVault)
    }

    @Test
    fun `destino alterado por fora e regravado quando o app abre de novo`() {
        createVault()
        enabled()
        fake.contents[destination] = byteArrayOf(1, 2, 3)

        val reopened = manager(fake)

        awaitDestinationUpToDate()
        assertFalse(reopened.awaitStatus { it.hasVault && !it.pendingChanges }.autoFailed)
    }

    @Test
    fun `sem conseguir reler o destino ao abrir o app nada e regravado nem vira falha`() {
        createVault()
        enabled()
        val good = assertNotNull(fake.contents[destination]).copyOf()
        val writesBefore = fake.modes.size
        // O provedor está fora do ar (sem rede, por exemplo): não deixa ler agora.
        val offline = object : BackupDocuments by fake {
            override fun openInput(uri: Uri): InputStream = throw IOException("sem rede")
        }

        val reopened = manager(offline)
        val status = reopened.awaitStatus { it.hasVault }
        Thread.sleep(500)

        // Regravar às cegas poria em risco um backup que está bom, e avisar falha a cada abertura
        // sem rede ensinaria o dono a ignorar o aviso.
        assertEquals(writesBefore, fake.modes.size)
        assertContentEquals(good, fake.contents[destination])
        assertFalse(status.autoFailed)
        assertFalse(reopened.status.value.autoFailed)
        assertNull(notices.value)
    }

    @Test
    fun `releitura que cai no meio ao abrir o app tambem nao regrava`() {
        createVault()
        enabled()
        val writesBefore = fake.modes.size
        val flaky = object : BackupDocuments by fake {
            override fun openInput(uri: Uri): InputStream = object : InputStream() {
                override fun read(): Int = throw IOException("a conexão caiu no meio da leitura")
            }
        }

        val reopened = manager(flaky)
        reopened.awaitStatus { it.hasVault }
        Thread.sleep(500)

        assertEquals(writesBefore, fake.modes.size)
        assertFalse(reopened.status.value.autoFailed)
    }

    // Exportação manual que falha (BKP-06)

    @Test
    fun `exportacao que falha antes de gravar nao apaga o documento que ja tinha conteudo`() {
        createVault()
        // O usuário escolheu "substituir" um backup antigo no seletor.
        val oldBackup = byteArrayOf(9, 9, 9, 9)
        fake.contents[destination] = oldBackup
        val refusing = object : BackupDocuments by fake {
            override fun openOutput(uri: Uri, mode: String): OutputStream = throw SecurityException("sem permissão de gravar")
        }

        manager(refusing).exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
        assertTrue(fake.deleted.isEmpty())
        assertContentEquals(oldBackup, fake.contents[destination])
    }

    @Test
    fun `exportacao que falha antes de gravar apaga o documento vazio que o seletor criou`() {
        createVault()
        fake.contents[destination] = ByteArray(0)
        val refusing = object : BackupDocuments by fake {
            override fun openOutput(uri: Uri, mode: String): OutputStream = throw SecurityException("sem permissão de gravar")
        }

        manager(refusing).exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
        assertEquals(listOf(destination), fake.deleted.toList())
    }

    @Test
    fun `exportacao sem como saber o que havia no documento nao o apaga`() {
        createVault()
        fake.contents[destination] = byteArrayOf(9, 9, 9, 9)
        val opaque = object : BackupDocuments by fake {
            override fun openInput(uri: Uri): InputStream = throw UnsupportedOperationException("este provedor não deixa ler")
            override fun openOutput(uri: Uri, mode: String): OutputStream = throw SecurityException("sem permissão de gravar")
        }

        manager(opaque).exportTo(destination)

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
        assertTrue(fake.deleted.isEmpty())
    }
}

/** Provedor alheio com defeito: a consulta lança uma exceção fora do contrato do ContentResolver. */
class ThrowingProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor =
        throw IllegalStateException("provedor alheio com defeito")

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

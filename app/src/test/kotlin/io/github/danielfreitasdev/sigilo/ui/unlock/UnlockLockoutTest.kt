package io.github.danielfreitasdev.sigilo.ui.unlock

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.vault.UnlockResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.security.AutoLocker
import io.github.danielfreitasdev.sigilo.testing.FakeBiometrics
import io.github.danielfreitasdev.sigilo.testing.FakeMonotonicClock
import io.github.danielfreitasdev.sigilo.testing.GatedArgon2id
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.settings.ConfirmMasterPasswordViewModel
import io.github.danielfreitasdev.sigilo.ui.settings.MasterPasswordViewModel
import io.github.danielfreitasdev.sigilo.ui.settings.ProtectedAction
import java.io.IOException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * O freio contra tentativa e erro da senha mestra, visto de quem chama: a tela de desbloqueio e a
 * troca de senha mestra. Cofre e preferências de verdade; só o Argon2id tem custo mínimo e pode ser
 * segurado no meio, para o teste agir enquanto a senha está sendo conferida.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UnlockLockoutTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val master = "cavalo-bateria-grampo-42"
    private val clock = FakeMonotonicClock()
    private val argon2 = GatedArgon2id()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notices = MutableStateFlow<AppNotice?>(null)
    private val store by lazy { HeldStore(PreferenceDataStoreFactory.create(scope = ioScope) { folder.root.resolve("s.preferences_pb") }) }
    private val settings by lazy { SettingsRepository(store) }
    private val biometrics by lazy { FakeBiometrics().also { it.settings = settings } }
    private val vault by lazy {
        VaultRepository(
            VaultStorage(folder.root.toPath().resolve("cofre")),
            Dispatchers.IO,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1),
            argon2 = argon2
        )
    }

    @After
    fun tearDown() = ioScope.cancel()

    /** Roda o looper principal (onde vive o viewModelScope) até [done] ficar verdadeiro. */
    private fun pumpUntil(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "tempo esgotado esperando $what" }
            pump()
        }
    }

    private fun pump() {
        // Sem composição no teste, é isto que avisa os snapshotFlow dos ViewModels de que algo mudou.
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }

    private fun settle() = repeat(20) { pump() }

    private fun attempts() = runOnMainLooper { settings.current().failedUnlockAttempts }

    private fun remainingBlock() = runOnMainLooper { settings.current().blockRemainingMillis(clock.elapsed, clock.boot) }

    /** Cofre trancado depois de cinco erros seguidos: a espera de 30 segundos acabou de começar. */
    private fun lockedVaultWithPendingBlock() = runOnMainLooper {
        vault.create(master.toCharArray())
        vault.lock()
        repeat(5) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        assertEquals(30_000, remainingBlock())
    }

    private fun unlockViewModel() = UnlockViewModel(vault, settings, biometrics, notices, clock)

    private fun masterPasswordViewModel() = MasterPasswordViewModel(
        vault,
        settings,
        biometrics,
        StrengthService(ioScope, Dispatchers.Default),
        clock,
        AutoLocker(vault, settings, ioScope, clock) { true },
        notices
    )

    private fun confirmViewModel() =
        ConfirmMasterPasswordViewModel(vault, settings, clock, AutoLocker(vault, settings, ioScope, clock) { true }, notices)

    /** Preferências de verdade, com a gravação podendo ser segurada logo depois de feita. */
    private class HeldStore(private val real: DataStore<Preferences>) : DataStore<Preferences> {
        @Volatile private var gate: CompletableDeferred<Unit>? = null
        private val written = CompletableDeferred<Unit>()

        /** Com `true`, toda leitura nova das preferências falha. */
        @Volatile var failReads = false

        override val data = flow {
            if (failReads) throw IOException("armazenamento falhou (teste)")
            emitAll(real.data)
        }

        val holding get() = written.isCompleted

        fun hold() {
            gate = CompletableDeferred()
        }

        fun release() = gate?.complete(Unit)

        /** Quantas gravações ainda dão certo antes de o armazenamento passar a falhar; `null` = todas. */
        @Volatile var writesLeft: Int? = null

        /** Só a próxima gravação falha. */
        @Volatile var failNextWrite = false

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failNextWrite) {
                failNextWrite = false
                throw IOException("armazenamento falhou (teste)")
            }
            writesLeft?.let { left ->
                if (left <= 0) throw IOException("armazenamento falhou (teste)")
                writesLeft = left - 1
            }
            val result = real.updateData(transform)
            gate?.let { held ->
                written.complete(Unit)
                held.await()
                gate = null
            }
            return result
        }
    }

    @Test
    fun `pedido de trancar enquanto a tentativa e contada deixa o cofre trancado`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
        }
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd(master)
        store.hold()

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa ser gravada") { store.holding }
        // A tela apaga com a tentativa já contada e a senha ainda por conferir.
        runOnMainLooper { vault.lock() }
        store.release()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()

        assertIs<VaultState.Locked>(vault.state.value)
        assertNull(viewModel.error)
        assertEquals(0, attempts(), "a senha estava certa: a tentativa não fica contada")
    }

    @Test
    fun `pedido de trancar com o pedido de digital aberto deixa o cofre trancado`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            biometrics.enroll(Activity(), checkNotNull(vault.copyOfVaultKey()))
            vault.lock()
        }
        val viewModel = unlockViewModel()
        val touch = CompletableDeferred<Unit>()
        biometrics.promptGate = touch

        viewModel.unlockWithBiometrics(Activity())
        pumpUntil("o pedido de digital abrir") { biometrics.promptOpened.isCompleted }
        // A tela apaga com o pedido de digital aberto; o dono toca no sensor depois.
        runOnMainLooper { vault.lock() }
        touch.complete(Unit)
        settle()
        pumpUntil("o pedido terminar") { !viewModel.busy }
        settle()

        assertIs<VaultState.Locked>(vault.state.value)
        assertNull(viewModel.error)
    }

    @Test
    fun `erro de leitura do cofre nao conta a tentativa nem apaga as anteriores`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        // No lugar do arquivo do cofre há um diretório: a leitura falha, e não por "não existe".
        val file = folder.root.toPath().resolve("cofre").resolve("vault.sgl")
        Files.delete(file)
        Files.createDirectory(file)
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd("um palpite qualquer")

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()

        assertEquals(UnlockError.Storage, viewModel.error)
        // Nem 3 (a senha não chegou a ser testada) nem 0 (os dois erros de antes continuam valendo).
        assertEquals(2, attempts())
    }

    @Test
    fun `falha ao contar a tentativa nao perdoa um erro anterior`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd("um palpite qualquer")
        // As preferências falham justamente ao contar: a tentativa nem entra na contagem.
        store.failNextWrite = true

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()

        assertEquals(UnlockError.Storage, viewModel.error)
        assertIs<VaultState.Locked>(vault.state.value)
        assertEquals(2, attempts(), "perdoou uma tentativa que não tinha sido contada")
    }

    @Test
    fun `se o perdao tambem falha ao gravar a tela mostra o erro e a tentativa fica contada`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val file = folder.root.toPath().resolve("cofre").resolve("vault.sgl")
        Files.delete(file)
        Files.createDirectory(file)
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd("um palpite qualquer")
        // Contar a tentativa ainda dá certo; daí em diante as preferências também falham.
        store.writesLeft = 1

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()
        store.writesLeft = null

        // Nenhuma exceção escapou (ela derrubaria o app na tela de desbloqueio), e contada é o lado seguro.
        assertEquals(UnlockError.Storage, viewModel.error)
        assertEquals(3, attempts())
    }

    @Test
    fun `palpite recusado continua contado mesmo que as preferencias falhem em seguida`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd("um palpite errado")
        // A tentativa é contada e a senha é recusada; a releitura das preferências, depois, falha.
        store.failReads = true

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()
        store.failReads = false

        assertEquals(UnlockError.Storage, viewModel.error)
        assertEquals(3, attempts(), "um palpite já recusado saiu da contagem")
    }

    @Test
    fun `senha certa com o conteudo danificado e a copia ilegivel nao fica contada como erro`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        // A chave abre com a senha certa, mas o conteúdo cifrado está danificado; e a cópia interna
        // não se deixa ler. O dono não errou a senha: não pode ser freado como quem erra.
        val directory = folder.root.toPath().resolve("cofre")
        val file = directory.resolve("vault.sgl")
        val bytes = Files.readAllBytes(file)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        Files.write(file, bytes)
        Files.deleteIfExists(directory.resolve("vault.bak"))
        Files.createDirectory(directory.resolve("vault.bak"))
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }

        repeat(3) {
            viewModel.password.setTextAndPlaceCursorAtEnd(master)
            viewModel.unlockWithPassword()
            pumpUntil("a tentativa terminar") { !viewModel.busy }
            settle()
        }

        assertEquals(UnlockError.Storage, viewModel.error)
        assertEquals(2, attempts())
        assertEquals(0, remainingBlock())
    }

    @Test
    fun `o dialogo da senha mestra apaga a senha digitada quando o cofre tranca`() {
        runOnMainLooper { vault.create(master.toCharArray()) }
        val store = ViewModelStore()
        val factory = viewModelFactory {
            initializer { confirmViewModel() }
        }
        val viewModel = ViewModelProvider.create(store, factory)[ConfirmMasterPasswordViewModel::class]
        viewModel.ask(ProtectedAction.SAVE_COPY)
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        // Trancar o cofre desmonta as telas do cofre aberto, e com elas os ViewModels.
        store.clear()

        assertEquals("", viewModel.password.text.toString())
        assertFalse(viewModel.password.undoState.canUndo, "a senha digitada continua no desfazer")
    }

    @Test
    fun `com espera a cumprir a senha certa nao abre o cofre nem com as preferencias ainda por ler`() {
        lockedVaultWithPendingBlock()
        val viewModel = unlockViewModel()
        // Processo recém-aberto: a cópia das preferências na tela ainda é a padrão, "sem espera".
        assertFalse(viewModel.settingsLoaded)
        assertEquals(0, viewModel.blockedFor())
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        viewModel.unlockWithPassword()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        settle()

        assertIs<VaultState.Locked>(vault.state.value)
        assertEquals(5, attempts())
        assertEquals(30_000, remainingBlock())
        assertEquals("", viewModel.password.text.toString())
    }

    @Test
    fun `com as preferencias ja lidas a espera barra a tentativa na propria tela`() {
        lockedVaultWithPendingBlock()
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        viewModel.unlockWithPassword()
        settle()

        assertIs<VaultState.Locked>(vault.state.value)
        assertEquals(5, attempts())
    }

    @Test
    fun `cumprida a espera a senha certa abre o cofre e zera o contador`() {
        lockedVaultWithPendingBlock()
        clock.elapsed += 30_000
        val viewModel = unlockViewModel()
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        viewModel.unlockWithPassword()
        pumpUntil("o cofre abrir") { vault.state.value is VaultState.Unlocked && !viewModel.busy }

        assertEquals(0, attempts())
        assertNull(viewModel.error)
    }

    @Test
    fun `a tentativa e contada antes de a senha ser conferida e o toque duplo conta uma vez`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
        }
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        argon2.hold()
        viewModel.password.setTextAndPlaceCursorAtEnd("palpite-errado-123")

        viewModel.unlockWithPassword()
        viewModel.unlockWithPassword()
        val waiter = Thread { argon2.awaitHeld() }.apply { start() }
        pumpUntil("a derivação da chave começar") { !waiter.isAlive }

        // A derivação está em andamento: matar o app agora não livraria a tentativa da contagem.
        assertEquals(1, attempts())
        argon2.release()
        pumpUntil("a tentativa terminar") { !viewModel.busy }
        assertIs<UnlockError.WrongPassword>(viewModel.error)
        assertEquals(1, attempts())
    }

    @Test
    fun `tela apagando enquanto a senha certa e conferida deixa o cofre trancado sem erro nem contagem`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            vault.lock()
        }
        val viewModel = unlockViewModel()
        pumpUntil("as preferências") { viewModel.settingsLoaded }
        argon2.hold()
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        viewModel.unlockWithPassword()
        val waiter = Thread { argon2.awaitHeld() }.apply { start() }
        pumpUntil("a derivação da chave começar") { !waiter.isAlive }
        // É o que o bloqueio automático faz quando a tela apaga: pede para trancar e espera a vez.
        // Noutra thread, e por isso com runBlocking: é ela que fica parada esperando a vez de trancar.
        val locking = Thread { runBlocking { vault.lock() } }.apply { start() }
        Thread.sleep(100)
        argon2.release()
        pumpUntil("a tentativa terminar") { !viewModel.busy && !locking.isAlive }

        assertIs<VaultState.Locked>(vault.state.value)
        assertNull(viewModel.error)
        assertEquals(0, attempts())
    }

    @Test
    fun `na troca de senha mestra cinco senhas atuais erradas trancam o cofre`() {
        runOnMainLooper { vault.create(master.toCharArray()) }
        val viewModel = masterPasswordViewModel()
        val newPassword = "tamandua-violino-orvalho-77"
        viewModel.new.setTextAndPlaceCursorAtEnd(newPassword)
        viewModel.confirmation.setTextAndPlaceCursorAtEnd(newPassword)

        var guesses = 0
        while (vault.state.value is VaultState.Unlocked && guesses < 10) {
            viewModel.current.setTextAndPlaceCursorAtEnd("palpite-$guesses")
            pumpUntil("o formulário ficar pronto") { viewModel.canSave }
            viewModel.save(null) { }
            guesses++
            pumpUntil("a tentativa terminar") { !viewModel.saving }
            settle()
        }

        assertEquals(5, guesses)
        assertIs<VaultState.Locked>(vault.state.value)
        assertEquals(30_000, remainingBlock())
    }

    @Test
    fun `na troca de senha mestra falha ao contar a tentativa nao apaga os erros anteriores`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            repeat(4) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = masterPasswordViewModel()
        val newPassword = "tamandua-violino-orvalho-77"
        viewModel.current.setTextAndPlaceCursorAtEnd("um palpite qualquer")
        viewModel.new.setTextAndPlaceCursorAtEnd(newPassword)
        viewModel.confirmation.setTextAndPlaceCursorAtEnd(newPassword)
        pumpUntil("o formulário ficar pronto") { viewModel.canSave }
        // As preferências param de gravar: nem a contagem da tentativa, nem o que vier depois.
        store.writesLeft = 0

        viewModel.save(null) { }
        pumpUntil("a tentativa terminar") { !viewModel.saving }
        settle()
        store.writesLeft = null

        // Nenhuma exceção escapou, o dono foi avisado, e os quatro erros de antes continuam contados.
        assertEquals(AppNotice.STORAGE_FAILED, notices.value)
        assertEquals(4, attempts(), "a falha de armazenamento zerou o freio de tentativas")
    }

    @Test
    fun `na troca de senha mestra a senha atual recusada continua contada mesmo com falha depois`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = masterPasswordViewModel()
        val newPassword = "tamandua-violino-orvalho-77"
        viewModel.current.setTextAndPlaceCursorAtEnd("um palpite qualquer")
        viewModel.new.setTextAndPlaceCursorAtEnd(newPassword)
        viewModel.confirmation.setTextAndPlaceCursorAtEnd(newPassword)
        pumpUntil("o formulário ficar pronto") { viewModel.canSave }
        // A tentativa é contada e a senha atual é recusada; a releitura das preferências, depois, falha.
        store.failReads = true

        viewModel.save(null) { }
        pumpUntil("a tentativa terminar") { !viewModel.saving }
        settle()
        store.failReads = false

        assertTrue(viewModel.wrongCurrent)
        assertEquals(AppNotice.STORAGE_FAILED, notices.value)
        // Nem 2 (o palpite recusado não é perdoado) nem 0 (a falha não zera os erros anteriores).
        assertEquals(3, attempts())
    }

    @Test
    fun `no dialogo da senha mestra falha das preferencias vira aviso e nao apaga os erros anteriores`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            repeat(3) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = confirmViewModel()
        viewModel.ask(ProtectedAction.ALLOW_SCREENSHOTS)
        viewModel.password.setTextAndPlaceCursorAtEnd("um palpite qualquer")
        store.writesLeft = 0
        var confirmed = false

        viewModel.confirm { confirmed = true }
        pumpUntil("a conferência terminar") { !viewModel.checking }
        settle()
        store.writesLeft = null

        assertFalse(confirmed)
        assertNull(viewModel.pending)
        assertEquals(AppNotice.STORAGE_FAILED, notices.value)
        assertEquals(3, attempts())
    }

    @Test
    fun `no dialogo da senha mestra falha ao gravar o ajuste nao derruba o app nem conta contra o dono`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            repeat(2) { assertTrue(settings.recordUnlockAttempt(clock.elapsed, clock.boot)) }
        }
        val viewModel = confirmViewModel()
        viewModel.ask(ProtectedAction.ALLOW_SCREENSHOTS)
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        // A senha estava certa e a contagem já foi zerada; é o ajuste que falha ao gravar.
        viewModel.confirm { throw IOException("armazenamento falhou (teste)") }
        pumpUntil("a conferência terminar") { !viewModel.checking }
        settle()

        assertNull(viewModel.pending)
        assertEquals(AppNotice.STORAGE_FAILED, notices.value)
        assertEquals(0, attempts())
    }

    @Test
    fun `na troca de senha mestra com espera a cumprir a senha atual nao e conferida e o cofre tranca`() {
        runOnMainLooper {
            vault.create(master.toCharArray())
            repeat(5) { settings.recordUnlockAttempt(clock.elapsed, clock.boot) }
        }
        val viewModel = masterPasswordViewModel()
        val newPassword = "tamandua-violino-orvalho-77"
        viewModel.current.setTextAndPlaceCursorAtEnd(master)
        viewModel.new.setTextAndPlaceCursorAtEnd(newPassword)
        viewModel.confirmation.setTextAndPlaceCursorAtEnd(newPassword)
        pumpUntil("o formulário ficar pronto") { viewModel.canSave }
        var changed = false

        viewModel.save(null) { changed = true }
        pumpUntil("a tentativa terminar") { !viewModel.saving }
        settle()

        assertFalse(changed)
        assertIs<VaultState.Locked>(vault.state.value)
        assertEquals(5, attempts())
        // A senha mestra continua a de antes: a troca não aconteceu.
        clock.elapsed += 30_000
        assertEquals(UnlockResult.Success(), runOnMainLooper { vault.unlock(master.toCharArray()) })
    }
}

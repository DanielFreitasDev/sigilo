package io.github.danielfreitasdev.sigilo.security

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.testing.FakeMonotonicClock
import io.github.danielfreitasdev.sigilo.testing.GatedArgon2id
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = TestScope()
    private val dispatcher = StandardTestDispatcher(scope.testScheduler)
    private val clock = FakeMonotonicClock()
    private var screenOn = true
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { folder.root.resolve("s.preferences_pb") })
    }
    private val vault by lazy {
        VaultRepository(
            VaultStorage(folder.root.toPath().resolve("cofre")),
            dispatcher,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1)
        )
    }
    private val locker by lazy { AutoLocker(vault, settings, scope.backgroundScope, clock) { screenOn } }

    private suspend fun openVault() {
        vault.create("senha mestra do teste".toCharArray())
        assertIs<VaultState.Unlocked>(vault.state.value)
    }

    @Test
    fun `tranca depois do tempo configurado em segundo plano`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)

        locker.onAppBackgrounded()
        advanceTimeBy(59_000)
        runCurrent()
        assertIs<VaultState.Unlocked>(vault.state.value)

        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `o conteudo fica coberto do instante em que o app sai da frente ate a volta dentro do prazo`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        assertFalse(locker.concealed.value)

        locker.onAppBackgrounded()
        assertTrue(locker.concealed.value)
        advanceTimeBy(30_000)
        clock.elapsed += 30_000
        assertTrue(locker.concealed.value)

        locker.onAppForegrounded()
        assertFalse(locker.concealed.value)
        assertIs<VaultState.Unlocked>(vault.state.value)
    }

    @Test
    fun `na volta depois do prazo o conteudo so e descoberto com o cofre ja trancado`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        locker.onAppBackgrounded()
        runCurrent()
        // O processo ficou congelado: o temporizador não andou, só o relógio que conta dormindo.
        clock.elapsed += 61_000
        val seen = mutableListOf<Pair<Boolean, Boolean>>()
        val watching = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            locker.concealed.collect { seen += it to (vault.state.value is VaultState.Unlocked) }
        }

        locker.onAppForegrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
        assertFalse(locker.concealed.value)
        // Em nenhum momento o conteúdo esteve descoberto com o cofre ainda aberto.
        assertTrue(seen.none { (concealed, open) -> !concealed && open }, seen.toString())
        watching.cancel()
    }

    @Test
    fun `volta antes de o prazo ser lido das preferencias mantem coberto ate decidir`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        // Sem deixar o temporizador começar: o prazo ainda não foi lido quando o app volta.
        locker.onAppBackgrounded()
        clock.elapsed += 61_000

        locker.onAppForegrounded()
        assertTrue(locker.concealed.value)
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
        assertFalse(locker.concealed.value)
    }

    @Test
    fun `sair de novo antes de o prazo ser lido mantem o conteudo coberto`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        // Sai, volta antes de o prazo ser lido e sai de novo: a leitura da primeira volta termina com
        // o app já fora da frente, e não pode descobrir o conteúdo.
        locker.onAppBackgrounded()
        clock.elapsed += 5_000
        locker.onAppForegrounded()
        locker.onAppBackgrounded()
        runCurrent()

        assertTrue(locker.concealed.value, "descobriu o conteúdo com o app fora da frente")
        assertIs<VaultState.Unlocked>(vault.state.value)

        // Na volta seguinte, depois do prazo, o conteúdo só é descoberto com o cofre já trancado.
        val seen = mutableListOf<Pair<Boolean, Boolean>>()
        val watcher = backgroundScope.launch(dispatcher) {
            locker.concealed.collect { seen += it to (vault.state.value is VaultState.Unlocked) }
        }
        runCurrent()
        clock.elapsed += 61_000
        locker.onAppForegrounded()
        runCurrent()
        watcher.cancel()

        assertEquals(VaultState.Locked, vault.state.value)
        assertTrue(seen.none { (concealed, open) -> !concealed && open }, "descoberto com o cofre aberto: $seen")
    }

    @Test
    fun `sem ter ido ao segundo plano a volta nao cobre nada`() = scope.runTest {
        openVault()

        locker.onAppForegrounded()

        assertFalse(locker.concealed.value)
        assertIs<VaultState.Unlocked>(vault.state.value)
    }

    @Test
    fun `voltar ao app antes do prazo cancela o bloqueio`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)

        locker.onAppBackgrounded()
        advanceTimeBy(30_000)
        clock.elapsed += 30_000
        locker.onAppForegrounded()
        advanceTimeBy(120_000)
        runCurrent()

        assertIs<VaultState.Unlocked>(vault.state.value)
    }

    @Test
    fun `com bloqueio imediato basta sair do app`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(0)

        locker.onAppBackgrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `apagar a tela tranca na hora mesmo com prazo longo`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(900)

        locker.onScreenOff()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `sair do app com a tela ja apagada tranca na hora sem esperar o aviso de tela apagada`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(900)
        screenOn = false

        locker.onAppBackgrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `voltar depois do prazo tranca mesmo que o temporizador nao tenha disparado`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        locker.onAppBackgrounded()
        runCurrent()

        // Sono profundo: o relógio monotônico andou 61 s; o do temporizador, não.
        clock.elapsed += 61_000
        locker.onAppForegrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `voltar antes do prazo pelo relogio monotonico mantem o cofre aberto`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)
        locker.onAppBackgrounded()
        runCurrent()

        clock.elapsed += 59_000
        locker.onAppForegrounded()
        runCurrent()

        assertIs<VaultState.Unlocked>(vault.state.value)
    }

    @Test
    fun `com bloqueio imediato tranca na volta mesmo se o temporizador nunca rodou`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(0)

        // O processo congelou logo depois de sair: o temporizador não chegou a ler o prazo.
        locker.onAppBackgrounded()
        locker.onAppForegrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `reinicializacao entre a saida e a volta conta como prazo vencido`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(900)
        locker.onAppBackgrounded()
        runCurrent()

        clock.boot += 1
        clock.elapsed = 5_000
        locker.onAppForegrounded()
        runCurrent()

        assertEquals(VaultState.Locked, vault.state.value)
    }

    @Test
    fun `pedido de trancar esperando uma operacao longa nao e cancelado pela ida ao segundo plano`() = scope.runTest {
        val argon2 = GatedArgon2id()
        val slowVault = VaultRepository(
            VaultStorage(folder.root.toPath().resolve("lento")),
            Dispatchers.IO,
            kdfParams = KdfParams(KdfParams.MIN_MEMORY_KIB, 1, 1),
            argon2 = argon2
        )
        val locker = AutoLocker(slowVault, settings, backgroundScope, clock) { screenOn }
        slowVault.create("senha mestra do teste".toCharArray())
        settings.setAutoLockSeconds(60)

        argon2.hold()
        val change = backgroundScope.async(Dispatchers.IO) {
            slowVault.changeMasterPassword("senha mestra do teste".toCharArray(), "outra senha mestra".toCharArray())
        }
        argon2.awaitHeld()

        // A ordem real ao apertar o botão de ligar: aviso de tela apagada e, logo depois, a saída.
        locker.onScreenOff()
        runCurrent()
        locker.onAppBackgrounded()
        runCurrent()
        locker.onAppForegrounded()
        runCurrent()
        assertIs<VaultState.Unlocked>(slowVault.state.value)

        argon2.release()
        assertTrue(change.await())
        runCurrent()

        assertEquals(VaultState.Locked, slowVault.state.value)
    }
}

package io.github.danielfreitasdev.sigilo.security

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
    private val locker by lazy { AutoLocker(vault, settings, scope.backgroundScope) }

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
    fun `voltar ao app antes do prazo cancela o bloqueio`() = scope.runTest {
        openVault()
        settings.setAutoLockSeconds(60)

        locker.onAppBackgrounded()
        advanceTimeBy(30_000)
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
}

package io.github.danielfreitasdev.sigilo.security

import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tranca o cofre quando o app fica em segundo plano além do tempo configurado, e na hora quando
 * a tela do aparelho apaga. Trancar zera a chave em memória, então o tempo de exposição de um
 * cofre aberto e esquecido é limitado.
 */
class AutoLocker(private val vault: VaultRepository, private val settings: SettingsRepository, private val scope: CoroutineScope) {
    private var pending: Job? = null

    fun onAppBackgrounded() {
        pending?.cancel()
        pending = scope.launch {
            delay(settings.current().autoLockSeconds * 1000L)
            vault.lock()
        }
    }

    fun onAppForegrounded() {
        pending?.cancel()
        pending = null
    }

    fun onScreenOff() {
        lockNow()
    }

    fun lockNow() {
        pending?.cancel()
        pending = scope.launch { vault.lock() }
    }
}

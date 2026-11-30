package io.github.danielfreitasdev.sigilo.security

import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tranca o cofre quando o app fica em segundo plano além do tempo configurado, e na hora quando
 * a tela do aparelho apaga. Trancar zera a chave em memória, então o tempo de exposição de um
 * cofre aberto e esquecido é limitado.
 *
 * O prazo é conferido de dois jeitos. O temporizador em memória é preciso enquanto o processo está
 * acordado, mas o relógio dele para no sono profundo do aparelho e some se o Android congelar ou
 * encerrar o processo. Por isso a volta ao primeiro plano também mede, pelo relógio monotônico
 * (que conta o tempo dormindo), quanto o app ficou fora, e tranca antes de qualquer tela voltar.
 *
 * [isScreenOn] diz se a tela está acesa agora (no app, `PowerManager.isInteractive`).
 */
class AutoLocker(
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val isScreenOn: () -> Boolean
) {
    /**
     * Só o temporizador do segundo plano. O pedido de trancar nunca fica aqui: se ele estiver
     * esperando uma operação longa do cofre, cancelá-lo deixaria o cofre aberto.
     */
    private var timer: Job? = null

    private var backgroundedAt: Moment? = null

    /** Prazo lido das preferências na última ida ao segundo plano; nulo enquanto não foi lido. */
    private var lockAfterMillis: Long? = null

    private val _concealed = MutableStateFlow(false)

    /**
     * O app saiu da frente e ainda não se decidiu se o cofre continua aberto. Enquanto for
     * verdadeiro, a interface cobre o conteúdo do cofre: assim, na volta, nenhum quadro com senhas
     * é desenhado (nem entregue aos leitores de tela) antes de a decisão de trancar valer.
     */
    val concealed: StateFlow<Boolean> = _concealed.asStateFlow()

    fun onAppBackgrounded() {
        _concealed.value = true
        backgroundedAt = Moment(clock.elapsedMillis(), clock.bootCount())
        lockAfterMillis = null
        timer?.cancel()
        // Apertar o botão de ligar com o app aberto: a tela já apagou quando o processo sai do
        // primeiro plano. Tranca aqui, sem depender do aviso de tela apagada, que o Android 14+
        // pode atrasar para processos congelados.
        if (!isScreenOn()) {
            timer = null
            lockNow()
            return
        }
        timer = scope.launch {
            val millis = settings.current().autoLockSeconds * 1000L
            lockAfterMillis = millis
            delay(millis)
            lockNow()
        }
    }

    fun onAppForegrounded() {
        timer?.cancel()
        timer = null
        val since = backgroundedAt
        if (since == null) {
            _concealed.value = false
            return
        }
        backgroundedAt = null
        val millis = lockAfterMillis
        if (millis != null) {
            // Caminho comum: decide na hora, ainda dentro do onStart, antes de a tela ser desenhada.
            if (since.expired(millis)) lockNow() else _concealed.value = false
        } else {
            // A volta chegou antes de o prazo ser lido das preferências: o conteúdo fica coberto até
            // a leitura terminar.
            scope.launch {
                if (since.expired(settings.current().autoLockSeconds * 1000L)) vault.lock()
                // O app pode ter saído da frente de novo enquanto as preferências eram lidas: nesse
                // caso o conteúdo continua coberto, e quem decide é a próxima volta.
                if (backgroundedAt == null) _concealed.value = false
            }
        }
    }

    fun onScreenOff() {
        lockNow()
    }

    /** Tranca assim que a operação em andamento no cofre terminar. Nenhum evento cancela isso. */
    fun lockNow() {
        scope.launch {
            vault.lock()
            // Trancado: quem cobre o conteúdo agora é a tela de desbloqueio.
            _concealed.value = false
        }
    }

    private inner class Moment(val elapsedMillis: Long, val bootCount: Int) {
        /** Numa reinicialização o relógio recomeça do zero e não dá para medir: conta como vencido. */
        fun expired(lockAfterMillis: Long): Boolean {
            val now = clock.elapsedMillis()
            if (clock.bootCount() != bootCount || now < elapsedMillis) return true
            return now - elapsedMillis >= lockAfterMillis
        }
    }
}

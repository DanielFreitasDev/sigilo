package io.github.danielfreitasdev.sigilo.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.edit
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copia segredos para a área de transferência com dois cuidados: marca o conteúdo como sensível
 * (o Android não mostra a senha na prévia nem a sugere no teclado) e apaga depois de alguns
 * segundos, para a senha não ficar lá esperando o próximo app colar.
 *
 * O Android encerra o processo com frequência quando o dono troca de app para colar a senha. Por
 * isso a limpeza tem três caminhos: o temporizador em memória (o preciso), a conferência ao abrir o
 * processo e ao voltar ao primeiro plano ([clearIfOverdue]) e um alarme do sistema de reserva
 * ([ClipboardClearReceiver]). O prazo pendente fica em disco; o conteúdo copiado, nunca.
 */
class SecureClipboard(context: Context, private val scope: CoroutineScope, private val clock: MonotonicClock) {
    private val appContext = context.applicationContext
    private var timer: Job? = null

    /**
     * Em aparelho Samsung o sistema guarda tudo o que é copiado num histórico à parte, o que aparece
     * no teclado, sem prazo para sumir. A limpeza daqui só alcança a cópia atual: `clearPrimaryClip()`
     * não mexe nesse histórico, e o Android não dá a um app comum como apagar um item dele. Onde isto
     * é verdadeiro, quem copia avisa o dono em vez de prometer só a limpeza.
     */
    val historyOutlivesClear: Boolean
        get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    fun copy(label: String, secret: String, clearAfterSeconds: Int) {
        val delayMillis = clearAfterSeconds * 1000L
        val pending = PendingClear(
            clipId = UUID.randomUUID().toString(),
            deadlineElapsed = clock.elapsedMillis() + delayMillis,
            bootCount = clock.bootCount()
        )
        val clip = ClipData.newPlainText(label, secret).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(EXTRA_IS_SENSITIVE, true)
                putString(EXTRA_CLIP_ID, pending.clipId)
            }
        }
        appContext.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        save(appContext, pending)
        startTimer(delayMillis)
    }

    /**
     * Limpa na hora a limpeza pendente que já venceu (ou que é de outra inicialização do aparelho);
     * se ainda não venceu, volta a contar o que falta. Chamado ao abrir o processo e a cada volta
     * ao primeiro plano.
     */
    fun clearIfOverdue() {
        val pending = load(appContext) ?: return
        val remaining = pending.remainingMillis(clock)
        if (remaining > 0) {
            startTimer(remaining)
        } else {
            timer?.cancel()
            timer = null
            clear(appContext)
        }
    }

    private fun startTimer(delayMillis: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(delayMillis)
            clear(appContext)
        }
    }

    /** Limpeza registrada em disco. [clipId] identifica a nossa cópia; não é segredo. */
    private class PendingClear(val clipId: String, val deadlineElapsed: Long, val bootCount: Int) {
        fun remainingMillis(clock: MonotonicClock): Long {
            // Outra inicialização: o relógio recomeçou do zero e não há como medir o que passou.
            if (clock.bootCount() != bootCount) return 0
            return deadlineElapsed - clock.elapsedMillis()
        }
    }

    internal companion object {
        /** Valor de ClipDescription.EXTRA_IS_SENSITIVE; a constante só existe a partir da API 33. */
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        const val EXTRA_CLIP_ID = "io.github.danielfreitasdev.sigilo.extra.CLIP_ID"
        const val PREFERENCES = "secure_clipboard"
        private const val KEY_CLIP_ID = "clip_id"
        private const val KEY_DEADLINE = "deadline_elapsed"
        private const val KEY_BOOT = "boot_count"

        /** Caminho do alarme de reserva: limpa se a limpeza pendente já venceu. */
        fun clearIfOverdue(context: Context, clock: MonotonicClock) {
            val pending = load(context) ?: return
            if (pending.remainingMillis(clock) <= 0) clear(context)
        }

        /**
         * Com o app em primeiro plano dá para ler a descrição do clip: se o dono já copiou outra
         * coisa (em outro app), ela fica. Sem foco o Android devolve nulo e não há como conferir;
         * então limpa de qualquer forma.
         */
        private fun clear(context: Context) {
            val pending = load(context)
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            val description = clipboard.primaryClipDescription
            val ours = description == null || description.extras?.getString(EXTRA_CLIP_ID) == pending?.clipId
            if (pending != null && ours) clipboard.clearPrimaryClip()
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { clear() }
            context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context))
        }

        private fun save(context: Context, pending: PendingClear) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
                putString(KEY_CLIP_ID, pending.clipId)
                putLong(KEY_DEADLINE, pending.deadlineElapsed)
                putInt(KEY_BOOT, pending.bootCount)
            }
            // Reserva para o processo morto e o dono longe do app. Alarme inexato (dispensa a
            // permissão de alarme exato) que dispara mesmo no modo soneca; o mesmo PendingIntent
            // substitui o alarme da cópia anterior.
            context.getSystemService(AlarmManager::class.java)
                ?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, pending.deadlineElapsed, alarmIntent(context))
        }

        private fun load(context: Context): PendingClear? {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val clipId = preferences.getString(KEY_CLIP_ID, null) ?: return null
            return PendingClear(clipId, preferences.getLong(KEY_DEADLINE, 0), preferences.getInt(KEY_BOOT, 0))
        }

        private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ClipboardClearReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

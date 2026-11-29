package io.github.danielfreitasdev.sigilo.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.danielfreitasdev.sigilo.data.AndroidMonotonicClock

/**
 * Recebe o alarme de reserva da [SecureClipboard]: limpa a área de transferência quando o processo
 * morreu antes do prazo e o dono não voltou ao app. Não exportado: só o próprio app o aciona.
 */
class ClipboardClearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SecureClipboard.clearIfOverdue(context.applicationContext, AndroidMonotonicClock(context.applicationContext))
    }
}

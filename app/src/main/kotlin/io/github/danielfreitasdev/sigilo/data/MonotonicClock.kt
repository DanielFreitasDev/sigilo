package io.github.danielfreitasdev.sigilo.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Relógio que só anda para a frente e que o usuário não consegue acertar: o tempo desde que o
 * aparelho ligou. Serve para medir a espera imposta depois de senhas erradas, que não pode ser
 * encurtada adiantando a hora nas configurações do Android.
 */
interface MonotonicClock {
    fun elapsedMillis(): Long

    /** Muda a cada reinicialização; com ela dá para saber que [elapsedMillis] recomeçou do zero. */
    fun bootCount(): Int
}

class AndroidMonotonicClock(private val context: Context) : MonotonicClock {
    override fun elapsedMillis(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}

package io.github.danielfreitasdev.sigilo

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.launch

class SigiloApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scope.launch { container.vault.initialize() }
        // Uma limpeza da área de transferência pode ter ficado pendente quando o processo morreu.
        container.clipboard.clearIfOverdue()
        watchForAutoLock()
    }

    private fun watchForAutoLock() {
        val locker = container.autoLocker
        // "Processo" em primeiro ou segundo plano, e não uma Activity: trocar de tela não conta.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    locker.onAppForegrounded()
                    container.clipboard.clearIfOverdue()
                }

                override fun onStop(owner: LifecycleOwner) = locker.onAppBackgrounded()
            }
        )
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = locker.onScreenOff()
        }
        // Pela camada de compatibilidade: a marca "não exportado" só existe a partir do Android 13.
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}

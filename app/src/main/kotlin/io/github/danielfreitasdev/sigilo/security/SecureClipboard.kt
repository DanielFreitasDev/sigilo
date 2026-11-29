package io.github.danielfreitasdev.sigilo.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copia segredos para a área de transferência com dois cuidados: marca o conteúdo como sensível
 * (o Android não mostra a senha na prévia nem a sugere no teclado) e apaga depois de alguns
 * segundos, para a senha não ficar lá esperando o próximo app colar.
 */
class SecureClipboard(context: Context, private val scope: CoroutineScope) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private var clearing: Job? = null

    fun copy(label: String, secret: String, clearAfterSeconds: Int) {
        val clip = ClipData.newPlainText(label, secret).apply {
            description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        }
        clipboard.setPrimaryClip(clip)
        clearing?.cancel()
        clearing = scope.launch {
            delay(clearAfterSeconds * 1000L)
            // Com o app em segundo plano o Android não deixa ler a área de transferência para
            // conferir se a senha ainda está lá; então limpa de qualquer forma.
            clipboard.clearPrimaryClip()
        }
    }

    private companion object {
        /** Valor de ClipDescription.EXTRA_IS_SENSITIVE; a constante só existe a partir da API 33. */
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}

package io.github.danielfreitasdev.sigilo.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import io.github.danielfreitasdev.sigilo.AppNotice
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Grava o backup cifrado no lugar que o usuário escolher.
 *
 * Vive no nível do app, e não de uma tela, porque a escolha da pasta acontece numa tela do
 * próprio Android: enquanto isso o cofre pode trancar e as telas do Sigilo são desmontadas. Os
 * bytes (já cifrados) esperam aqui, e o resultado da gravação vira um aviso que aparece quando o
 * usuário estiver de volta. Um backup de 0 bytes que parecesse válido seria a pior falha possível.
 */
class BackupExport(private val context: Context, private val scope: CoroutineScope, private val notices: MutableStateFlow<AppNotice?>) {
    private var pending: ByteArray? = null

    /** Recebe o backup já cifrado, antes de o seletor de arquivos abrir. */
    fun prepare(backup: ByteArray) {
        pending = backup
    }

    /** @param destination o documento criado pelo seletor, ou `null` se o usuário desistiu. */
    fun onDestinationChosen(destination: Uri?) {
        val backup = pending
        pending = null
        if (destination == null) return
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val written = backup != null && write(destination, backup)
                // O seletor já criou o arquivo; se não deu para preenchê-lo, ele não pode ficar lá vazio.
                if (!written) discard(destination)
                written
            }
            notices.value = if (saved) AppNotice.BACKUP_SAVED else AppNotice.BACKUP_FAILED
        }
    }

    private fun write(destination: Uri, backup: ByteArray): Boolean = try {
        context.contentResolver.openOutputStream(destination)?.use { it.write(backup) } != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun discard(destination: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, destination)
        } catch (_: FileNotFoundException) {
            // Já não existe: é o resultado desejado.
        } catch (_: SecurityException) {
            // Sem permissão para apagar; o aviso de falha ao usuário é o que resta.
        } catch (_: UnsupportedOperationException) {
            // O provedor de arquivos não permite apagar; idem.
        } catch (_: IllegalArgumentException) {
            // O destino não é um documento que este app possa apagar; idem.
        }
    }
}

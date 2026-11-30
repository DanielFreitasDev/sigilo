package io.github.danielfreitasdev.sigilo.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/**
 * O que o backup usa da Storage Access Framework (os documentos que o usuário escolhe no seletor
 * do sistema). Fica atrás deste contrato para os testes simularem provedores que gravam errado, não
 * deixam reler ou perderam a permissão, coisas que um arquivo local nunca faz.
 *
 * As operações de leitura e gravação lançam como o `ContentResolver`: `IOException` (inclusive
 * `FileNotFoundException`), `SecurityException`, `IllegalArgumentException` ou
 * `UnsupportedOperationException`. Quem decide o que cada falha significa é o [BackupManager].
 * Um provedor com defeito pode lançar ainda outras (`IllegalStateException` e
 * `NullPointerException` atravessam o Binder com o mesmo tipo); o [BackupManager] trata qualquer
 * uma como falha.
 */
interface BackupDocuments {
    /** @param mode "wt" (gravar truncando) ou "w". `null` se o provedor não abriu. */
    fun openOutput(uri: Uri, mode: String): OutputStream?

    fun openInput(uri: Uri): InputStream?

    /** Apaga o documento. Não lança: se não deu, devolve `false`. */
    fun delete(uri: Uri): Boolean

    /** Nome que o provedor mostra para o documento, ou `null` se ele não informar. Não lança. */
    fun displayName(uri: Uri): String?

    /** Guarda a permissão de leitura e escrita para além desta execução do app. */
    fun takePersistentAccess(uri: Uri)

    /** Devolve a permissão guardada. Não lança se ela já não existir. */
    fun releasePersistentAccess(uri: Uri)

    /** O app ainda tem a permissão guardada de gravar em [uri]? Não lança. */
    fun hasPersistentAccess(uri: Uri): Boolean
}

class ContentResolverDocuments(context: Context) : BackupDocuments {
    private val resolver: ContentResolver = context.contentResolver

    override fun openOutput(uri: Uri, mode: String): OutputStream? = resolver.openOutputStream(uri, mode)

    override fun openInput(uri: Uri): InputStream? = resolver.openInputStream(uri)

    override fun delete(uri: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (_: FileNotFoundException) {
        // Já não existe: é o resultado desejado.
        true
    } catch (_: RuntimeException) {
        // Sem permissão, provedor que não permite apagar, documento que este app não pode apagar,
        // ou o que mais um provedor alheio lançar.
        false
    }

    override fun displayName(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
    } catch (_: RuntimeException) {
        // O nome é só para mostrar: a falha de um provedor alheio (inclusive um cursor com defeito,
        // que lança SQLiteException ou IllegalStateException) não pode derrubar quem pergunta.
        null
    }

    override fun takePersistentAccess(uri: Uri) = resolver.takePersistableUriPermission(uri, READ_WRITE)

    override fun releasePersistentAccess(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, READ_WRITE)
        } catch (_: RuntimeException) {
            // Não havia permissão guardada (o usuário já a revogou, por exemplo): nada a devolver.
        }
    }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }

    override fun hasPersistentAccess(uri: Uri): Boolean = try {
        resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    } catch (_: RuntimeException) {
        false
    }
}

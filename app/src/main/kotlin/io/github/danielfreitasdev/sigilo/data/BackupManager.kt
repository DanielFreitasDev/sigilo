package io.github.danielfreitasdev.sigilo.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Situação do backup, para as telas. Vale com o cofre trancado ou aberto. */
data class BackupStatus(
    val hasVault: Boolean = false,
    /** Epoch em milissegundos do último backup conferido, manual ou automático; `null` = nunca. */
    val lastBackupAt: Long? = null,
    /** O cofre em disco mudou desde o último backup conferido (ou há cofre e nunca houve backup). */
    val pendingChanges: Boolean = false,
    /** Nome do documento que recebe o backup automático; `null` = automático desligado. */
    val autoDestination: String? = null,
    /** A última tentativa do backup automático falhou: a cópia lá está desatualizada. */
    val autoFailed: Boolean = false
)

/**
 * Backup do cofre: exportação manual, backup automático e envio para outro aparelho.
 *
 * O backup é o próprio `vault.sgl`, que só abre com a senha mestra; por isso pode ir para qualquer
 * lugar. O app continua sem rede: o backup automático grava num documento que o usuário escolheu
 * uma vez pelo seletor do sistema (Storage Access Framework). Se esse documento estiver numa pasta
 * do Google Drive ou do Nextcloud, quem sincroniza é o app do provedor.
 *
 * Vive no nível do app, e não de uma tela: o seletor de arquivos é uma tela do Android, durante a
 * qual o cofre pode trancar e as telas do Sigilo são desmontadas. Os resultados viram [AppNotice].
 *
 * Toda gravação é conferida (o documento é relido e comparado byte a byte), porque um backup pela
 * metade que pareça bom é a pior falha possível num cofre sem recuperação de senha. Só uma gravação
 * conferida conta como backup.
 */
class BackupManager(
    private val context: Context,
    private val vault: VaultRepository,
    private val settings: SettingsRepository,
    private val documents: BackupDocuments,
    private val scope: CoroutineScope,
    private val notices: MutableStateFlow<AppNotice?>,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Espera depois de uma alteração antes do backup automático, para juntar alterações em sequência. */
    private val autoDelay: Duration = DEFAULT_AUTO_DELAY,
    /** Quanto esperar pelo app dono do destino antes de dar a gravação por perdida. */
    private val writeTimeout: Duration = DEFAULT_WRITE_TIMEOUT
) {
    /** Uma gravação de cada vez, manual ou automática: as preferências do backup não podem se cruzar. */
    private val writeLock = Mutex()

    /** Gravações que estouraram o limite e continuam presas no provedor, por destino. Sob [writeLock]. */
    private val stuckWrites = mutableMapOf<Uri, Job>()
    private val shareLock = Mutex()

    /** Impressão digital da cópia em `cacheDir` para compartilhar; `null` = nenhuma. Sob [shareLock]. */
    private var sharedFingerprint: String? = null

    /** SHA-256 do `vault.sgl` em disco; `null` = não há cofre (ou ainda não foi lido). */
    private val storedFingerprint = MutableStateFlow<String?>(null)

    /** Pedido de backup automático. Conflado: vários pedidos seguidos viram uma gravação só. */
    private val autoRequests = Channel<Unit>(Channel.CONFLATED)

    val status: StateFlow<BackupStatus> =
        combine(settings.backup, storedFingerprint) { preferences, stored ->
            BackupStatus(
                hasVault = stored != null,
                lastBackupAt = preferences.lastBackupAt,
                pendingChanges = stored != null && stored != preferences.fingerprint,
                autoDestination = preferences.autoUri?.let { preferences.autoName ?: it },
                autoFailed = preferences.autoUri != null && preferences.autoFailed
            )
        }.stateIn(scope, SharingStarted.Eagerly, BackupStatus())

    init {
        scope.launch { watchVaultFile() }
        scope.launch { runAutoBackups() }
    }

    /**
     * Nome sugerido ao seletor de arquivos para um backup novo, com a data e a hora. A hora evita
     * a colisão de duas cópias feitas no mesmo dia: o seletor do Android a resolveria pondo " (1)"
     * depois da extensão, e o arquivo deixaria de terminar em ".sgl".
     */
    fun suggestedFileName(): String = context.getString(R.string.backup_file_name, FILE_STAMP.format(LocalDateTime.now(clock)))

    /**
     * Exportação manual para o documento que o seletor `CreateDocument` acabou de criar. Lê o cofre
     * em disco neste momento, grava, confere e publica [AppNotice.BACKUP_SAVED] ou
     * [AppNotice.BACKUP_FAILED]. Se não deu certo, o documento recém-criado é apagado.
     *
     * @param destination o documento criado, ou `null` se o usuário desistiu (nada acontece).
     */
    fun exportTo(destination: Uri?): Job? {
        if (destination == null) return null
        return scope.launch {
            val saved = writeLock.withLock {
                val bytes = vault.storedFile()
                if (bytes != null && writeVerified(destination, bytes)) {
                    settings.recordBackup(fingerprint(bytes), clock.millis())
                    true
                } else {
                    withContext(ioDispatcher) { documents.delete(destination) }
                    false
                }
            }
            notices.value = if (saved) AppNotice.BACKUP_SAVED else AppNotice.BACKUP_FAILED
        }
    }

    /**
     * Liga o backup automático no documento escolhido: guarda a permissão de leitura e escrita para
     * as próximas execuções e já faz o primeiro backup. Só fica ligado se esse primeiro backup for
     * conferido; senão, nada muda (se já havia um destino, ele continua valendo). Publica
     * [AppNotice.AUTO_BACKUP_ENABLED] ou [AppNotice.AUTO_BACKUP_SETUP_FAILED].
     *
     * @param destination o documento escolhido, ou `null` se o usuário desistiu (nada acontece).
     */
    fun enableAutoBackup(destination: Uri?): Job? {
        if (destination == null) return null
        return scope.launch {
            val enabled = writeLock.withLock { enable(destination) }
            notices.value = if (enabled) AppNotice.AUTO_BACKUP_ENABLED else AppNotice.AUTO_BACKUP_SETUP_FAILED
        }
    }

    /** Desliga o backup automático e devolve a permissão. O arquivo do usuário fica onde está. */
    fun disableAutoBackup(): Job = scope.launch {
        writeLock.withLock {
            settings.backup.first().autoUri?.let { releaseAccess(it.toUri()) }
            settings.disableAutoBackup()
        }
    }

    /** Pede uma nova tentativa do backup automático (ex.: depois de uma falha). */
    fun retryAutoBackup() {
        autoRequests.trySend(Unit)
    }

    /**
     * Intent para mandar o arquivo cifrado a outro aparelho ou app (`ACTION_SEND`). O receptor só
     * ganha permissão de leitura, e só por este intent. Compartilhar NÃO conta como backup: não há
     * como saber se o arquivo chegou. A tela deve abri-lo com `Intent.createChooser`.
     *
     * @return `null` se não há cofre.
     */
    suspend fun shareIntent(): Intent? = shareLock.withLock {
        val bytes = vault.storedFile() ?: return null
        withContext(ioDispatcher) {
            val folder = shareFolder()
            folder.deleteRecursively()
            folder.mkdirs()
            val file = File(folder, suggestedFileName())
            file.writeBytes(bytes)
            sharedFingerprint = fingerprint(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}$SHARE_AUTHORITY_SUFFIX", file)
            Intent(Intent.ACTION_SEND).apply {
                type = BACKUP_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, uri)
                // O ClipData leva a permissão junto quando a tela embrulha o intent num seletor.
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /**
     * Acompanha o arquivo do cofre: a cada gravação (ou quando o cofre deixa de existir), recalcula
     * a impressão digital e pede o backup automático. A primeira passada, na abertura do app, retoma
     * a pendência de uma falha anterior ou de um processo que morreu antes do atraso.
     */
    private suspend fun watchVaultFile() {
        combine(vault.revision, vault.state.map { it == VaultState.Missing }.distinctUntilChanged()) { revision, _ -> revision }
            .collect {
                val current = vault.storedFile()?.let(::fingerprint)
                storedFingerprint.value = current
                // Cópias para compartilhar ficam velhas quando o cofre muda: depois de uma troca de
                // senha mestra, uma delas ainda abriria com a senha antiga. A cópia do cofre atual
                // fica, porque o app que a recebeu pode ainda estar lendo.
                shareLock.withLock {
                    if (sharedFingerprint != current) {
                        withContext(ioDispatcher) { shareFolder().deleteRecursively() }
                        sharedFingerprint = null
                    }
                }
                autoRequests.trySend(Unit)
            }
    }

    private suspend fun runAutoBackups() {
        while (true) {
            autoRequests.receive()
            // Só grava depois de [autoDelay] sem nenhum pedido novo; a gravação lê o cofre na hora,
            // então o conteúdo mais recente sempre vence.
            do {
                delay(autoDelay)
            } while (autoRequests.tryReceive().isSuccess)
            backUpToAutoDestination()
        }
    }

    private suspend fun backUpToAutoDestination() {
        writeLock.withLock {
            val preferences = settings.backup.first()
            val destination = preferences.autoUri?.toUri() ?: return
            val bytes = vault.storedFile() ?: return
            val current = fingerprint(bytes)
            if (current == preferences.autoFingerprint && !preferences.autoFailed) return
            // Falha não apaga nem trunca nada: o que está no destino pode ser o último backup bom.
            if (writeVerified(destination, bytes)) {
                settings.recordAutoBackup(current, clock.millis())
            } else {
                settings.recordAutoBackupFailure()
                // Um aviso por falha nova; enquanto continuar falhando, o estado já diz isso.
                if (!preferences.autoFailed) notices.value = AppNotice.AUTO_BACKUP_FAILED
            }
        }
    }

    private suspend fun enable(destination: Uri): Boolean {
        val bytes = vault.storedFile() ?: return false
        val previous = settings.backup.first().autoUri
        val sameDestination = previous == destination.toString()
        val granted = withContext(ioDispatcher) {
            try {
                documents.takePersistentAccess(destination)
                true
            } catch (_: SecurityException) {
                // O provedor não oferece permissão persistente: o app perderia o acesso ao reiniciar.
                false
            }
        }
        if (!granted) return false
        if (!writeVerified(destination, bytes)) {
            if (!sameDestination) releaseAccess(destination)
            return false
        }
        if (previous != null && !sameDestination) releaseAccess(previous.toUri())
        val name = withContext(ioDispatcher) { documents.displayName(destination) } ?: destination.lastPathSegment ?: destination.toString()
        settings.enableAutoBackup(destination.toString(), name, fingerprint(bytes), clock.millis())
        return true
    }

    /**
     * Grava [bytes] em [destination] e confere relendo. Releitura impossível (o provedor não deixa
     * ler de volta) conta como gravado: limitação do provedor não pode virar alarme falso.
     *
     * A gravação passa pelo app dono do destino, que pode travar (a nuvem sem resposta, por
     * exemplo). Uma chamada dessas não aceita interrupção, então não há como cancelá-la: passado o
     * limite, ela é abandonada na thread em que está e a tentativa conta como falha. Enquanto
     * continuar presa, nada mais é gravado naquele destino: quando destravasse, ela poria um
     * conteúdo antigo por cima do mais novo sem ninguém perceber.
     */
    private suspend fun writeVerified(destination: Uri, bytes: ByteArray): Boolean {
        if (stuckWrites[destination]?.isActive == true) return false
        val attempt = scope.async(ioDispatcher) { write(destination, bytes) && readsBackAs(destination, bytes) }
        val verified = withTimeoutOrNull(writeTimeout) { attempt.await() }
        if (verified == null) stuckWrites[destination] = attempt else stuckWrites.remove(destination)
        return verified ?: false
    }

    private fun write(destination: Uri, bytes: ByteArray): Boolean = try {
        val stream = openTruncating(destination)
        stream?.use { it.write(bytes) }
        stream != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        // Permissão revogada pelo usuário ou pelo provedor.
        false
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: UnsupportedOperationException) {
        false
    }

    /**
     * "wt" pede para truncar. Há provedores que recusam o modo; aí vale "w", que pode não truncar:
     * se sobrar o final de um conteúdo antigo, a releitura acusa.
     */
    private fun openTruncating(destination: Uri): OutputStream? = try {
        documents.openOutput(destination, "wt")
    } catch (_: IllegalArgumentException) {
        documents.openOutput(destination, "w")
    } catch (_: UnsupportedOperationException) {
        documents.openOutput(destination, "w")
    } catch (_: FileNotFoundException) {
        documents.openOutput(destination, "w")
    }

    /** Lê só um byte além do esperado: o bastante para notar um documento maior do que devia. */
    private fun readsBackAs(destination: Uri, bytes: ByteArray): Boolean = try {
        val read = documents.openInput(destination)?.use { readAtMost(it, limit = bytes.size + 1) }
        read == null || read.contentEquals(bytes)
    } catch (_: FileNotFoundException) {
        // O documento não existe: não é o provedor que não deixa reler, é que nada ficou gravado.
        false
    } catch (_: IOException) {
        true
    } catch (_: SecurityException) {
        true
    } catch (_: IllegalArgumentException) {
        true
    } catch (_: UnsupportedOperationException) {
        true
    }

    private fun releaseAccess(uri: Uri) {
        documents.releasePersistentAccess(uri)
    }

    private fun shareFolder() = File(context.cacheDir, SHARE_FOLDER)

    companion object {
        val DEFAULT_AUTO_DELAY: Duration = 2.seconds

        /** Bem acima do que qualquer gravação legítima de um arquivo de poucos kilobytes leva. */
        val DEFAULT_WRITE_TIMEOUT: Duration = 90.seconds
        const val BACKUP_MIME_TYPE = "application/octet-stream"

        /** Igual ao `android:authorities` do provider no manifesto, depois do applicationId. */
        private const val SHARE_AUTHORITY_SUFFIX = ".backup"

        /** Igual ao `path` de `res/xml/backup_share_paths.xml`. */
        private const val SHARE_FOLDER = "share"

        private const val HEX = "0123456789abcdef"
        private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

        /** SHA-256 em hexadecimal. É do arquivo já cifrado: não revela nada do conteúdo. */
        fun fingerprint(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return buildString(digest.size * 2) {
                for (byte in digest) {
                    append(HEX[(byte.toInt() shr 4) and 0x0F])
                    append(HEX[byte.toInt() and 0x0F])
                }
            }
        }

        private fun readAtMost(input: InputStream, limit: Int): ByteArray {
            // Sem InputStream.readNBytes: só existe a partir do Android 13 e o minSdk é 31.
            val collected = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (collected.size() < limit) {
                val read = input.read(buffer, 0, minOf(buffer.size, limit - collected.size()))
                if (read < 0) break
                collected.write(buffer, 0, read)
            }
            return collected.toByteArray()
        }
    }
}

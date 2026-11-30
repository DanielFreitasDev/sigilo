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
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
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
 *
 * O destino pertence a outro app, que pode lançar qualquer exceção, travar ou mentir. Toda chamada a
 * ele passa por [withProvider]: com limite de tempo, e qualquer erro vira falha registrada e
 * avisada, nunca uma queda do app nem um backup automático que para em silêncio.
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
    /** Quanto esperar pelo app dono do destino, em cada chamada, antes de dá-la por perdida. */
    private val writeTimeout: Duration = DEFAULT_WRITE_TIMEOUT
) {
    /** Uma gravação de cada vez, manual ou automática: as preferências do backup não podem se cruzar. */
    private val writeLock = Mutex()

    /** Chamadas que estouraram o limite e continuam presas no provedor, por destino. Sob [writeLock]. */
    private val stuckCalls = mutableMapOf<Uri, Job>()

    /**
     * O próximo backup automático relê o destino mesmo sem mudança no cofre: o arquivo pode ter sido
     * apagado ou trocado por fora. Vale na abertura do app (por isso começa ligado) e em "Tentar de
     * novo".
     */
    private val checkDestination = AtomicBoolean(true)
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
     * [AppNotice.BACKUP_FAILED]. Se não deu certo, o documento é apagado quando esta exportação o
     * estragou ou quando ele já estava vazio; um documento com conteúdo anterior fica.
     *
     * @param destination o documento criado, ou `null` se o usuário desistiu (nada acontece).
     */
    fun exportTo(destination: Uri?): Job? {
        if (destination == null) return null
        return scope.launch {
            val saved = writeLock.withLock { orNull { export(destination) } ?: false }
            notices.value = if (saved) AppNotice.BACKUP_SAVED else AppNotice.BACKUP_FAILED
        }
    }

    private suspend fun export(destination: Uri): Boolean {
        // O seletor pode devolver um documento que já existia (o usuário escolheu "substituir" um
        // backup antigo). Saber antes se ele estava vazio decide o que se pode apagar se falhar.
        val wasEmpty = withProvider(destination) { isEmpty(destination) }
        val bytes = vault.storedFile()
        val outcome = if (bytes == null) WriteOutcome.UNTOUCHED else writeVerified(destination, bytes)
        if (bytes != null && outcome == WriteOutcome.VERIFIED) {
            settings.recordBackup(fingerprint(bytes), clock.millis())
            return true
        }
        // Apaga só o que esta exportação estragou, ou o documento vazio que o seletor criou: um
        // arquivo de 0 byte com nome de backup enganaria o usuário. Se não dá para saber o que havia,
        // ou se a chamada ficou presa, não apaga: o aviso de falha basta.
        if (outcome == WriteOutcome.DAMAGED || (outcome == WriteOutcome.UNTOUCHED && wasEmpty == true)) {
            withProvider(destination) { documents.delete(destination) }
        }
        return false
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
            val enabled = writeLock.withLock { orNull { enable(destination) } ?: false }
            notices.value = if (enabled) AppNotice.AUTO_BACKUP_ENABLED else AppNotice.AUTO_BACKUP_SETUP_FAILED
        }
    }

    /** Desliga o backup automático e devolve a permissão. O arquivo do usuário fica onde está. */
    fun disableAutoBackup(): Job = scope.launch {
        writeLock.withLock {
            orNull {
                settings.backup.first().autoUri?.let { releaseAccess(it.toUri()) }
                settings.disableAutoBackup()
            }
        }
    }

    /** Pede uma nova tentativa do backup automático (ex.: depois de uma falha), relendo o destino. */
    fun retryAutoBackup() {
        checkDestination.set(true)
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
                // Um erro ao ler o cofre não pode encerrar a vigia: a próxima gravação lê de novo.
                orNull {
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
            // Este laço não pode morrer: sem ele nenhuma alteração seguinte chegaria ao destino, e a
            // tela inicial não avisa nada enquanto o automático está ligado. Erros do provedor já
            // viram falha lá dentro; isto cobre o resto (preferências ou cofre ilegíveis).
            if (orNull { backUpToAutoDestination() } == null) {
                orNull { settings.recordAutoBackupFailure() }
                notices.value = AppNotice.AUTO_BACKUP_FAILED
            }
        }
    }

    private suspend fun backUpToAutoDestination() {
        writeLock.withLock {
            val check = checkDestination.getAndSet(false)
            val preferences = settings.backup.first()
            val destination = preferences.autoUri?.toUri() ?: return
            val bytes = vault.storedFile() ?: return
            val current = fingerprint(bytes)
            if (current == preferences.autoFingerprint && !preferences.autoFailed) {
                // O destino já recebeu este cofre. Na abertura do app e em "Tentar de novo" ele é
                // relido assim mesmo, porque pode ter sido apagado ou trocado por fora. Relê em vez
                // de só olhar o tamanho: o arquivo tem poucos kilobytes, e tamanho igual não prova o
                // conteúdo. Só regrava quando a releitura mostra que o arquivo sumiu, mudou ou ficou
                // fora do alcance do app (permissão perdida). Sem conseguir reler por um motivo
                // passageiro (sem rede, provedor lento), nada muda: regravar às cegas poria em risco
                // um backup que pode estar bom, e avisar falha a cada abertura sem rede ensinaria o
                // dono a ignorar o aviso.
                if (!check) return
                if (withProvider(destination) { reread(destination, bytes) } != Reread.DIFFERENT) return
            }
            // A gravação substitui o arquivo no lugar, sem versão anterior: se falhar no meio, o
            // destino pode ficar com um arquivo incompleto até a próxima tentativa. Por isso a falha
            // fica registrada e a tela inicial avisa. Só uma recusa antes de abrir não toca nele.
            if (writeVerified(destination, bytes) == WriteOutcome.VERIFIED) {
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
        // Sem permissão persistente (o provedor não a oferece, por exemplo), o app perderia o acesso
        // ao reiniciar. Quem responde aqui é o sistema, não o provedor: não precisa de limite.
        val granted = withContext(ioDispatcher) { orNull { documents.takePersistentAccess(destination) } } != null
        if (!granted) return false
        if (writeVerified(destination, bytes) != WriteOutcome.VERIFIED) {
            if (!sameDestination) releaseAccess(destination)
            return false
        }
        if (previous != null && !sameDestination) releaseAccess(previous.toUri())
        val name = withProvider(destination) { documents.displayName(destination) } ?: destination.lastPathSegment ?: destination.toString()
        settings.enableAutoBackup(destination.toString(), name, fingerprint(bytes), clock.millis())
        return true
    }

    /**
     * Chama o app dono de [destination] com limite de tempo. `null` se a chamada falhou (qualquer
     * exceção), estourou [writeTimeout] ou se o destino ainda tem uma chamada anterior presa.
     *
     * A chamada passa por Binder e não aceita interrupção, então não há como cancelá-la: passado o
     * limite, ela é abandonada na thread em que está (veja a nota "Limite de tempo não interrompe
     * chamada a provedor de documentos" em `docs/learning/`). Enquanto continuar presa, nada mais
     * vai para aquele destino: uma gravação que destravasse poria um conteúdo antigo por cima do
     * mais novo sem ninguém perceber, e um provedor travado numa chamada costuma travar também na
     * seguinte, que prenderia o [writeLock] e todo backup depois dela.
     */
    private suspend fun <T : Any> withProvider(destination: Uri, call: () -> T?): T? {
        if (stuckCalls[destination]?.isActive == true) return null
        val attempt = scope.async(ioDispatcher) { orNull(call) }
        if (withTimeoutOrNull(writeTimeout) { attempt.join() } == null) {
            stuckCalls[destination] = attempt
            return null
        }
        stuckCalls.remove(destination)
        return attempt.await()
    }

    /** Grava [bytes] em [destination] e confere relendo, com o limite de [withProvider]. */
    private suspend fun writeVerified(destination: Uri, bytes: ByteArray): WriteOutcome =
        withProvider(destination) { write(destination, bytes) } ?: WriteOutcome.UNKNOWN

    private fun write(destination: Uri, bytes: ByteArray): WriteOutcome {
        // Recusa ao abrir (permissão revogada, documento que sumiu, provedor com defeito): o
        // conteúdo do documento não foi tocado.
        val stream = orNull { openTruncating(destination) } ?: return WriteOutcome.UNTOUCHED
        orNull { stream.use { it.write(bytes) } } ?: return WriteOutcome.DAMAGED
        return if (readsBackAs(destination, bytes)) WriteOutcome.VERIFIED else WriteOutcome.DAMAGED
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

    /**
     * Relê e compara, lendo só um byte além do esperado: o bastante para notar um documento maior do
     * que devia.
     *
     * Só a recusa ao ABRIR para leitura conta como "o provedor não deixa reler" e vale como gravado
     * sem conferência, porque limitação do provedor não pode virar alarme falso:
     * `SecurityException` (a permissão concedida não inclui leitura), `UnsupportedOperationException`
     * e `IllegalArgumentException` (o provedor ou o `ContentResolver` não aceita ler). Nenhum byte
     * foi lido nesses casos. Todo o resto é falha: `FileNotFoundException` (nada ficou gravado),
     * fluxo nulo (o provedor caiu) e qualquer erro no meio da leitura, que pode estar escondendo
     * justamente uma gravação pela metade.
     */
    private fun readsBackAs(destination: Uri, bytes: ByteArray): Boolean {
        val input = try {
            documents.openInput(destination)
        } catch (_: SecurityException) {
            return true
        } catch (_: UnsupportedOperationException) {
            return true
        } catch (_: IllegalArgumentException) {
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        } ?: return false
        val read = orNull { input.use { readAtMost(it, limit = bytes.size + 1) } } ?: return false
        return read.contentEquals(bytes)
    }

    /** O que a releitura do destino mostra, fora de uma gravação. */
    private enum class Reread {
        /** O destino tem exatamente o cofre atual. */
        SAME,

        /** O documento não existe mais, o conteúdo é outro ou o app perdeu o acesso a ele. */
        DIFFERENT,

        /** Não deu para ler agora, por um motivo que pode passar: não se sabe o que há lá. */
        UNKNOWN
    }

    private fun reread(destination: Uri, bytes: ByteArray): Reread {
        val input = try {
            documents.openInput(destination)
        } catch (_: FileNotFoundException) {
            return Reread.DIFFERENT
        } catch (_: SecurityException) {
            // Permissão perdida não passa sozinha, ao contrário da falta de rede. O Android a revoga,
            // por exemplo, quando o documento é apagado pelo gerenciador de arquivos. O backup segue
            // para a gravação, que ou o refaz ou falha e avisa: calar aqui deixaria a tela dizendo
            // "em dia" com o destino fora do alcance. Já o provedor que só não deixa ler, com a
            // permissão ainda guardada, conta como "não deu para ler": regravar a cada abertura do
            // app um backup que pode estar bom seria trabalho e risco à toa.
            // E só vale como "não deu para ler" se o provedor ainda reconhece o documento: há quem
            // responda "sem permissão" para um arquivo apagado sem que o Android revogue a permissão.
            val stillThere = documents.hasPersistentAccess(destination) && documents.displayName(destination) != null
            return if (stillThere) Reread.UNKNOWN else Reread.DIFFERENT
        } catch (_: IllegalArgumentException) {
            // O provedor não reconhece mais o endereço do documento: também não passa sozinho.
            return Reread.DIFFERENT
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Reread.UNKNOWN
        } ?: return Reread.UNKNOWN
        val read = orNull { input.use { readAtMost(it, limit = bytes.size + 1) } } ?: return Reread.UNKNOWN
        return if (read.contentEquals(bytes)) Reread.SAME else Reread.DIFFERENT
    }

    /** `true` se o documento não tem nenhum byte; `null` se não deu para abrir. */
    private fun isEmpty(uri: Uri): Boolean? = documents.openInput(uri)?.use { it.read() < 0 }

    private suspend fun releaseAccess(uri: Uri) {
        withContext(ioDispatcher) { orNull { documents.releasePersistentAccess(uri) } }
    }

    private fun shareFolder() = File(context.cacheDir, SHARE_FOLDER)

    /** Resultado de gravar e conferir; decide o que fazer com o documento quando não deu certo. */
    private enum class WriteOutcome {
        /** Relido igual ao cofre, ou o provedor não deixa reler. */
        VERIFIED,

        /** Recusado antes de abrir o documento para gravar: o conteúdo dele está como estava. */
        UNTOUCHED,

        /** O documento foi aberto para gravar e a tentativa falhou: pode ter ficado pela metade. */
        DAMAGED,

        /** Passou do limite, ou o destino ainda tem uma chamada presa: não se sabe o que ficou lá. */
        UNKNOWN
    }

    companion object {
        val DEFAULT_AUTO_DELAY: Duration = 2.seconds

        /** Bem acima do que qualquer chamada legítima com um arquivo de poucos kilobytes leva. */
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

        /**
         * Executa [block]; qualquer erro vira `null`, menos o cancelamento, que continua subindo. É o
         * que separa "o provedor falhou" (falha registrada e avisada) de "o app caiu".
         */
        private inline fun <T> orNull(block: () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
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

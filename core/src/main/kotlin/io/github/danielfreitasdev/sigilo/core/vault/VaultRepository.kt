package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.crypto.ParsedVaultFile
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.crypto.VaultHeader
import io.github.danielfreitasdev.sigilo.core.crypto.VaultIntegrityException
import io.github.danielfreitasdev.sigilo.core.crypto.WrongPasswordException
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Uma alteração chegou depois de o cofre trancar (ex.: o bloqueio automático disparou no meio). */
class VaultLockedException : IllegalStateException("o cofre está trancado")

sealed interface VaultState {
    /** Ainda não se sabe se existe cofre no aparelho. */
    data object Loading : VaultState

    /** Primeiro uso: nenhum cofre criado. */
    data object Missing : VaultState

    data object Locked : VaultState

    data class Unlocked(val entries: List<VaultEntry>) : VaultState {
        override fun toString(): String = "Unlocked(entries=${entries.size})"
    }
}

sealed interface UnlockResult {
    /** @property recoveredFromBackup o arquivo principal estava danificado e a cópia anterior foi usada. */
    data class Success(val recoveredFromBackup: Boolean = false) : UnlockResult
    data object WrongPassword : UnlockResult

    /** A chave guardada pela biometria não abre mais o cofre (ex.: a senha mestra foi trocada). */
    data object KeyRejected : UnlockResult

    /** Nem o arquivo principal nem a cópia anterior puderam ser lidos. */
    data object Damaged : UnlockResult
}

sealed interface RestoreResult {
    data class Success(val entryCount: Int) : RestoreResult
    data object WrongPassword : RestoreResult
    data object InvalidFile : RestoreResult
}

/**
 * Dono do cofre: cria, abre, tranca e grava. Fora daqui ninguém toca em chave nem em arquivo.
 *
 * Enquanto o cofre está aberto, a chave do cofre fica só em memória; ao trancar, ela é zerada.
 * Toda alteração é gravada em disco antes de aparecer no [state], então a tela nunca mostra algo
 * que não foi salvo.
 */
class VaultRepository(
    private val storage: VaultStorage,
    private val dispatcher: CoroutineDispatcher,
    private val clock: Clock = Clock.systemUTC(),
    private val random: SecureRandom = SecureRandom(),
    private val kdfParams: KdfParams = KdfParams.DEFAULT,
    private val argon2: Argon2idFunction = BouncyCastleArgon2id
) {
    private class Session(val header: VaultHeader, val vaultKey: ByteArray, val content: VaultContent)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private var session: Session? = null

    private val _state = MutableStateFlow<VaultState>(VaultState.Loading)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    /** Descobre se já existe um cofre. Chamado uma vez na abertura do app. */
    suspend fun initialize() = withContext(dispatcher) {
        mutex.withLock {
            if (session == null) _state.value = if (storage.exists()) VaultState.Locked else VaultState.Missing
        }
    }

    suspend fun create(password: CharArray) = withContext(dispatcher) {
        mutex.withLock {
            check(!storage.exists()) { "já existe um cofre neste aparelho" }
            val created = VaultFile.newHeader(password, kdfParams, random, argon2)
            persist(Session(created.header, created.vaultKey, VaultContent()))
        }
    }

    suspend fun unlock(password: CharArray): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            openFromDisk(KeySource.PASSWORD) { header -> VaultFile.unwrapKey(header, password, argon2) }
        }
    }

    /** Abre o cofre com a chave devolvida pela biometria, sem passar pela senha mestra. */
    suspend fun unlockWithKey(vaultKey: ByteArray): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            openFromDisk(KeySource.EXTERNAL) { vaultKey.copyOf() }
        }
    }

    /**
     * Tranca o cofre e zera a chave em memória. Espera a operação em andamento terminar: zerar a
     * chave no meio de uma gravação cifraria o arquivo com uma chave de zeros.
     */
    suspend fun lock() = mutex.withLock {
        val closing = session ?: return@withLock
        session = null
        closing.vaultKey.fill(0)
        _state.value = VaultState.Locked
    }

    /** Cópia da chave do cofre, para a biometria guardar no hardware seguro do aparelho. */
    suspend fun copyOfVaultKey(): ByteArray? = mutex.withLock { session?.vaultKey?.copyOf() }

    suspend fun addEntry(details: EntryDetails, password: String): VaultEntry = mutate { content ->
        require(password.isNotEmpty()) { "a senha não pode ser vazia" }
        val now = clock.millis()
        val entry = VaultEntry(
            id = UUID.randomUUID().toString(),
            title = details.title.trim(),
            username = details.username.trim(),
            url = details.url.trim(),
            notes = details.notes.trim(),
            password = password,
            passwordSince = now,
            rotationDays = details.rotationDays,
            createdAt = now,
            updatedAt = now
        )
        content.copy(entries = content.entries + entry) to entry
    }

    suspend fun updateDetails(id: String, details: EntryDetails): VaultEntry = mutateEntry(id) { entry ->
        entry.copy(
            title = details.title.trim(),
            username = details.username.trim(),
            url = details.url.trim(),
            notes = details.notes.trim(),
            rotationDays = details.rotationDays,
            updatedAt = clock.millis()
        )
    }

    /** Registra a troca de senha de um item; a anterior passa para o histórico. */
    suspend fun changePassword(id: String, newPassword: String): VaultEntry =
        mutateEntry(id) { it.withNewPassword(newPassword, clock.millis()) }

    /** Remove um registro do histórico (ex.: senha salva por engano de digitação). */
    suspend fun deleteHistoryRecord(id: String, index: Int): VaultEntry = mutateEntry(id) { entry ->
        require(index in entry.history.indices) { "registro de histórico inexistente" }
        entry.copy(history = entry.history.filterIndexed { i, _ -> i != index }, updatedAt = clock.millis())
    }

    suspend fun deleteEntry(id: String) = mutate { content ->
        content.copy(entries = content.entries.filterNot { it.id == id }) to Unit
    }

    /**
     * Troca a senha mestra. A chave do cofre também é trocada: quem tivesse copiado o arquivo
     * antigo e descoberto a senha antiga não consegue ler versões futuras. Por isso a biometria
     * precisa ser reativada depois.
     *
     * @return `false` se [current] não for a senha mestra atual.
     */
    suspend fun changeMasterPassword(current: CharArray, new: CharArray): Boolean = withContext(dispatcher) {
        mutex.withLock {
            val open = session ?: throw VaultLockedException()
            try {
                VaultFile.unwrapKey(open.header, current, argon2).fill(0)
            } catch (_: WrongPasswordException) {
                return@withLock false
            }
            val rekeyed = VaultFile.newHeader(new, kdfParams, random, argon2)
            // Sem guardar a versão anterior: ela continuaria abrindo com a senha mestra antiga.
            persist(Session(rekeyed.header, rekeyed.vaultKey, open.content), keepPrevious = false)
            open.vaultKey.fill(0)
            true
        }
    }

    /** Bytes do backup: o próprio arquivo do cofre, que só abre com a senha mestra atual. */
    suspend fun exportBackup(): ByteArray = withContext(dispatcher) {
        mutex.withLock {
            val open = session ?: throw VaultLockedException()
            VaultFile.seal(open.header, open.vaultKey, encode(open.content), random)
        }
    }

    /**
     * Substitui o cofre deste aparelho pelo conteúdo de um backup. O arquivo só é gravado depois
     * de aberto com sucesso, então um backup inválido ou a senha errada não destroem nada.
     */
    suspend fun restore(backup: ByteArray, password: CharArray): RestoreResult = withContext(dispatcher) {
        mutex.withLock {
            val restored = try {
                val parsed = VaultFile.parse(backup)
                val vaultKey = VaultFile.unwrapKey(parsed.header, password, argon2)
                Session(parsed.header, vaultKey, decode(VaultFile.openPayload(parsed, vaultKey)))
            } catch (_: WrongPasswordException) {
                return@withLock RestoreResult.WrongPassword
            } catch (_: InvalidVaultFileException) {
                return@withLock RestoreResult.InvalidFile
            } catch (_: VaultIntegrityException) {
                return@withLock RestoreResult.InvalidFile
            }
            val previous = session
            persist(restored, keepPrevious = false)
            previous?.vaultKey?.fill(0)
            RestoreResult.Success(restored.content.entries.size)
        }
    }

    /** Apaga o cofre deste aparelho. Não há como desfazer. */
    suspend fun destroy() = withContext(dispatcher) {
        mutex.withLock {
            session?.vaultKey?.fill(0)
            session = null
            storage.delete()
            _state.value = VaultState.Missing
        }
    }

    /** De onde veio a chave do cofre: do próprio cabeçalho (via senha) ou de fora (biometria). */
    private enum class KeySource { PASSWORD, EXTERNAL }

    private fun openFromDisk(source: KeySource, keyFor: (VaultHeader) -> ByteArray): UnlockResult {
        val primary = storage.read()?.let { tryOpen(it, source, keyFor) } ?: OpenAttempt.Unreadable
        if (primary is OpenAttempt.Opened) return adopt(primary.session, recovered = false)

        // O principal não abriu. Antes de culpar a senha, tenta a versão anterior: um bit trocado na
        // chave embrulhada do principal é indistinguível de "senha errada", e só a cópia desempata.
        val fallback = storage.readBackup()?.let { tryOpen(it, source, keyFor) }
        if (fallback is OpenAttempt.Opened) {
            // A cópia passa a ser igual ao arquivo recuperado; guardar o principal danificado não serve.
            persist(fallback.session, keepPrevious = false)
            return UnlockResult.Success(recoveredFromBackup = true)
        }
        return (primary as? OpenAttempt.Rejected)?.result ?: (fallback as? OpenAttempt.Rejected)?.result ?: UnlockResult.Damaged
    }

    private sealed interface OpenAttempt {
        class Opened(val session: Session) : OpenAttempt
        class Rejected(val result: UnlockResult) : OpenAttempt
        data object Unreadable : OpenAttempt
    }

    private fun tryOpen(file: ByteArray, source: KeySource, keyFor: (VaultHeader) -> ByteArray): OpenAttempt {
        val parsed: ParsedVaultFile = try {
            VaultFile.parse(file)
        } catch (_: InvalidVaultFileException) {
            return OpenAttempt.Unreadable
        }
        val vaultKey = try {
            keyFor(parsed.header)
        } catch (_: WrongPasswordException) {
            return OpenAttempt.Rejected(UnlockResult.WrongPassword)
        }
        return try {
            OpenAttempt.Opened(Session(parsed.header, vaultKey, decode(VaultFile.openPayload(parsed, vaultKey))))
        } catch (_: VaultIntegrityException) {
            vaultKey.fill(0)
            // Com a senha, a chave saiu do próprio cabeçalho: se o conteúdo não abre, está corrompido.
            // Com a biometria, a chave veio de fora e pode simplesmente ser de um cofre anterior.
            when (source) {
                KeySource.PASSWORD -> OpenAttempt.Unreadable
                KeySource.EXTERNAL -> OpenAttempt.Rejected(UnlockResult.KeyRejected)
            }
        } catch (_: InvalidVaultFileException) {
            vaultKey.fill(0)
            OpenAttempt.Unreadable
        }
    }

    private fun adopt(opened: Session, recovered: Boolean): UnlockResult {
        session?.vaultKey?.fill(0)
        session = opened
        _state.value = VaultState.Unlocked(opened.content.entries)
        return UnlockResult.Success(recovered)
    }

    private suspend fun mutateEntry(id: String, transform: (VaultEntry) -> VaultEntry): VaultEntry = mutate { content ->
        val current =
            content.entries.firstOrNull { it.id == id } ?: throw NoSuchElementException("item não encontrado: $id")
        val updated = transform(current)
        content.copy(entries = content.entries.map { if (it.id == id) updated else it }) to updated
    }

    private suspend fun <T> mutate(change: (VaultContent) -> Pair<VaultContent, T>): T = withContext(dispatcher) {
        mutex.withLock {
            val open = session ?: throw VaultLockedException()
            val (content, result) = change(open.content)
            persist(Session(open.header, open.vaultKey, content))
            result
        }
    }

    /** Grava em disco e só então publica: se a gravação falhar, o estado em memória não muda. */
    private fun persist(next: Session, keepPrevious: Boolean = true) {
        storage.write(VaultFile.seal(next.header, next.vaultKey, encode(next.content), random), keepPrevious)
        session = next
        _state.value = VaultState.Unlocked(next.content.entries)
    }

    private fun encode(content: VaultContent): ByteArray =
        json.encodeToString(VaultContent.serializer(), content).toByteArray(Charsets.UTF_8)

    private fun decode(payload: ByteArray): VaultContent = try {
        json.decodeFromString(VaultContent.serializer(), payload.toString(Charsets.UTF_8))
    } catch (e: SerializationException) {
        throw InvalidVaultFileException("conteúdo ilegível: ${e.javaClass.simpleName}")
    }
}

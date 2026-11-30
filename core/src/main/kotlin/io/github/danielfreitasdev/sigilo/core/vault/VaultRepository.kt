package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.AesGcm
import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.crypto.ParsedVaultFile
import io.github.danielfreitasdev.sigilo.core.crypto.UnsupportedVaultVersionException
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.crypto.VaultHeader
import io.github.danielfreitasdev.sigilo.core.crypto.VaultIntegrityException
import io.github.danielfreitasdev.sigilo.core.crypto.WrongPasswordException
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.model.wellFormed
import java.io.IOException
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

    /**
     * O cofre foi gravado por uma versão mais nova do Sigilo. Nada foi alterado em disco: o usuário
     * precisa atualizar o app.
     */
    data object NewerVersion : UnlockResult

    /**
     * Um pedido de trancar chegou enquanto o cofre era aberto (a tela apagou no meio da derivação da
     * chave, por exemplo). A senha ou a digital estavam certas, mas o cofre continua trancado.
     */
    data object Interrupted : UnlockResult
}

sealed interface RestoreResult {
    data class Success(val entryCount: Int) : RestoreResult
    data object WrongPassword : RestoreResult
    data object InvalidFile : RestoreResult

    /** O backup foi gravado por uma versão mais nova do Sigilo; nada foi alterado. */
    data object NewerVersion : RestoreResult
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

    private val mutex = Mutex()
    private var session: Session? = null

    /** Quantos pedidos de trancar já chegaram. Sobe sem esperar a exclusão mútua (veja [lock]). */
    private val lockRequests = AtomicLong()

    private val _state = MutableStateFlow<VaultState>(VaultState.Loading)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _revision = MutableStateFlow(0L)

    /**
     * Conta as gravações bem-sucedidas do cofre feitas por este repositório (começa em 0). Sobe a
     * cada gravação, inclusive troca de senha mestra, restauração e recuperação pela cópia; não sobe
     * quando a gravação falha. Serve para reagir a "o arquivo em disco mudou" (ex.: backup automático).
     */
    val revision: StateFlow<Long> = _revision.asStateFlow()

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
            persistOrWipe(Session(created.header, created.vaultKey, VaultContent()), PreviousVersion.KEEP)
        }
    }

    /**
     * Quantos pedidos de trancar já chegaram. Quem faz algo demorado ANTES de chamar [unlock] (gravar
     * a tentativa, esperar a digital) anota este número primeiro e o entrega na chamada: um pedido
     * de trancar que chegue nesse meio-tempo também impede o cofre de abrir.
     */
    val lockRequestCount: Long get() = lockRequests.get()

    /** @param lockRequestsBefore valor de [lockRequestCount] anotado quando o desbloqueio começou. */
    suspend fun unlock(password: CharArray, lockRequestsBefore: Long = lockRequestCount): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            openFromDisk(KeySource.PASSWORD, lockRequestsBefore) { header -> VaultFile.unwrapKey(header, password, argon2) }
        }
    }

    /**
     * Abre o cofre com a chave devolvida pela biometria, sem passar pela senha mestra.
     *
     * @param lockRequestsBefore valor de [lockRequestCount] anotado quando o desbloqueio começou.
     */
    suspend fun unlockWithKey(vaultKey: ByteArray, lockRequestsBefore: Long = lockRequestCount): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            // Só AES-256: chave de outro tamanho não é deste cofre (e uma de 16 bytes viraria AES-128).
            if (vaultKey.size != AesGcm.KEY_BYTES) return@withLock UnlockResult.KeyRejected
            openFromDisk(KeySource.EXTERNAL, lockRequestsBefore) { vaultKey.copyOf() }
        }
    }

    /**
     * Tranca o cofre e zera a chave em memória. Espera a operação em andamento terminar: zerar a
     * chave no meio de uma gravação cifraria o arquivo com uma chave de zeros.
     *
     * O pedido é contado ANTES da espera. Um desbloqueio que já estava em andamento (a derivação da
     * chave leva uma fração de segundo) vê que o contador mudou e não abre o cofre: sem isso, apagar
     * a tela logo depois de tocar em "Abrir" encontraria o cofre ainda trancado, não faria nada, e o
     * desbloqueio terminaria em seguida com a tela apagada.
     */
    suspend fun lock() {
        lockRequests.incrementAndGet()
        mutex.withLock {
            val closing = session ?: return@withLock
            session = null
            closing.vaultKey.fill(0)
            _state.value = VaultState.Locked
        }
    }

    /**
     * Os bytes de `vault.sgl` exatamente como estão em disco: o arquivo cifrado, que é o próprio
     * backup e só abre com a senha mestra. Funciona com o cofre trancado ou aberto; `null` se não
     * existe cofre.
     */
    suspend fun storedFile(): ByteArray? = withContext(dispatcher) {
        mutex.withLock { storage.read() }
    }

    /** Cópia da chave do cofre, para a biometria guardar no hardware seguro do aparelho. */
    suspend fun copyOfVaultKey(): ByteArray? = mutex.withLock { session?.vaultKey?.copyOf() }

    suspend fun addEntry(details: EntryDetails, password: String): VaultEntry = mutate { content ->
        require(password.isNotEmpty()) { "a senha não pode ser vazia" }
        val now = clock.millis()
        val entry = VaultEntry(
            id = UUID.randomUUID().toString(),
            title = details.title.stored(),
            username = details.username.stored(),
            url = details.url.stored(),
            notes = details.notes.stored(),
            password = password.wellFormed(),
            passwordSince = now,
            rotationDays = details.rotationDays,
            createdAt = now,
            updatedAt = now
        )
        content.copy(entries = content.entries + entry) to entry
    }

    suspend fun updateDetails(id: String, details: EntryDetails): VaultEntry = mutateEntry(id) { entry ->
        entry.copy(
            title = details.title.stored(),
            username = details.username.stored(),
            url = details.url.stored(),
            notes = details.notes.stored(),
            rotationDays = details.rotationDays,
            updatedAt = clock.millis()
        )
    }

    /** O texto de um campo como vai para o cofre: sem espaços nas pontas e gravável como está. */
    private fun String.stored(): String = trim().wellFormed()

    /** Registra a troca de senha de um item; a anterior passa para o histórico. */
    suspend fun changePassword(id: String, newPassword: String): VaultEntry =
        mutateEntry(id) { it.withNewPassword(newPassword.wellFormed(), clock.millis()) }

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
            if (!open.opensWith(current)) return@withLock false
            val rekeyed = VaultFile.newHeader(new, kdfParams, random, argon2)
            // Sem guardar a versão anterior: ela continuaria abrindo com a senha mestra antiga.
            persistOrWipe(Session(rekeyed.header, rekeyed.vaultKey, open.content), PreviousVersion.DISCARD)
            open.vaultKey.fill(0)
            true
        }
    }

    /**
     * Confere se [password] é a senha mestra atual, sem alterar nada. Serve às ações que pedem a
     * senha de novo com o cofre já aberto (ativar a biometria, por exemplo): quem está com o cofre
     * aberto na mão não é necessariamente o dono.
     */
    suspend fun verifyMasterPassword(password: CharArray): Boolean = withContext(dispatcher) {
        mutex.withLock { (session ?: throw VaultLockedException()).opensWith(password) }
    }

    private fun Session.opensWith(password: CharArray): Boolean = try {
        VaultFile.unwrapKey(header, password, argon2).fill(0)
        true
    } catch (_: WrongPasswordException) {
        false
    }

    /** Bytes do backup: o próprio arquivo do cofre, que só abre com a senha mestra atual. */
    suspend fun exportBackup(): ByteArray = withContext(dispatcher) {
        mutex.withLock {
            val open = session ?: throw VaultLockedException()
            seal(open)
        }
    }

    /**
     * Substitui o cofre deste aparelho pelo conteúdo de um backup. O arquivo só é gravado depois
     * de aberto com sucesso, então um backup inválido ou a senha errada não destroem nada.
     *
     * Do backup só se aproveita o conteúdo. O cofre gravado aqui nasce com sal, custo de derivação e
     * chave do cofre próprios, como num cofre novo: o arquivo vem de fora e pode ter sido fabricado
     * com o custo mínimo aceito ou com uma chave que outra pessoa conhece, e adotá-los valeria para
     * sempre. A senha mestra continua sendo a do backup.
     */
    suspend fun restore(backup: ByteArray, password: CharArray): RestoreResult = withContext(dispatcher) {
        mutex.withLock {
            val content = try {
                val parsed = VaultFile.parse(backup)
                val backupKey = VaultFile.unwrapKey(parsed.header, password, argon2)
                try {
                    VaultContentCodec.decode(VaultFile.openPayload(parsed, backupKey), ContentOrigin.IMPORTED)
                } finally {
                    backupKey.fill(0)
                }
            } catch (_: WrongPasswordException) {
                return@withLock RestoreResult.WrongPassword
            } catch (_: UnsupportedVaultVersionException) {
                return@withLock RestoreResult.NewerVersion
            } catch (_: InvalidVaultFileException) {
                return@withLock RestoreResult.InvalidFile
            } catch (_: VaultIntegrityException) {
                return@withLock RestoreResult.InvalidFile
            }
            val created = VaultFile.newHeader(password, kdfParams, random, argon2)
            val previous = session
            persistOrWipe(Session(created.header, created.vaultKey, content), PreviousVersion.DISCARD)
            previous?.vaultKey?.fill(0)
            RestoreResult.Success(content.entries.size)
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

    private fun openFromDisk(source: KeySource, lockRequestsBefore: Long, keyFor: (VaultHeader) -> ByteArray): UnlockResult {
        val primary = storage.read()?.let { tryOpen(it, source, keyFor) } ?: OpenAttempt.Unreadable
        if (primary is OpenAttempt.Opened) {
            if (lockRequests.get() != lockRequestsBefore) return interrupted(primary.session)
            dropForeignBackup(primary.file, primary.session.header)
            return adopt(primary.session)
        }
        // A versão do conteúdo fica dentro da parte cifrada: se ela diz "mais nova", é verdade, e
        // trocar o arquivo pela cópia anterior perderia o que a versão nova gravou. Nada mais é lido
        // nem gravado. Já o byte de versão do cabeçalho é lido antes de qualquer autenticação: ali
        // um bit trocado pelo armazenamento se parece com "versão mais nova", e só a cópia desempata.
        if (primary is OpenAttempt.Newer && primary.authenticated) return UnlockResult.NewerVersion

        // O principal não abriu. Antes de culpar a senha, tenta a versão anterior: um bit trocado na
        // chave embrulhada do principal é indistinguível de "senha errada", e só a cópia desempata.
        val fallback = try {
            storage.readBackup()
        } catch (e: IOException) {
            // O principal foi lido e recusou a chave. Uma cópia que não se deixa ler não muda essa
            // resposta: sem isto, "senha incorreta" virava "erro de armazenamento", que não conta
            // como tentativa. Com o principal ilegível, o erro de leitura é mesmo a resposta.
            if (primary is OpenAttempt.Rejected) null else throw e
        }?.let { tryOpen(it, source, keyFor) }
        if (fallback is OpenAttempt.Opened) {
            // A recuperação fica para o próximo desbloqueio: a cópia continua onde está.
            if (lockRequests.get() != lockRequestsBefore) return interrupted(fallback.session)
            // A cópia é a única versão boa: só o principal danificado é substituído, e ela fica intacta.
            val previous = session
            persistOrWipe(fallback.session, PreviousVersion.UNTOUCHED)
            previous?.vaultKey?.fill(0)
            return UnlockResult.Success(recoveredFromBackup = true)
        }
        return (primary as? OpenAttempt.Rejected)?.result
            ?: (fallback as? OpenAttempt.Rejected)?.result
            ?: if (primary is OpenAttempt.Newer || fallback is OpenAttempt.Newer) UnlockResult.NewerVersion else UnlockResult.Damaged
    }

    private sealed interface OpenAttempt {
        /** @property file os bytes do arquivo que abriu. */
        class Opened(val session: Session, val file: ByteArray) : OpenAttempt
        class Rejected(val result: UnlockResult) : OpenAttempt
        data object Unreadable : OpenAttempt

        /** @property authenticated a versão veio de dentro do conteúdo cifrado, e não do cabeçalho em claro. */
        class Newer(val authenticated: Boolean) : OpenAttempt
    }

    private fun tryOpen(file: ByteArray, source: KeySource, keyFor: (VaultHeader) -> ByteArray): OpenAttempt {
        val parsed: ParsedVaultFile = try {
            VaultFile.parse(file)
        } catch (_: UnsupportedVaultVersionException) {
            return OpenAttempt.Newer(authenticated = false)
        } catch (_: InvalidVaultFileException) {
            return OpenAttempt.Unreadable
        }
        val vaultKey = try {
            keyFor(parsed.header)
        } catch (_: WrongPasswordException) {
            return OpenAttempt.Rejected(UnlockResult.WrongPassword)
        }
        return try {
            OpenAttempt.Opened(
                Session(parsed.header, vaultKey, VaultContentCodec.decode(VaultFile.openPayload(parsed, vaultKey), ContentOrigin.LOCAL)),
                file
            )
        } catch (_: VaultIntegrityException) {
            vaultKey.fill(0)
            // Com a senha, a chave saiu do próprio cabeçalho: se o conteúdo não abre, está corrompido.
            // Com a biometria, a chave veio de fora e pode simplesmente ser de um cofre anterior.
            when (source) {
                KeySource.PASSWORD -> OpenAttempt.Unreadable
                KeySource.EXTERNAL -> OpenAttempt.Rejected(UnlockResult.KeyRejected)
            }
        } catch (_: UnsupportedVaultVersionException) {
            vaultKey.fill(0)
            OpenAttempt.Newer(authenticated = true)
        } catch (_: InvalidVaultFileException) {
            vaultKey.fill(0)
            OpenAttempt.Unreadable
        } catch (e: Throwable) {
            // Erro que ninguém previu (falta de memória, por exemplo): a chave não fica para trás.
            vaultKey.fill(0)
            throw e
        }
    }

    private fun adopt(opened: Session): UnlockResult {
        session?.vaultKey?.fill(0)
        session = opened
        _state.value = VaultState.Unlocked(opened.content.entries)
        return UnlockResult.Success()
    }

    private fun interrupted(opened: Session): UnlockResult {
        opened.vaultKey.fill(0)
        return UnlockResult.Interrupted
    }

    /**
     * Com o principal aberto, a cópia de segurança só serve se for deste mesmo cofre (mesmo
     * cabeçalho: mesma senha mestra e mesma chave). Uma cópia de outro cabeçalho é resto de uma
     * versão antiga do app que morreu no meio de uma troca de senha mestra, e ainda abriria com a
     * senha antiga; uma ilegível não protege nada. Nos dois casos ela passa a ser igual ao principal.
     */
    private fun dropForeignBackup(mainFile: ByteArray, header: VaultHeader) {
        try {
            val backup = storage.readBackup() ?: return
            val sameVault = try {
                VaultFile.parse(backup).header.bytes.contentEquals(header.bytes)
            } catch (_: InvalidVaultFileException) {
                false
            }
            if (!sameVault) storage.resetBackup(mainFile)
        } catch (_: IOException) {
            // É só arrumação: a cópia que não se deixa ler (erro de disco) não pode impedir de abrir
            // um arquivo principal íntegro. A próxima gravação do cofre refaz a cópia.
        }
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

    /**
     * Grava em disco e só então publica: se a gravação falhar, o estado em memória não muda.
     *
     * A memória acompanha sempre o disco. Se a gravação lançar depois de o arquivo novo já estar no
     * lugar, a sessão nova é adotada mesmo assim: manter a antiga (outro cabeçalho, outra chave) faria
     * a próxima alteração regravar o cofre com a senha mestra anterior.
     */
    private fun persist(next: Session, previous: PreviousVersion = PreviousVersion.KEEP) {
        val sealed = seal(next)
        try {
            storage.write(sealed, previous)
        } catch (e: Exception) {
            val landed = runCatching { storage.read() }.getOrNull()?.contentEquals(sealed) == true
            if (!landed) throw e
        }
        session = next
        _state.value = VaultState.Unlocked(next.content.entries)
        _revision.value += 1
    }

    /** [persist] de uma sessão com chave nova: se nada foi gravado, a chave nova é zerada. */
    private fun persistOrWipe(next: Session, previous: PreviousVersion) {
        try {
            persist(next, previous)
        } catch (e: Throwable) {
            if (session !== next) next.vaultKey.fill(0)
            throw e
        }
    }

    /** O arquivo completo de [session]. Os bytes do conteúdo em claro são zerados assim que cifrados. */
    private fun seal(session: Session): ByteArray =
        VaultContentCodec.withEncoded(session.content) { plain -> VaultFile.seal(session.header, session.vaultKey, plain, random) }
}

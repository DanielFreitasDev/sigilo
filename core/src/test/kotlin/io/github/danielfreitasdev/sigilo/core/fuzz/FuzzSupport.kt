@file:Suppress("ktlint:standard:max-line-length")

package io.github.danielfreitasdev.sigilo.core.fuzz

import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.crypto.PasswordKdf
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.model.PasswordRecord
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.UnlockResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.SplittableRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/** Senha mestra do arquivo fixo da 1.0.0 (a mesma de `VaultCompatibilityTest`). */
internal const val FIXTURE_PASSWORD = "Coração de leão 2026"

/** Parâmetros baratos: com o dublê de Argon2id o custo não importa, mas precisam passar nos limites. */
internal val FAST_PARAMS = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)

internal fun ByteArray.hex(limit: Int = Int.MAX_VALUE): String {
    val shown = if (size > limit) copyOf(limit) else this
    val text = shown.joinToString("") { "%02x".format(it) }
    return if (size > limit) "$text...(+${size - limit} bytes, total $size)" else text
}

internal fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Orçamento de uma rodada: para por número de execuções ou por relógio, o que vier primeiro. */
internal class Budget(private val maxIterations: Long, deadlineMillis: Long = Long.MAX_VALUE) {
    private val deadlineNanos = if (deadlineMillis == Long.MAX_VALUE) Long.MAX_VALUE else System.nanoTime() + deadlineMillis * 1_000_000
    var used = 0L
        private set

    fun next(): Boolean {
        if (used >= maxIterations) return false
        if (deadlineNanos != Long.MAX_VALUE && (used and 0x3F) == 0L && System.nanoTime() > deadlineNanos) return false
        used++
        return true
    }
}

/** Resultado de uma rodada: quantas execuções e as falhas (com a entrada que reproduz). */
internal class Report(val target: String) {
    var executions = 0L
    val failures = mutableListOf<String>()
    val notes = mutableListOf<String>()

    fun fail(message: String) {
        if (failures.size < MAX_FAILURES) failures += message
    }

    fun summary(): String = "$target: $executions execuções, ${failures.size} falha(s)" +
        failures.joinToString("") { "\n  FALHA $it" } + notes.joinToString("") { "\n  nota $it" }

    private companion object {
        const val MAX_FAILURES = 20
    }
}

/**
 * Dublê do Argon2id para alcançar milhões de aberturas por minuto. Ele NÃO ignora nada do que o
 * Argon2id real receberia: a chave sai de um SHA-256 sobre senha, sal e os três parâmetros (cada
 * campo com prefixo de tamanho), então trocar qualquer um deles troca a chave, como no real.
 *
 * Um "âncora" opcional devolve a chave REAL (calculada uma vez pelo Bouncy Castle) para o trio
 * senha + sal + parâmetros do arquivo fixo da 1.0.0, para que esse arquivo, gerado com o Argon2id
 * de verdade, abra com o dublê. Qualquer outro trio cai no SHA-256.
 */
internal class FuzzArgon2(private val anchor: Anchor? = null) : Argon2idFunction {
    class Anchor(val password: ByteArray, val salt: ByteArray, val params: KdfParams, val key: ByteArray)

    override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
        require(outputBytes <= 32)
        if (anchor != null && anchor.params == params && anchor.password.contentEquals(password) && anchor.salt.contentEquals(salt)) {
            return anchor.key.copyOf(outputBytes)
        }
        val md = MessageDigest.getInstance("SHA-256")
        md.update(ByteBuffer.allocate(4).putInt(password.size).array())
        md.update(password)
        md.update(ByteBuffer.allocate(4).putInt(salt.size).array())
        md.update(salt)
        md.update(ByteBuffer.allocate(12).putInt(params.memoryKiB).putInt(params.iterations).putInt(params.parallelism).array())
        return md.digest().copyOf(outputBytes)
    }

    companion object {
        /** Calcula UMA vez o Argon2id real do arquivo [file] com [password] e devolve o dublê ancorado nele. */
        fun anchoredOn(file: ByteArray, password: String): FuzzArgon2 {
            val header = VaultFile.parse(file).header
            var captured: ByteArray? = null
            val spy = Argon2idFunction { pw, salt, params, out ->
                captured = pw.copyOf()
                BouncyCastleArgon2id.hash(pw, salt, params, out)
            }
            val key = PasswordKdf.deriveKey(password.toCharArray(), header.salt, header.kdfParams, spy)
            return FuzzArgon2(Anchor(checkNotNull(captured), header.salt.copyOf(), header.kdfParams, key))
        }
    }
}

/** Repositório real (o mesmo código de produção) sobre uma pasta temporária, com o dublê de Argon2id. */
internal class RepoHarness(val argon2: Argon2idFunction) : AutoCloseable {
    val dir: Path = Files.createTempDirectory(sharedMemoryDirOrTemp(), "sigilo-fuzz")
    private val clock: Clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC)

    fun newRepository(): VaultRepository = VaultRepository(VaultStorage(dir), Dispatchers.Unconfined, clock, RANDOM, FAST_PARAMS, argon2)

    fun restore(file: ByteArray, password: String): RestoreResult = runBlocking { newRepository().restore(file, password.toCharArray()) }

    /** Restaura e devolve também o conteúdo aberto, quando houve sucesso. */
    fun restoreWithEntries(file: ByteArray, password: String): Pair<RestoreResult, VaultRepository> = runBlocking {
        val repository = newRepository()
        repository.restore(file, password.toCharArray()) to repository
    }

    fun unlock(file: ByteArray, password: String): Pair<UnlockResult, VaultRepository> {
        Files.write(dir.resolve("vault.sgl"), file)
        Files.deleteIfExists(dir.resolve("vault.bak"))
        return runBlocking {
            val repository = newRepository()
            repository.unlock(password.toCharArray()) to repository
        }
    }

    fun unlockWithKey(file: ByteArray, key: ByteArray): UnlockResult {
        Files.write(dir.resolve("vault.sgl"), file)
        Files.deleteIfExists(dir.resolve("vault.bak"))
        return runBlocking { newRepository().unlockWithKey(key) }
    }

    override fun close() {
        dir.toFile().deleteRecursively()
    }

    companion object {
        private val RANDOM = SecureRandom()

        /** tmpfs: o `fsync` da gravação de cada restauração bem-sucedida custa quase nada ali. */
        private fun sharedMemoryDirOrTemp(): Path {
            val shm = Path.of("/dev/shm")
            return if (Files.isDirectory(shm) && Files.isWritable(shm)) shm else Path.of(System.getProperty("java.io.tmpdir"))
        }
    }
}

internal fun entriesOf(repository: VaultRepository): List<VaultEntry>? = (repository.state.value as? VaultState.Unlocked)?.entries

/** Um cofre válido, selado com o dublê, com chave conhecida: serve de base para adulterar e para forjar conteúdo. */
internal class SealedFixture(val file: ByteArray, val vaultKey: ByteArray, val content: VaultContent, val password: String)

internal val FUZZ_JSON = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun encodeContent(content: VaultContent): ByteArray =
    FUZZ_JSON.encodeToString(VaultContent.serializer(), content).toByteArray(Charsets.UTF_8)

/** Cria um cofre novo (cabeçalho com sal e chave aleatórios) já com [content]. */
internal fun sealNew(
    password: String,
    content: VaultContent,
    argon2: Argon2idFunction,
    random: SecureRandom = SecureRandom()
): SealedFixture {
    val created = VaultFile.newHeader(password.toCharArray(), FAST_PARAMS, random, argon2)
    val file = VaultFile.seal(created.header, created.vaultKey, encodeContent(content), random)
    return SealedFixture(file, created.vaultKey, content, password)
}

internal fun sampleContent(rnd: SplittableRandom, entries: Int): VaultContent = VaultContent(
    entries = (0 until entries).map { i ->
        val history = (0 until rnd.nextInt(4)).map { h ->
            PasswordRecord("antiga-$i-$h-${rnd.nextInt(1000)}", since = 1_000L * h, until = 1_000L * (h + 1))
        }
        VaultEntry(
            id = "id-$i-${rnd.nextInt(1_000_000)}",
            title = "Sistema $i",
            username = "usuario$i",
            url = "https://exemplo.invalid/$i",
            notes = "nota\nção \uD83D\uDE00",
            password = "Atual#$i-${rnd.nextInt(1_000_000)}",
            passwordSince = 5_000L + i,
            rotationDays = rnd.nextInt(90),
            history = history,
            createdAt = 1L,
            updatedAt = 2L + i
        )
    }
)

/** Operadores de mutação de bytes, todos com a semente do chamador. */
internal class Mutator(private val rnd: SplittableRandom) {
    fun mutate(input: ByteArray, others: List<ByteArray> = emptyList()): ByteArray {
        var current = input
        repeat(1 + if (rnd.nextInt(4) == 0) rnd.nextInt(4) else 0) { current = once(current, others) }
        return current
    }

    private fun once(b: ByteArray, others: List<ByteArray>): ByteArray {
        if (b.isEmpty()) return randomBytes(rnd.nextInt(16))
        return when (rnd.nextInt(13)) {
            0 -> b.copyOf().also {
                val i = rnd.nextInt(b.size)
                it[i] = (it[i].toInt() xor (1 shl rnd.nextInt(8))).toByte()
            }

            1 -> b.copyOf().also { it[rnd.nextInt(b.size)] = interesting() }

            2 -> b.copyOf(rnd.nextInt(b.size))

            // trunca
            3 -> b + randomBytes(1 + rnd.nextInt(64))

            // estende
            4 -> {
                val at = rnd.nextInt(b.size + 1)
                b.copyOfRange(0, at) + randomBytes(1 + rnd.nextInt(16)) + b.copyOfRange(at, b.size)
            }

            5 -> {
                val from = rnd.nextInt(b.size)
                val to = minOf(b.size, from + 1 + rnd.nextInt(16))
                b.copyOfRange(0, from) + b.copyOfRange(to, b.size)
            }

            6 -> {
                val from = rnd.nextInt(b.size)
                val to = minOf(b.size, from + 1 + rnd.nextInt(32))
                b.copyOfRange(0, to) + b.copyOfRange(from, b.size) // duplica um trecho
            }

            7 -> b.copyOf().also {
                val i = rnd.nextInt(b.size)
                val j = rnd.nextInt(b.size)
                val t = it[i]
                it[i] = it[j]
                it[j] = t
            }

            8 -> b.copyOf().also {
                val from = rnd.nextInt(b.size)
                val to = minOf(b.size, from + 1 + rnd.nextInt(32))
                it.fill(if (rnd.nextBoolean()) 0 else 0xFF.toByte(), from, to)
            }

            9 -> if (others.isEmpty()) {
                b
            } else {
                // Troca de bloco: um trecho do outro arquivo no mesmo deslocamento (ou em outro).
                val other = others[rnd.nextInt(others.size)]
                val from = rnd.nextInt(b.size)
                val len = 1 + rnd.nextInt(minOf(b.size - from, 64))
                val src = if (rnd.nextBoolean()) from else rnd.nextInt(other.size.coerceAtLeast(1))
                val piece = other.copyOfRange(minOf(src, other.size), minOf(other.size, src + len))
                b.copyOfRange(0, from) + piece + b.copyOfRange(minOf(b.size, from + len), b.size)
            }

            10 -> if (others.isEmpty()) {
                b
            } else {
                // Cabeçalho de um e conteúdo do outro (e o inverso).
                val other = others[rnd.nextInt(others.size)]
                val cut = rnd.nextInt(minOf(b.size, other.size).coerceAtLeast(1))
                b.copyOfRange(0, cut) + other.copyOfRange(minOf(cut, other.size), other.size)
            }

            11 -> b.copyOf().also {
                // soma 1 em um byte (carry de contador/tamanho)
                val i = rnd.nextInt(b.size)
                it[i] = (it[i] + 1).toByte()
            }

            else -> b.copyOf().also {
                val from = rnd.nextInt(b.size)
                val to = minOf(b.size, from + 1 + rnd.nextInt(16))
                it.reverse(from, to)
            }
        }
    }

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { rnd.nextBytes(it) }

    private fun interesting(): Byte = INTERESTING[rnd.nextInt(INTERESTING.size)]

    private companion object {
        val INTERESTING =
            byteArrayOf(0, 1, 2, 0x7F, 0x80.toByte(), 0xFF.toByte(), 0x10, 0x16, '"'.code.toByte(), '\\'.code.toByte(), '{'.code.toByte(), '['.code.toByte())
    }
}

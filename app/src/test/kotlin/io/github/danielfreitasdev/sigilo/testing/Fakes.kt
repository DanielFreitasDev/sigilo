package io.github.danielfreitasdev.sigilo.testing

import android.app.Activity
import android.net.Uri
import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.data.BackupDocuments
import io.github.danielfreitasdev.sigilo.data.BiometricBlob
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.security.BiometricUnlockResult
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred

/** Relógio que o teste adianta à mão. */
class MutableClock(var now: Instant = Instant.parse("2026-11-29T12:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
    fun advanceDays(days: Long) {
        now = now.plusSeconds(days * 86_400)
    }
}

/** Relógio monotônico de mentira: o teste decide quanto tempo passou e se o aparelho reiniciou. */
class FakeMonotonicClock(var elapsed: Long = 1_000_000, var boot: Int = 7) : MonotonicClock {
    override fun elapsedMillis() = elapsed
    override fun bootCount() = boot
}

/**
 * Argon2id que, depois de [hold], segura a próxima derivação até [release]. Simula uma operação
 * longa do cofre (desbloqueio, troca de senha mestra) segurando a exclusão mútua do repositório.
 */
class GatedArgon2id(private val real: Argon2idFunction = BouncyCastleArgon2id) : Argon2idFunction {
    @Volatile private var gate: CountDownLatch? = null
    private val entered = CountDownLatch(1)

    fun hold() {
        gate = CountDownLatch(1)
    }

    /** Espera (de verdade, não no tempo virtual) a operação chegar ao Argon2id. */
    fun awaitHeld() = check(entered.await(10, TimeUnit.SECONDS)) { "a operação não chegou ao Argon2id" }

    fun release() = gate?.countDown()

    override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
        gate?.let { held ->
            entered.countDown()
            check(held.await(10, TimeUnit.SECONDS)) { "o teste não liberou a operação" }
            gate = null
        }
        return real.hash(password, salt, params, outputBytes)
    }
}

/**
 * Leitor de digitais de mentira: "reconhece o dedo" sempre que [fingerAccepted] for verdadeiro.
 * Guarda a chave do cofre em memória, no lugar do Android Keystore.
 */
class FakeBiometrics(var availability: BiometricAvailability = BiometricAvailability.UNSUPPORTED) : BiometricUnlock {
    lateinit var settings: SettingsRepository
    var fingerAccepted = true
    var storedKey: ByteArray? = null
    var prompts = 0

    /** Com um valor, o pedido de digital fica aberto até ele ser completado (o dono ainda não tocou). */
    @Volatile var promptGate: CompletableDeferred<Unit>? = null

    /** Completado quando um pedido de digital chega e fica esperando o [promptGate]. */
    val promptOpened = CompletableDeferred<Unit>()

    override fun availability() = availability

    override suspend fun enroll(activity: Activity, vaultKey: ByteArray): BiometricEnrollResult {
        prompts++
        if (!fingerAccepted) return BiometricEnrollResult.Cancelled
        storedKey = vaultKey.copyOf()
        settings.saveBiometricBlob(BiometricBlob(byteArrayOf(1), byteArrayOf(1)))
        return BiometricEnrollResult.Enrolled
    }

    override suspend fun unlock(activity: Activity): BiometricUnlockResult {
        prompts++
        promptGate?.let { gate ->
            promptOpened.complete(Unit)
            gate.await()
        }
        val key = storedKey ?: return BiometricUnlockResult.Invalidated
        return if (fingerAccepted) BiometricUnlockResult.Unlocked(key.copyOf()) else BiometricUnlockResult.Cancelled
    }

    override suspend fun disable() {
        storedKey = null
        settings.clearBiometricBlob()
    }
}

/**
 * Provedor de documentos de mentira (o papel do Google Drive, do Nextcloud ou do armazenamento
 * local no seletor do sistema). Cada chave liga um defeito que um provedor real pode ter.
 */
class FakeDocuments : BackupDocuments {
    val contents = ConcurrentHashMap<Uri, ByteArray>()
    val persisted: MutableSet<Uri> = ConcurrentHashMap.newKeySet()
    val revoked: MutableSet<Uri> = ConcurrentHashMap.newKeySet()
    val deleted = CopyOnWriteArrayList<Uri>()
    val modes = CopyOnWriteArrayList<String>()

    /** Grava um byte trocado. */
    @Volatile var corruptsWrites = false

    /** Não trunca: se o conteúdo novo for menor, sobra o final do antigo. */
    @Volatile var ignoresTruncation = false

    /** Não deixa ler de volta. */
    @Volatile var unreadable = false

    /** Recusa o modo "wt". */
    @Volatile var rejectsTruncateMode = false

    /** Falha no meio da gravação. */
    @Volatile var failsWrites = false

    /**
     * Enquanto não for liberado, o provedor fica preso ao abrir o documento para gravar, e ignora a
     * interrupção da thread, como uma chamada de verdade a outro app que não responde.
     */
    @Volatile var hang: CountDownLatch? = null

    override fun openOutput(uri: Uri, mode: String): OutputStream {
        hang?.let { latch ->
            while (latch.count > 0) {
                try {
                    latch.await()
                } catch (_: InterruptedException) {
                    // Um provedor travado não devolve o controle só porque quem chamou desistiu.
                }
            }
        }
        if (uri in revoked) throw SecurityException("permissão revogada")
        if (mode == "wt" && rejectsTruncateMode) throw IllegalArgumentException("modo não suportado: $mode")
        modes += mode
        return object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (failsWrites) throw IOException("o provedor caiu no meio da gravação")
                super.write(b, off, len)
            }

            override fun close() {
                val written = toByteArray()
                if (corruptsWrites && written.isNotEmpty()) written[written.size / 2] = (written[written.size / 2].toInt() xor 1).toByte()
                val old = contents[uri] ?: ByteArray(0)
                contents[uri] =
                    if (ignoresTruncation && old.size > written.size) written + old.copyOfRange(written.size, old.size) else written
            }
        }
    }

    override fun openInput(uri: Uri): InputStream {
        if (uri in revoked) throw SecurityException("permissão revogada")
        if (unreadable) throw UnsupportedOperationException("este provedor não deixa ler")
        return ByteArrayInputStream(contents[uri] ?: throw FileNotFoundException(uri.toString()))
    }

    override fun delete(uri: Uri): Boolean {
        deleted += uri
        contents.remove(uri)
        return true
    }

    override fun displayName(uri: Uri): String = uri.lastPathSegment.orEmpty()

    override fun takePersistentAccess(uri: Uri) {
        if (uri in revoked) throw SecurityException("permissão revogada")
        persisted += uri
    }

    override fun releasePersistentAccess(uri: Uri) {
        persisted -= uri
    }

    override fun hasPersistentAccess(uri: Uri): Boolean = uri in persisted && uri !in revoked
}

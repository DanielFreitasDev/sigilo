package io.github.danielfreitasdev.sigilo.testing

import android.app.Activity
import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.data.BiometricBlob
import io.github.danielfreitasdev.sigilo.data.MonotonicClock
import io.github.danielfreitasdev.sigilo.data.SettingsRepository
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.security.BiometricEnrollResult
import io.github.danielfreitasdev.sigilo.security.BiometricUnlock
import io.github.danielfreitasdev.sigilo.security.BiometricUnlockResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
        val key = storedKey ?: return BiometricUnlockResult.Invalidated
        return if (fingerAccepted) BiometricUnlockResult.Unlocked(key.copyOf()) else BiometricUnlockResult.Cancelled
    }

    override suspend fun disable() {
        storedKey = null
        settings.clearBiometricBlob()
    }
}

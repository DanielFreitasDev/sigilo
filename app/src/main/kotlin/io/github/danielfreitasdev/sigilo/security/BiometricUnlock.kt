package io.github.danielfreitasdev.sigilo.security

import android.app.Activity

enum class BiometricAvailability {
    AVAILABLE,

    /** O aparelho tem leitor, mas nenhuma digital (ou rosto de classe forte) cadastrada. */
    NOT_ENROLLED,
    UNSUPPORTED
}

sealed interface BiometricEnrollResult {
    data object Enrolled : BiometricEnrollResult
    data object Cancelled : BiometricEnrollResult
    data class Failed(val message: String) : BiometricEnrollResult
}

sealed interface BiometricUnlockResult {
    class Unlocked(val vaultKey: ByteArray) : BiometricUnlockResult
    data object Cancelled : BiometricUnlockResult

    /**
     * A chave biométrica deixou de valer: uma digital nova foi cadastrada no aparelho ou a
     * biometria foi removida. É uma proteção do Android; o usuário entra com a senha mestra e
     * reativa a biometria.
     */
    data object Invalidated : BiometricUnlockResult
    data class Failed(val message: String) : BiometricUnlockResult
}

/**
 * Desbloqueio por biometria. A interface existe para os testes de tela trocarem o leitor de
 * digitais por um dublê; em produção a única implementação é [KeystoreBiometricUnlock].
 */
interface BiometricUnlock {
    fun availability(): BiometricAvailability

    /** Guarda [vaultKey] protegida pela biometria. Pede a digital para confirmar. */
    suspend fun enroll(activity: Activity, vaultKey: ByteArray): BiometricEnrollResult

    /** Pede a digital e devolve a chave do cofre. */
    suspend fun unlock(activity: Activity): BiometricUnlockResult

    suspend fun disable()
}

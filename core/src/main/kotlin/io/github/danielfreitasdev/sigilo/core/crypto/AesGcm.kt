package io.github.danielfreitasdev.sigilo.core.crypto

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM: cifra e, ao mesmo tempo, autentica. Se um único bit do texto cifrado ou dos dados
 * associados (AAD) for alterado, a decifragem falha em vez de devolver lixo.
 *
 * Cada mensagem usa um nonce aleatório de 96 bits, gravado na frente do texto cifrado. Com nonce
 * aleatório o limite seguro é de cerca de 2^32 mensagens por chave, inalcançável num cofre pessoal.
 */
internal object AesGcm {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** Devolve `nonce || texto cifrado || tag`. */
    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray, random: SecureRandom): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        cipher.updateAAD(aad)
        return nonce + cipher.doFinal(plaintext)
    }

    /** @throws AEADBadTagException se a chave estiver errada ou qualquer byte tiver sido alterado. */
    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        if (sealed.size < NONCE_BYTES + TAG_BYTES) throw AEADBadTagException("mensagem curta demais")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BYTES * 8, sealed, 0, NONCE_BYTES)
        )
        cipher.updateAAD(aad)
        return cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
    }
}

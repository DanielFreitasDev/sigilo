package io.github.danielfreitasdev.sigilo.core.crypto

import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * O cálculo do Argon2id (RFC 9106), o algoritmo recomendado hoje para senhas: exige muita memória
 * por tentativa, o que encarece ataques com GPU e ASIC.
 *
 * Há duas implementações do mesmo algoritmo, com resultado idêntico byte a byte: a nativa, em C,
 * usada pelo app (rápida), e a [BouncyCastleArgon2id], em Java puro (lenta no Android, mas roda em
 * qualquer JVM, inclusive nos testes).
 */
fun interface Argon2idFunction {
    fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray
}

/** Argon2id do Bouncy Castle. Referência para os testes e reserva se a biblioteca nativa faltar. */
object BouncyCastleArgon2id : Argon2idFunction {
    override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(params.memoryKiB)
            .withIterations(params.iterations)
            .withParallelism(params.parallelism)
            .withSalt(salt)
            .build()
        val generator = Argon2BytesGenerator()
        generator.init(parameters)
        return ByteArray(outputBytes).also { generator.generateBytes(password, it) }
    }
}

/** Transforma a senha digitada na chave que protege a chave do cofre. */
internal object PasswordKdf {
    /** U+FFFD (caractere de substituição) em UTF-8. */
    private val REPLACEMENT_UTF8 = byteArrayOf(0xEF.toByte(), 0xBF.toByte(), 0xBD.toByte())

    fun deriveKey(password: CharArray, salt: ByteArray, params: KdfParams, argon2: Argon2idFunction): ByteArray {
        val passwordBytes = encodePassword(password)
        try {
            return argon2.hash(passwordBytes, salt, params, AesGcm.KEY_BYTES)
        } finally {
            passwordBytes.fill(0)
        }
    }

    /**
     * Converte a senha para UTF-8. Senhas com acento passam antes pela normalização NFKC: "ã"
     * pode ser digitado como um caractere só ou como "a" + "~", e as duas formas precisam gerar
     * a mesma chave, senão o cofre não abriria em outro teclado.
     *
     * Um caractere surrogate solto (metade de um emoji, cortada no limite de tamanho do campo) não
     * tem forma UTF-8. Em vez de lançar, ele vira U+FFFD, sempre do mesmo jeito: nenhum cofre pôde
     * ser criado com uma senha assim, e as senhas válidas continuam gerando os mesmos bytes.
     */
    private fun encodePassword(password: CharArray): ByteArray {
        val isAscii = password.all { it.code < 128 }
        val chars: CharSequence =
            if (isAscii) {
                CharBuffer.wrap(
                    password
                )
            } else {
                Normalizer.normalize(CharBuffer.wrap(password), Normalizer.Form.NFKC)
            }
        val encoder = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
            .replaceWith(REPLACEMENT_UTF8)
        val encoded = encoder.encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(encoded.remaining())
        encoded.get(bytes)
        if (encoded.hasArray()) encoded.array().fill(0)
        return bytes
    }
}

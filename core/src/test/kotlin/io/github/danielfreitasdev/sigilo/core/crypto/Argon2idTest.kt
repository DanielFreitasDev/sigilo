package io.github.danielfreitasdev.sigilo.core.crypto

import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import org.junit.Test

class Argon2idTest {
    private val fast = KdfParams(memoryKiB = 1024, iterations = 1, parallelism = 1)

    @Test
    fun `reproduz o vetor de teste da implementacao de referencia do Argon2id`() {
        // phc-winner-argon2, test.c: argon2id v=19, m=65536, t=2, p=1, senha "password", sal "somesalt".
        val expected = "09316115d5cf24ed5a15a31a3ba326e5cf32edc24702987c02b6566f61913cf7"

        val hash = BouncyCastleArgon2id.hash(
            "password".toByteArray(),
            "somesalt".toByteArray(),
            KdfParams(65536, 2, 1),
            32
        )

        assertContentEquals(expected.hexToByteArray(), hash)
    }

    @Test
    fun `a mesma senha com sal diferente gera chave diferente`() {
        val password = "correct horse battery staple".toCharArray()

        val first = PasswordKdf.deriveKey(password, ByteArray(16) { 1 }, fast, BouncyCastleArgon2id)
        val second = PasswordKdf.deriveKey(password, ByteArray(16) { 2 }, fast, BouncyCastleArgon2id)

        assertFalse(first.contentEquals(second))
    }

    @Test
    fun `acento composto e decomposto geram a mesma chave`() {
        val salt = ByteArray(16) { 7 }
        val composed = "ação".toCharArray() // "ação" com "ç" e "ã" em um caractere cada
        val decomposed = "ação".toCharArray() // as mesmas letras como letra + acento

        assertContentEquals(
            PasswordKdf.deriveKey(composed, salt, fast, BouncyCastleArgon2id),
            PasswordKdf.deriveKey(decomposed, salt, fast, BouncyCastleArgon2id)
        )
    }

    @Test
    fun `nao altera a senha recebida e entrega ao algoritmo os bytes UTF-8 dela`() {
        val password = "s3nh@Mestra".toCharArray()
        var received: ByteArray? = null
        val spy = Argon2idFunction { bytes, _, _, size -> ByteArray(size).also { received = bytes.copyOf() } }

        PasswordKdf.deriveKey(password, ByteArray(16), fast, spy)

        assertContentEquals("s3nh@Mestra".toCharArray(), password)
        assertContentEquals("s3nh@Mestra".toByteArray(Charsets.UTF_8), received)
    }
}

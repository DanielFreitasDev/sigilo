package io.github.danielfreitasdev.sigilo.security

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import java.nio.ByteBuffer

/**
 * Argon2id pela implementação de referência em C (biblioteca argon2kt), usando vários núcleos.
 *
 * Medido no emulador: a versão em Java puro levava de 4 a 5 segundos para derivar a chave do
 * cofre; esta leva uma fração de segundo com os mesmos parâmetros. Como é o mesmo algoritmo, o
 * resultado é idêntico, o que os testes instrumentados conferem byte a byte.
 *
 * Se a biblioteca nativa não puder ser carregada (uma arquitetura de processador inesperada), cai
 * na versão em Java: mais lenta, mas o cofre continua abrindo.
 */
class NativeArgon2id : Argon2idFunction {
    private val native: Argon2Kt? = try {
        Argon2Kt()
    } catch (_: UnsatisfiedLinkError) {
        null
    }

    val isNative: Boolean get() = native != null

    override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
        val argon2 = native ?: return BouncyCastleArgon2id.hash(password, salt, params, outputBytes)
        // A biblioteca trabalha com memória fora da máquina virtual. Passando os nossos próprios
        // buffers (em vez de arrays, que ela copiaria por conta própria) dá para zerar a senha depois.
        val passwordBuffer = ByteBuffer.allocateDirect(password.size).put(password)
        val saltBuffer = ByteBuffer.allocateDirect(salt.size).put(salt)
        try {
            val result = argon2.hash(
                mode = Argon2Mode.ARGON2_ID,
                password = passwordBuffer,
                salt = saltBuffer,
                tCostInIterations = params.iterations,
                mCostInKibibyte = params.memoryKiB,
                parallelism = params.parallelism,
                hashLengthInBytes = outputBytes,
                version = Argon2Version.V13
            )
            // Os dois buffers da resposta são memória fora da máquina virtual com a chave derivada
            // (o hash bruto e a forma codificada "$argon2id$..."). Sem zerar, ficariam lá até a coleta.
            try {
                return result.rawHashAsByteArray()
            } finally {
                result.rawHash.wipe()
                result.encodedOutput.wipe()
            }
        } finally {
            passwordBuffer.wipe()
        }
    }

    private fun ByteBuffer.wipe() {
        if (isReadOnly) return
        clear()
        put(ByteArray(capacity()))
    }
}

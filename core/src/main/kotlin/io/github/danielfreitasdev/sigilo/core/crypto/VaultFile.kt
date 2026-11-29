package io.github.danielfreitasdev.sigilo.core.crypto

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

/** O arquivo não é um cofre do Sigilo, está truncado ou é de uma versão que este app não conhece. */
open class InvalidVaultFileException(message: String) : Exception(message)

/**
 * O arquivo é de uma versão do Sigilo mais nova que esta (formato ou conteúdo). Não está corrompido:
 * tratá-lo como danificado faria o app trocá-lo pela cópia anterior, ou apagar em silêncio os campos
 * que esta versão não conhece.
 */
class UnsupportedVaultVersionException(message: String) : InvalidVaultFileException(message)

/** A senha informada não abre este cofre. */
class WrongPasswordException : Exception("senha incorreta")

/** A chave está certa, mas o conteúdo foi alterado ou corrompido depois de gravado. */
class VaultIntegrityException : Exception("conteúdo do cofre adulterado ou corrompido")

/**
 * Cabeçalho do cofre: diz como derivar a chave da senha e guarda a chave do cofre embrulhada.
 * Não contém nada secreto em claro. Os bytes do cabeçalho entram como dados associados (AAD) na
 * cifragem do conteúdo, então adulterá-los invalida o arquivo inteiro.
 */
class VaultHeader internal constructor(
    internal val bytes: ByteArray,
    val kdfParams: KdfParams,
    internal val salt: ByteArray,
    internal val wrappedKey: ByteArray
) {
    /** Trecho do cabeçalho que autentica a chave embrulhada (tudo até o sal, inclusive). */
    internal val keyAad: ByteArray get() = bytes.copyOf(bytes.size - WRAPPED_KEY_FIELD_BYTES)

    internal companion object {
        const val WRAPPED_KEY_BYTES = AesGcm.NONCE_BYTES + AesGcm.KEY_BYTES + AesGcm.TAG_BYTES
        const val WRAPPED_KEY_FIELD_BYTES = Short.SIZE_BYTES + WRAPPED_KEY_BYTES
    }
}

class ParsedVaultFile internal constructor(val header: VaultHeader, internal val sealedPayload: ByteArray)

class NewVaultKey internal constructor(val header: VaultHeader, val vaultKey: ByteArray)

/**
 * Formato binário do cofre (versão 1), usado tanto no arquivo interno quanto no backup:
 *
 * ```
 * "SGLV" | versão (1) | KDF (1) | memória KiB (4) | iterações (4) | paralelismo (4)
 *        | tamanho do sal (1) | sal | tamanho (2) + chave do cofre embrulhada
 *        | conteúdo cifrado (nonce + texto cifrado + tag) até o fim do arquivo
 * ```
 *
 * Hierarquia de chaves: a senha mestra passa pelo Argon2id e vira a chave que embrulha a chave do
 * cofre (32 bytes aleatórios). É a chave do cofre que cifra o conteúdo. Assim a biometria pode
 * guardar a chave do cofre sem nunca conhecer a senha mestra.
 */
object VaultFile {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'G'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val KDF_ARGON2ID: Byte = 1
    private const val SALT_BYTES = 16

    /** Cria o cabeçalho de um cofre novo: sal e chave do cofre aleatórios, protegidos pela senha. */
    fun newHeader(password: CharArray, params: KdfParams, random: SecureRandom, argon2: Argon2idFunction): NewVaultKey {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val vaultKey = ByteArray(AesGcm.KEY_BYTES).also(random::nextBytes)
        val keyAad = ByteBuffer.allocate(MAGIC.size + 2 + 3 * Int.SIZE_BYTES + 1 + salt.size)
            .put(MAGIC).put(FORMAT_VERSION).put(KDF_ARGON2ID)
            .putInt(params.memoryKiB).putInt(params.iterations).putInt(params.parallelism)
            .put(salt.size.toByte()).put(salt)
            .array()
        val passwordKey = PasswordKdf.deriveKey(password, salt, params, argon2)
        val wrappedKey = try {
            AesGcm.seal(passwordKey, vaultKey, keyAad, random)
        } finally {
            passwordKey.fill(0)
        }
        val headerBytes = ByteBuffer.allocate(keyAad.size + VaultHeader.WRAPPED_KEY_FIELD_BYTES)
            .put(keyAad).putShort(wrappedKey.size.toShort()).put(wrappedKey)
            .array()
        return NewVaultKey(VaultHeader(headerBytes, params, salt, wrappedKey), vaultKey)
    }

    /** Lê a estrutura do arquivo sem decifrar nada. Toda entrada é tratada como não confiável. */
    fun parse(file: ByteArray): ParsedVaultFile {
        val buffer = ByteBuffer.wrap(file)
        try {
            val magic = ByteArray(MAGIC.size).also(buffer::get)
            if (!magic.contentEquals(MAGIC)) throw InvalidVaultFileException("não é um cofre do Sigilo")
            val version = buffer.get().toInt() and 0xFF
            if (version > FORMAT_VERSION) throw UnsupportedVaultVersionException("versão de formato mais nova: $version")
            if (version != FORMAT_VERSION.toInt()) throw InvalidVaultFileException("versão de formato inválida: $version")
            if (buffer.get() != KDF_ARGON2ID) throw InvalidVaultFileException("função de derivação desconhecida")
            val params =
                KdfParams(memoryKiB = buffer.getInt(), iterations = buffer.getInt(), parallelism = buffer.getInt())
            if (!params.isWithinSafeBounds) {
                throw InvalidVaultFileException(
                    "parâmetros de derivação fora do limite seguro"
                )
            }
            val saltSize = buffer.get().toInt()
            if (saltSize != SALT_BYTES) throw InvalidVaultFileException("tamanho de sal inesperado")
            val salt = ByteArray(saltSize).also(buffer::get)
            val wrappedSize = buffer.getShort().toInt()
            if (wrappedSize !=
                VaultHeader.WRAPPED_KEY_BYTES
            ) {
                throw InvalidVaultFileException("chave embrulhada inválida")
            }
            val wrappedKey = ByteArray(wrappedSize).also(buffer::get)
            val headerBytes = file.copyOf(buffer.position())
            val sealedPayload = ByteArray(buffer.remaining()).also(buffer::get)
            if (sealedPayload.size < AesGcm.NONCE_BYTES + AesGcm.TAG_BYTES) {
                throw InvalidVaultFileException("conteúdo truncado")
            }
            return ParsedVaultFile(VaultHeader(headerBytes, params, salt, wrappedKey), sealedPayload)
        } catch (_: BufferUnderflowException) {
            throw InvalidVaultFileException("arquivo truncado")
        }
    }

    /**
     * Recupera a chave do cofre a partir da senha. É a operação lenta (Argon2id).
     * @throws WrongPasswordException se a senha não for a deste cofre.
     */
    fun unwrapKey(header: VaultHeader, password: CharArray, argon2: Argon2idFunction): ByteArray {
        val passwordKey = PasswordKdf.deriveKey(password, header.salt, header.kdfParams, argon2)
        try {
            return AesGcm.open(passwordKey, header.wrappedKey, header.keyAad)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        } finally {
            passwordKey.fill(0)
        }
    }

    /** @throws VaultIntegrityException se a chave não for a deste arquivo ou o conteúdo foi alterado. */
    fun openPayload(parsed: ParsedVaultFile, vaultKey: ByteArray): ByteArray = try {
        AesGcm.open(vaultKey, parsed.sealedPayload, parsed.header.bytes)
    } catch (_: AEADBadTagException) {
        throw VaultIntegrityException()
    }

    /** Monta o arquivo completo: cabeçalho + conteúdo cifrado com um nonce novo. */
    fun seal(header: VaultHeader, vaultKey: ByteArray, payload: ByteArray, random: SecureRandom): ByteArray =
        header.bytes + AesGcm.seal(vaultKey, payload, header.bytes, random)
}

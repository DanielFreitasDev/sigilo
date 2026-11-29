package io.github.danielfreitasdev.sigilo.core.crypto

import java.security.SecureRandom
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class VaultFileTest {
    private val fast = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)
    private val random = SecureRandom()
    private val password = "senha mestra de teste".toCharArray()
    private val content = """{"entries":[{"title":"GLPI","password":"Tr0ub4dor&3"}]}""".toByteArray()

    private fun newFile(): Pair<NewVaultKey, ByteArray> {
        val created = VaultFile.newHeader(password, fast, random, BouncyCastleArgon2id)
        return created to VaultFile.seal(created.header, created.vaultKey, content, random)
    }

    @Test
    fun `abre com a senha correta e devolve o conteudo original`() {
        val (_, file) = newFile()

        val parsed = VaultFile.parse(file)
        val key = VaultFile.unwrapKey(parsed.header, password, BouncyCastleArgon2id)

        assertContentEquals(content, VaultFile.openPayload(parsed, key))
    }

    @Test
    fun `senha errada e recusada`() {
        val (_, file) = newFile()

        assertFailsWith<WrongPasswordException> {
            VaultFile.unwrapKey(
                VaultFile.parse(file).header,
                "senha mestra de testE".toCharArray(),
                BouncyCastleArgon2id
            )
        }
    }

    @Test
    fun `o arquivo nao contem o conteudo em claro`() {
        val (_, file) = newFile()
        val text = file.toString(Charsets.ISO_8859_1)

        assertFalse(text.contains("GLPI"))
        assertFalse(text.contains("Tr0ub4dor&3"))
    }

    @Test
    fun `gravar o mesmo conteudo duas vezes produz arquivos diferentes`() {
        val created = VaultFile.newHeader(password, fast, random, BouncyCastleArgon2id)

        val first = VaultFile.seal(created.header, created.vaultKey, content, random)
        val second = VaultFile.seal(created.header, created.vaultKey, content, random)

        assertFalse(first.contentEquals(second))
    }

    @Test
    fun `alterar qualquer byte do arquivo impede a abertura`() {
        val (created, file) = newFile()

        for (position in file.indices) {
            val tampered = file.copyOf().also { it[position] = (it[position].toInt() xor 0x01).toByte() }
            val failure = runCatching {
                // Usa a chave verdadeira: mesmo quem já tem a chave não pode aceitar arquivo adulterado.
                VaultFile.openPayload(VaultFile.parse(tampered), created.vaultKey)
            }.exceptionOrNull()
            assertTrue(
                failure is InvalidVaultFileException || failure is VaultIntegrityException,
                "byte $position adulterado: $failure"
            )
        }
    }

    @Test
    fun `alterar a chave embrulhada ou os parametros faz a senha deixar de abrir`() {
        val (_, file) = newFile()
        val headerSize = VaultFile.parse(file).header.bytes.size

        for (position in 0 until headerSize) {
            val tampered = file.copyOf().also { it[position] = (it[position].toInt() xor 0x01).toByte() }
            val failure = runCatching {
                val parsed = VaultFile.parse(tampered)
                VaultFile.openPayload(parsed, VaultFile.unwrapKey(parsed.header, password, BouncyCastleArgon2id))
            }.exceptionOrNull()
            assertTrue(
                failure is InvalidVaultFileException ||
                    failure is WrongPasswordException ||
                    failure is VaultIntegrityException,
                "cabeçalho adulterado no byte $position: $failure"
            )
        }
    }

    @Test
    fun `arquivo truncado em qualquer ponto e recusado sem estourar`() {
        val (created, file) = newFile()

        for (size in 0 until file.size) {
            val failure = runCatching {
                VaultFile.openPayload(VaultFile.parse(file.copyOf(size)), created.vaultKey)
            }.exceptionOrNull()
            assertTrue(
                failure is InvalidVaultFileException || failure is VaultIntegrityException,
                "truncado em $size bytes: $failure"
            )
        }
    }

    @Test
    fun `arquivo que nao e do Sigilo e recusado`() {
        assertFailsWith<InvalidVaultFileException> { VaultFile.parse("PK\u0003\u0004 um zip qualquer".toByteArray()) }
        assertFailsWith<InvalidVaultFileException> { VaultFile.parse(ByteArray(0)) }
    }

    @Test
    fun `versao de formato mais nova e recusada como versao nao suportada`() {
        val (_, file) = newFile()

        for (version in listOf(2, 0x7F, 0xFF)) {
            file[4] = version.toByte()
            assertFailsWith<UnsupportedVaultVersionException>("versão $version") { VaultFile.parse(file) }
        }
    }

    @Test
    fun `versao de formato zero e arquivo invalido e nao versao mais nova`() {
        val (_, file) = newFile()
        file[4] = 0

        val failure = assertFailsWith<InvalidVaultFileException> { VaultFile.parse(file) }
        assertFalse(failure is UnsupportedVaultVersionException)
    }

    @Test
    fun `parametros de derivacao abusivos sao recusados antes de gastar memoria`() {
        val (_, file) = newFile()
        // memória (bytes 6 a 9) = 2 GiB: um backup malicioso tentaria derrubar o app por falta de memória.
        file[6] = 0x00
        file[7] = 0x20
        file[8] = 0x00
        file[9] = 0x00

        assertFailsWith<InvalidVaultFileException> { VaultFile.parse(file) }
    }

    @Test
    fun `conteudo de um cofre nao abre com o cabecalho de outro`() {
        val (first, firstFile) = newFile()
        val (_, secondFile) = newFile()
        val headerSize = first.header.bytes.size
        val franken = firstFile.copyOf(headerSize) + secondFile.copyOfRange(headerSize, secondFile.size)

        assertFailsWith<VaultIntegrityException> { VaultFile.openPayload(VaultFile.parse(franken), first.vaultKey) }
    }
}

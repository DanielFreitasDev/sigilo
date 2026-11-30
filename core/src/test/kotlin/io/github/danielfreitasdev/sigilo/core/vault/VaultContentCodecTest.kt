package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test

class VaultContentCodecTest {
    private val content = VaultContent(
        entries = listOf(VaultEntry(id = "a", title = "Banco", password = "Senha#1", passwordSince = 1, createdAt = 1, updatedAt = 1))
    )

    /** Uma cópia dos bytes em claro, para montar entradas de teste (os originais são zerados). */
    private fun encoded(content: VaultContent): ByteArray = VaultContentCodec.withEncoded(content) { it.copyOf() }

    @Test
    fun `o que e codificado volta igual`() {
        assertEquals(content, VaultContentCodec.decode(encoded(content), ContentOrigin.IMPORTED))
    }

    @Test
    fun `os bytes em claro recebidos sao zerados depois de lidos`() {
        val payload = encoded(content)

        VaultContentCodec.decode(payload, ContentOrigin.LOCAL)

        assertTrue(payload.all { it == 0.toByte() })
    }

    @Test
    fun `os bytes em claro sao zerados mesmo quando o conteudo e recusado`() {
        val payload = """{"schemaVersion":1,"entries":[{"id":"","title":"Senha-secreta#1"}]}""".toByteArray()

        assertFailsWith<InvalidVaultFileException> { VaultContentCodec.decode(payload, ContentOrigin.IMPORTED) }

        assertTrue(payload.all { it == 0.toByte() })
    }

    @Test
    fun `a mensagem de erro nao repete o conteudo decifrado`() {
        val payload = """{"schemaVersion":1,"entries":[{"id":"a","title":"Banco","password":{"x":"Senha-secreta#1"}}]}""".toByteArray()

        val error = assertFailsWith<InvalidVaultFileException> { VaultContentCodec.decode(payload, ContentOrigin.IMPORTED) }

        assertTrue("Senha-secreta" !in error.message.orEmpty(), error.message)
    }

    @Test
    fun `os bytes em claro entregues para cifrar sao zerados depois de usados`() {
        lateinit var seen: ByteArray
        var hadContent = false

        val result = VaultContentCodec.withEncoded(content) { plain ->
            seen = plain
            hadContent = "Senha#1" in plain.toString(Charsets.UTF_8)
            plain.size
        }

        assertTrue(hadContent)
        assertEquals(result, seen.size)
        assertTrue(seen.all { it == 0.toByte() })
    }

    @Test
    fun `os bytes em claro sao zerados mesmo quando cifrar falha`() {
        lateinit var seen: ByteArray

        assertFailsWith<IllegalStateException> {
            VaultContentCodec.withEncoded(content) { plain ->
                seen = plain
                error("falha ao cifrar")
            }
        }

        assertTrue(seen.all { it == 0.toByte() })
    }

    private fun allocatedBy(block: () -> Unit): Long {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val before = threads.getThreadAllocatedBytes(Thread.currentThread().threadId())
        block()
        return threads.getThreadAllocatedBytes(Thread.currentThread().threadId()) - before
    }

    @Test
    fun `conteudo de fora cheio de lixo e lido sem gastar memoria com o lixo`() {
        // Um campo que o cofre não conhece, com milhões de elementos: 8 MiB de arquivo.
        val json = """{"schemaVersion":1,"lixo":[${"0,".repeat(4 * 1024 * 1024)}0],"entries":[]}"""
        val size = json.length.toLong()

        // Controle: montar a árvore genérica do JSON, como a leitura fazia antes, custa dezenas de
        // vezes o tamanho do arquivo. Com 16 MiB (o limite da restauração) isso esgotava a memória.
        val tree = allocatedBy { Json.parseToJsonElement(json) }
        assertTrue(tree > 10 * size, "a árvore alocou ${tree / size}x o arquivo")

        var entries = -1
        val direct = allocatedBy { entries = VaultContentCodec.decode(json.toByteArray(), ContentOrigin.IMPORTED).entries.size }

        assertEquals(0, entries)
        assertTrue(direct < 6 * size, "a leitura alocou ${direct / size}x o arquivo")
    }
}

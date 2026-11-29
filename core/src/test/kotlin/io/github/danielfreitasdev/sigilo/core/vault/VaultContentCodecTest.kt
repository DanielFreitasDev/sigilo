package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

class VaultContentCodecTest {
    private val content = VaultContent(
        entries = listOf(VaultEntry(id = "a", title = "Banco", password = "Senha#1", passwordSince = 1, createdAt = 1, updatedAt = 1))
    )

    @Test
    fun `o que e codificado volta igual`() {
        assertEquals(content, VaultContentCodec.decode(VaultContentCodec.encode(content), ContentOrigin.IMPORTED))
    }

    @Test
    fun `os bytes em claro recebidos sao zerados depois de lidos`() {
        val payload = VaultContentCodec.encode(content)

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
}

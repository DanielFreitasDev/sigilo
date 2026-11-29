package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.model.PasswordRecord
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Rede de proteção da compatibilidade: um cofre gravado pela versão 1.0.0, guardado byte a byte em
 * `fixtures/vault-1.0.0.sgl`, precisa continuar abrindo com todo o conteúdo. Se este teste quebrar,
 * cofres e backups reais de usuários deixariam de abrir.
 *
 * O arquivo foi criado com os parâmetros padrão do Argon2id (`KdfParams.DEFAULT`) e uma senha mestra
 * com acento e espaço, que passa pela normalização NFKC. Nunca regere este arquivo.
 */
class VaultCompatibilityTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = TestScope()
    private val master = "Coração de leão 2026"

    private val fixture: ByteArray = assertNotNull(
        javaClass.getResourceAsStream("/fixtures/vault-1.0.0.sgl")
    ).use { it.readBytes() }

    private fun millis(instant: String) = Instant.parse(instant).toEpochMilli()

    private val expected = listOf(
        VaultEntry(
            id = "c99d04f2-8807-4eb0-a4ed-dd617f2c1391",
            title = "Sistema do trabalho",
            username = "marina.souza",
            url = "https://intranet.exemplo.com.br",
            notes = "Troca obrigatória a cada 60 dias.\nNão reutilizar senhas.",
            password = "Terceira#Maçã3",
            passwordSince = millis("2026-05-10T08:15:00Z"),
            rotationDays = 60,
            history = listOf(
                PasswordRecord("Segunda#Pão2", since = millis("2026-03-11T10:30:00Z"), until = millis("2026-05-10T08:15:00Z")),
                PasswordRecord("Primeira#Ação1", since = millis("2026-01-10T09:00:00Z"), until = millis("2026-03-11T10:30:00Z"))
            ),
            createdAt = millis("2026-01-10T09:00:00Z"),
            updatedAt = millis("2026-05-10T08:15:00Z")
        ),
        VaultEntry(
            id = "c6b7bfbf-880e-43ce-bb09-5c69e1be7093",
            title = "E-mail pessoal",
            password = "s3nh@-simples",
            passwordSince = millis("2026-05-12T14:00:00Z"),
            createdAt = millis("2026-05-12T14:00:00Z"),
            updatedAt = millis("2026-05-12T14:00:00Z")
        )
    )

    private fun repository(name: String) = VaultRepository(
        storage = VaultStorage(folder.root.toPath().resolve(name)),
        dispatcher = StandardTestDispatcher(scope.testScheduler)
    )

    private fun entries(repository: VaultRepository) = assertIs<VaultState.Unlocked>(repository.state.value).entries

    @Test
    fun `cofre gravado pela 1_0_0 abre pelo desbloqueio com todo o conteudo`() = scope.runTest {
        val directory = Files.createDirectories(folder.root.toPath().resolve("aparelho"))
        Files.write(directory.resolve("vault.sgl"), fixture)
        val repository = repository("aparelho")
        repository.initialize()

        assertEquals(UnlockResult.Success(), repository.unlock(master.toCharArray()))

        assertEquals(expected, entries(repository))
        assertEquals(expected.map { it.history }, entries(repository).map { it.history })
        // Abrir não regrava nada: o arquivo da 1.0.0 continua idêntico.
        assertContentEquals(fixture, Files.readAllBytes(directory.resolve("vault.sgl")))
    }

    @Test
    fun `backup gravado pela 1_0_0 restaura com todo o conteudo`() = scope.runTest {
        val repository = repository("novo")
        repository.initialize()

        assertEquals(RestoreResult.Success(entryCount = 2), repository.restore(fixture, master.toCharArray()))

        assertEquals(expected, entries(repository))
        val reopened = repository("novo")
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(expected, entries(reopened))
    }
}

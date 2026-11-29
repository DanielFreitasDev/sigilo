package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = TestScope()
    private val clock = MutableClock(Instant.parse("2026-11-29T12:00:00Z"))
    private val master = "senha mestra do teste"

    /** Relógio que o teste adianta à mão, para trocas de senha terem datas diferentes. */
    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant(): Instant = now
        fun advanceDays(days: Long) {
            now = now.plusSeconds(days * 86_400)
        }
    }

    private fun repository(directory: Path = folder.root.toPath().resolve("cofre")) = VaultRepository(
        storage = VaultStorage(directory),
        dispatcher = StandardTestDispatcher(scope.testScheduler),
        clock = clock,
        // Parâmetros mínimos: o que se testa aqui é o comportamento do cofre, não o custo do Argon2id.
        kdfParams = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)
    )

    private val vaultFile: Path get() = folder.root.toPath().resolve("cofre/vault.sgl")
    private val backupFile: Path get() = folder.root.toPath().resolve("cofre/vault.bak")

    private fun entries(repository: VaultRepository): List<VaultEntry> = assertIs<VaultState.Unlocked>(repository.state.value).entries

    private suspend fun VaultRepository.addGlpi(password: String = "Primeira#1") =
        addEntry(EntryDetails(title = " GLPI ", username = "daniel", rotationDays = 60), password)

    @Test
    fun `primeiro uso nao tem cofre e criar deixa aberto e vazio`() = scope.runTest {
        val repository = repository()
        assertEquals(VaultState.Loading, repository.state.value)

        repository.initialize()
        assertEquals(VaultState.Missing, repository.state.value)

        repository.create(master.toCharArray())
        assertEquals(emptyList(), entries(repository))
        assertTrue(Files.exists(vaultFile))
    }

    @Test
    fun `nao cria um segundo cofre por cima do existente`() = scope.runTest {
        repository().create(master.toCharArray())

        assertFailsWith<IllegalStateException> { repository().create("outra".toCharArray()) }
    }

    @Test
    fun `o que foi salvo sobrevive a fechar e abrir o app`() = scope.runTest {
        val first = repository()
        first.create(master.toCharArray())
        val saved = first.addGlpi()

        val reopened = repository()
        reopened.initialize()
        assertEquals(VaultState.Locked, reopened.state.value)
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))

        assertEquals(listOf(saved), entries(reopened))
        assertEquals("GLPI", saved.title)
        assertEquals(clock.millis(), saved.passwordSince)
    }

    @Test
    fun `senha errada nao abre e trancar esconde o conteudo`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()

        repository.lock()
        assertEquals(VaultState.Locked, repository.state.value)
        assertEquals(UnlockResult.WrongPassword, repository.unlock("senha mestra do testE".toCharArray()))
        assertEquals(VaultState.Locked, repository.state.value)
        assertFailsWith<IllegalStateException> { repository.addGlpi() }
    }

    @Test
    fun `o arquivo em disco nao tem nome nem senha em claro`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi("SenhaSuperSecreta#77")

        val onDisk = Files.readAllBytes(vaultFile).toString(Charsets.ISO_8859_1)

        assertFalse(onDisk.contains("GLPI"))
        assertFalse(onDisk.contains("daniel"))
        assertFalse(onDisk.contains("SenhaSuperSecreta#77"))
        assertFalse(onDisk.contains(master))
    }

    @Test
    fun `trocar a senha de um item guarda a anterior no historico e persiste`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        val entry = repository.addGlpi("Primeira#1")
        val createdAt = clock.millis()

        clock.advanceDays(58)
        repository.changePassword(entry.id, "Segunda#2")
        clock.advanceDays(60)
        repository.changePassword(entry.id, "Terceira#3")

        val reopened = repository().also { it.unlock(master.toCharArray()) }
        val stored = entries(reopened).single()
        assertEquals("Terceira#3", stored.password)
        assertEquals(listOf("Segunda#2", "Primeira#1"), stored.history.map { it.password })
        assertEquals(createdAt, stored.history.last().since)
        assertEquals(stored.history.first().until, stored.passwordSince)
        assertNotNull(stored.reuseOf("Primeira#1"))
    }

    @Test
    fun `editar detalhes nao mexe na senha nem no historico`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        val entry = repository.addGlpi()
        repository.changePassword(entry.id, "Segunda#2")

        val updated = repository.updateDetails(
            entry.id,
            EntryDetails(title = "GLPI Detran", url = "sgd.exemplo", rotationDays = 90)
        )

        assertEquals("GLPI Detran", updated.title)
        assertEquals("", updated.username)
        assertEquals(90, updated.rotationDays)
        assertEquals("Segunda#2", updated.password)
        assertEquals(1, updated.history.size)
    }

    @Test
    fun `apaga um registro do historico e o item inteiro`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        val entry = repository.addGlpi("Primeira#1")
        repository.changePassword(entry.id, "Segunda#2")
        repository.changePassword(entry.id, "Terceira#3")

        val trimmed = repository.deleteHistoryRecord(entry.id, index = 0)
        assertEquals(listOf("Primeira#1"), trimmed.history.map { it.password })
        assertFailsWith<IllegalArgumentException> { repository.deleteHistoryRecord(entry.id, index = 5) }

        repository.deleteEntry(entry.id)
        assertEquals(emptyList(), entries(repository))
        assertFailsWith<NoSuchElementException> { repository.changePassword(entry.id, "Quarta#4") }
    }

    @Test
    fun `trocar a senha mestra invalida a antiga e a chave que a biometria guardava`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val oldKey = assertNotNull(repository.copyOfVaultKey())

        assertFalse(repository.changeMasterPassword("palpite errado".toCharArray(), "nova".toCharArray()))
        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))
        assertEquals(1, entries(repository).size)

        val reopened = repository()
        assertEquals(UnlockResult.WrongPassword, reopened.unlock(master.toCharArray()))
        assertEquals(UnlockResult.KeyRejected, reopened.unlockWithKey(oldKey))
        assertEquals(UnlockResult.Success(), reopened.unlock("nova senha mestra".toCharArray()))
        assertEquals(1, entries(reopened).size)
    }

    @Test
    fun `abre com a chave guardada pela biometria`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val key = assertNotNull(repository.copyOfVaultKey())
        repository.lock()
        assertEquals(null, repository.copyOfVaultKey())

        assertEquals(UnlockResult.Success(), repository.unlockWithKey(key))
        assertEquals(1, entries(repository).size)
        // O repositório trabalha com cópia: zerar a chave do chamador não pode derrubar a sessão.
        key.fill(0)
        repository.addEntry(EntryDetails("Outro"), "Senha#9")
        assertEquals(2, entries(repository().also { it.unlock(master.toCharArray()) }).size)
    }

    @Test
    fun `backup restaura tudo em um aparelho novo`() = scope.runTest {
        val phone = repository()
        phone.create(master.toCharArray())
        val entry = phone.addGlpi("Primeira#1")
        phone.changePassword(entry.id, "Segunda#2")
        val backup = phone.exportBackup()

        val newPhone = repository(folder.root.toPath().resolve("novo"))
        newPhone.initialize()
        assertEquals(RestoreResult.Success(entryCount = 1), newPhone.restore(backup, master.toCharArray()))

        assertEquals(entries(phone), entries(newPhone))
        val reopened = repository(folder.root.toPath().resolve("novo")).also { it.unlock(master.toCharArray()) }
        assertEquals(listOf("Primeira#1"), entries(reopened).single().history.map { it.password })
    }

    @Test
    fun `backup com senha errada ou arquivo invalido nao destroi o cofre atual`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val backup = repository.exportBackup()
        val before = Files.readAllBytes(vaultFile)

        assertEquals(RestoreResult.WrongPassword, repository.restore(backup, "errada".toCharArray()))
        assertEquals(
            RestoreResult.InvalidFile,
            repository.restore("isto não é um backup".toByteArray(), master.toCharArray())
        )
        assertEquals(
            RestoreResult.InvalidFile,
            repository.restore(backup.copyOf(backup.size - 3), master.toCharArray())
        )

        assertContentEquals(before, Files.readAllBytes(vaultFile))
        assertEquals(1, entries(repository).size)
    }

    @Test
    fun `arquivo principal corrompido e recuperado da versao anterior`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9") // a cópia anterior fica com 1 item
        Files.write(
            vaultFile,
            Files.readAllBytes(vaultFile).also {
                it[it.size - 1] = (it.last().toInt() xor 1).toByte()
            }
        )

        val reopened = repository()
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlock(master.toCharArray()))

        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
        // A recuperação regrava o principal: a próxima abertura já não depende da cópia.
        assertEquals(UnlockResult.Success(), repository().unlock(master.toCharArray()))
    }

    @Test
    fun `depois de trocar a senha mestra nem a copia anterior abre com a senha antiga`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray())

        // Pior caso: o principal some e só resta a cópia de segurança.
        Files.delete(vaultFile)

        assertEquals(UnlockResult.WrongPassword, repository().unlock(master.toCharArray()))
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), repository().unlock("nova senha mestra".toCharArray()))
    }

    @Test
    fun `cabecalho corrompido nao e confundido com senha errada`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        // Byte 40 fica dentro da chave embrulhada: sozinho, o principal responderia "senha errada".
        Files.write(vaultFile, Files.readAllBytes(vaultFile).also { it[40] = (it[40].toInt() xor 1).toByte() })

        val reopened = repository()
        assertEquals(UnlockResult.WrongPassword, reopened.unlock("palpite".toCharArray()))
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlock(master.toCharArray()))

        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
        // Depois de recuperar, principal e cópia voltam a ser bons.
        Files.delete(vaultFile)
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), repository().unlock(master.toCharArray()))
    }

    @Test
    fun `biometria tambem recorre a copia quando o principal esta corrompido`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        val key = assertNotNull(repository.copyOfVaultKey())
        Files.write(vaultFile, Files.readAllBytes(vaultFile).also { it[it.size - 1] = (it.last().toInt() xor 1).toByte() })

        val reopened = repository()

        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlockWithKey(key))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
    }

    @Test
    fun `alterar com o cofre trancado falha de forma reconhecivel`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        val entry = repository.addGlpi()
        repository.lock()

        assertFailsWith<VaultLockedException> { repository.changePassword(entry.id, "Outra#2") }
        assertFailsWith<VaultLockedException> { repository.exportBackup() }
    }

    @Test
    fun `principal e copia ilegiveis sao informados como cofre danificado`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        Files.write(vaultFile, ByteArray(40))
        Files.write(backupFile, "lixo".toByteArray())

        val reopened = repository()
        reopened.initialize()

        assertEquals(VaultState.Locked, reopened.state.value)
        assertEquals(UnlockResult.Damaged, reopened.unlock(master.toCharArray()))
    }

    @Test
    fun `senha errada com principal integro nao recorre a copia`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()

        assertEquals(UnlockResult.WrongPassword, repository().unlock("errada".toCharArray()))
    }

    @Test
    fun `apagar o cofre remove os arquivos e volta ao primeiro uso`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()

        repository.destroy()

        assertEquals(VaultState.Missing, repository.state.value)
        assertFalse(Files.exists(vaultFile))
        assertFalse(Files.exists(backupFile))
        val fresh = repository().also { it.initialize() }
        assertEquals(VaultState.Missing, fresh.state.value)
    }

    @Test
    fun `nao sobra arquivo temporario depois de gravar`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()

        val names = Files.list(vaultFile.parent).use { files -> files.map { it.fileName.toString() }.sorted().toList() }

        assertEquals(listOf("vault.bak", "vault.sgl"), names)
    }
}

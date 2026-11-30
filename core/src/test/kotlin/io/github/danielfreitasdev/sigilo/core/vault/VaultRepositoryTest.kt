package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.crypto.WrongPasswordException
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.model.Expiry
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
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

    // Parâmetros mínimos: o que se testa aqui é o comportamento do cofre, não o custo do Argon2id.
    private val fast = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)

    /** Chamado em cada ponto da gravação; os testes trocam para simular falha ou morte do processo. */
    private var fault: (WriteStep) -> Unit = {}

    /** O processo morreu: nada depois deste ponto roda, nem os tratamentos de exceção comuns. */
    private class SimulatedCrash : Error("morte simulada do processo")

    /** Argon2id espião: conta quantas derivações (as operações lentas) cada desbloqueio fez. */
    private class CountingArgon2 : Argon2idFunction {
        var calls = 0
        override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
            calls++
            return BouncyCastleArgon2id.hash(password, salt, params, outputBytes)
        }
    }

    private fun repository(directory: Path = folder.root.toPath().resolve("cofre"), argon2: Argon2idFunction = BouncyCastleArgon2id) =
        VaultRepository(
            storage = VaultStorage(directory) { step -> fault(step) },
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            clock = clock,
            kdfParams = fast,
            argon2 = argon2
        )

    /** Um arquivo de cofre que abre com [master] e traz exatamente [json] como conteúdo. */
    private fun fabricate(json: String): ByteArray {
        val random = SecureRandom()
        val created = VaultFile.newHeader(master.toCharArray(), fast, random, BouncyCastleArgon2id)
        return VaultFile.seal(created.header, created.vaultKey, json.toByteArray(), random)
    }

    private fun opensWith(file: Path, password: String): Boolean = try {
        VaultFile.unwrapKey(VaultFile.parse(Files.readAllBytes(file)).header, password.toCharArray(), BouncyCastleArgon2id)
        true
    } catch (_: WrongPasswordException) {
        false
    }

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
            EntryDetails(title = "Sistema do trabalho", url = "intranet.exemplo", rotationDays = 90)
        )

        assertEquals("Sistema do trabalho", updated.title)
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
    fun `senha errada com principal integro tambem tenta a copia e nao grava nada`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val main = Files.readAllBytes(vaultFile)
        val backup = Files.readAllBytes(backupFile)
        val counting = CountingArgon2()

        assertEquals(UnlockResult.WrongPassword, repository(argon2 = counting).unlock("errada".toCharArray()))

        // "Senha errada" no principal é indistinguível de chave embrulhada corrompida: a cópia é tentada.
        assertEquals(2, counting.calls)
        assertContentEquals(main, Files.readAllBytes(vaultFile))
        assertContentEquals(backup, Files.readAllBytes(backupFile))
    }

    @Test
    fun `morte do processo logo depois de gravar a troca de senha mestra nao ressuscita a senha antiga`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9") // a cópia fica com a senha mestra atual
        fault = { if (it == WriteStep.MAIN_REPLACED) throw SimulatedCrash() }

        assertFailsWith<SimulatedCrash> {
            repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray())
        }
        fault = {}

        // Sem a correção, a cópia antiga ainda estaria aqui e o desbloqueio abaixo a usaria.
        assertFalse(Files.exists(backupFile))
        assertEquals(UnlockResult.WrongPassword, repository().unlock(master.toCharArray()))
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock("nova senha mestra".toCharArray()))
        assertEquals(listOf("GLPI", "E-mail"), entries(reopened).map { it.title })
    }

    @Test
    fun `morte do processo logo depois de gravar a restauracao nao traz o cofre anterior de volta`() = scope.runTest {
        val other = repository(folder.root.toPath().resolve("outro"))
        other.create("senha do outro aparelho".toCharArray())
        other.addEntry(EntryDetails("Do backup"), "Backup#1")
        val backup = other.exportBackup()
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        fault = { if (it == WriteStep.MAIN_REPLACED) throw SimulatedCrash() }

        assertFailsWith<SimulatedCrash> { repository.restore(backup, "senha do outro aparelho".toCharArray()) }
        fault = {}

        assertEquals(UnlockResult.WrongPassword, repository().unlock(master.toCharArray()))
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock("senha do outro aparelho".toCharArray()))
        assertEquals(listOf("Do backup"), entries(reopened).map { it.title })
    }

    @Test
    fun `depois de trocar a senha mestra nem o principal nem a copia abrem com a senha antiga`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")

        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))

        assertFalse(opensWith(vaultFile, master))
        assertFalse(opensWith(backupFile, master))
        assertTrue(opensWith(vaultFile, "nova senha mestra"))
        assertTrue(opensWith(backupFile, "nova senha mestra"))
    }

    @Test
    fun `falha ao regravar a copia depois do principal nao desfaz a troca nem deixa copia velha`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        var mainReplaced = false
        fault = {
            if (it == WriteStep.MAIN_REPLACED) mainReplaced = true
            if (it == WriteStep.BACKUP_TEMP_WRITTEN && mainReplaced) throw IOException("disco cheio")
        }

        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))
        fault = {}

        val names = Files.list(vaultFile.parent).use { files -> files.map { it.fileName.toString() }.toList() }
        assertEquals(listOf("vault.sgl"), names)
        assertEquals(UnlockResult.WrongPassword, repository().unlock(master.toCharArray()))
        assertEquals(UnlockResult.Success(), repository().unlock("nova senha mestra".toCharArray()))
    }

    @Test
    fun `gravacao que falha depois de o arquivo novo estar no lugar deixa memoria e disco iguais`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        fault = { if (it == WriteStep.MAIN_REPLACED) throw IOException("falha depois do rename") }

        // O arquivo novo já está em disco: a troca vale, e a memória passa a usar a chave nova.
        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))
        fault = {}
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")

        // Se a memória tivesse ficado com o cabeçalho antigo, esta gravação teria trazido a senha antiga de volta.
        assertEquals(UnlockResult.WrongPassword, repository().unlock(master.toCharArray()))
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock("nova senha mestra".toCharArray()))
        assertEquals(2, entries(reopened).size)
    }

    @Test
    fun `cofre e copia de versao de formato mais nova ficam intactos`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        val key = assertNotNull(repository.copyOfVaultKey())
        val newer = Files.readAllBytes(vaultFile).also { it[4] = 2 }
        val newerBackup = Files.readAllBytes(backupFile).also { it[4] = 2 }
        Files.write(vaultFile, newer)
        Files.write(backupFile, newerBackup)

        assertEquals(UnlockResult.NewerVersion, repository().unlock(master.toCharArray()))
        assertEquals(UnlockResult.NewerVersion, repository().unlockWithKey(key))
        assertEquals(RestoreResult.NewerVersion, repository.restore(newer, master.toCharArray()))

        assertContentEquals(newer, Files.readAllBytes(vaultFile))
        assertContentEquals(newerBackup, Files.readAllBytes(backupFile))
    }

    @Test
    fun `byte de versao corrompido no principal e recuperado pela copia integra`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        // O byte de versão é lido antes de qualquer autenticação: um bit trocado ali não pode
        // trancar o dono do lado de fora enquanto a cópia anterior abre.
        Files.write(vaultFile, Files.readAllBytes(vaultFile).also { it[4] = 3 })

        val reopened = repository()
        assertEquals(UnlockResult.WrongPassword, reopened.unlock("senha errada".toCharArray()))
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlock(master.toCharArray()))

        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
        assertTrue(opensWith(vaultFile, master))
    }

    @Test
    fun `conteudo de versao mais nova nao e aberto nem regravado`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        // Uma versão futura com um campo que esta não conhece: abrir e regravar o apagaria.
        val newer = fabricate("""{"schemaVersion":2,"entries":[],"campoDoFuturo":"valor"}""")
        Files.write(vaultFile, newer)
        val backup = Files.readAllBytes(backupFile)

        assertEquals(UnlockResult.NewerVersion, repository().unlock(master.toCharArray()))
        assertEquals(RestoreResult.NewerVersion, repository.restore(newer, master.toCharArray()))

        assertContentEquals(newer, Files.readAllBytes(vaultFile))
        assertContentEquals(backup, Files.readAllBytes(backupFile))
        assertEquals(2, entries(repository).size)
    }

    @Test
    fun `chave biometrica de tamanho errado e recusada sem derrubar o app`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val key = assertNotNull(repository.copyOfVaultKey())
        repository.lock()

        // 16 bytes da chave verdadeira seriam uma chave AES-128 válida para a JVM.
        for (size in listOf(0, 16, 20, 33)) {
            assertEquals(UnlockResult.KeyRejected, repository.unlockWithKey(key.copyOf(size)), "chave de $size bytes")
            assertEquals(VaultState.Locked, repository.state.value)
        }
        assertEquals(UnlockResult.Success(), repository.unlockWithKey(key))
    }

    @Test
    fun `arquivo com dois itens de mesmo id e recusado`() = scope.runTest {
        val entry = VaultEntry(id = "repetido", title = "A", password = "a#1", passwordSince = 1, createdAt = 1, updatedAt = 1)
        val json = kotlinx.serialization.json.Json.encodeToString(
            VaultContent.serializer(),
            VaultContent(entries = listOf(entry, entry.copy(title = "B")))
        )
        val duplicated = fabricate(json)

        val repository = repository(folder.root.toPath().resolve("novo"))
        repository.initialize()
        assertEquals(RestoreResult.InvalidFile, repository.restore(duplicated, master.toCharArray()))

        Files.createDirectories(vaultFile.parent)
        Files.write(vaultFile, duplicated)
        assertEquals(UnlockResult.Damaged, repository().unlock(master.toCharArray()))
    }

    @Test
    fun `revisao sobe a cada gravacao bem sucedida e so nelas`() = scope.runTest {
        val other = repository(folder.root.toPath().resolve("outro"))
        other.create(master.toCharArray())
        val backup = other.exportBackup()
        val repository = repository()
        assertEquals(0L, repository.revision.value)

        repository.create(master.toCharArray())
        assertEquals(1L, repository.revision.value)
        val entry = repository.addGlpi()
        repository.changePassword(entry.id, "Segunda#2")
        assertEquals(3L, repository.revision.value)

        fault = { if (it == WriteStep.BACKUP_TEMP_WRITTEN) throw IOException("disco cheio") }
        assertFailsWith<IOException> { repository.addEntry(EntryDetails("E-mail"), "Senha#9") }
        fault = {}
        assertEquals(3L, repository.revision.value)
        assertFalse(repository.changeMasterPassword("errada".toCharArray(), "nova".toCharArray()))
        assertEquals(3L, repository.revision.value)

        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))
        assertEquals(4L, repository.revision.value)
        assertEquals(RestoreResult.Success(entryCount = 0), repository.restore(backup, master.toCharArray()))
        assertEquals(5L, repository.revision.value)
        repository.lock()
        repository.unlock(master.toCharArray())
        assertEquals(5L, repository.revision.value)
    }

    @Test
    fun `arquivo guardado devolve os bytes de disco com o cofre aberto ou trancado`() = scope.runTest {
        val repository = repository()
        repository.initialize()
        assertNull(repository.storedFile())

        repository.create(master.toCharArray())
        repository.addGlpi()
        assertContentEquals(Files.readAllBytes(vaultFile), repository.storedFile())

        repository.lock()
        val locked = assertNotNull(repository.storedFile())
        assertContentEquals(Files.readAllBytes(vaultFile), locked)
        // É o próprio backup: restaura em outro aparelho com a senha mestra.
        val newPhone = repository(folder.root.toPath().resolve("novo"))
        assertEquals(RestoreResult.Success(entryCount = 1), newPhone.restore(locked, master.toCharArray()))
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

    private fun corruptLastByte(file: Path) = Files.write(
        file,
        Files.readAllBytes(file).also {
            it[it.size - 1] =
                (it.last().toInt() xor 1).toByte()
        }
    )

    private fun fileNames(): List<String> = Files.list(vaultFile.parent).use { files ->
        files.map { it.fileName.toString() }.sorted().toList()
    }

    @Test
    fun `morte do processo durante a recuperacao pela copia nao perde o cofre`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        corruptLastByte(vaultFile)
        fault = { if (it == WriteStep.MAIN_ABOUT_TO_BE_REPLACED) throw SimulatedCrash() }

        assertFailsWith<SimulatedCrash> { repository().unlock(master.toCharArray()) }
        fault = {}

        // A cópia é a única versão boa até o principal ser trocado: ela tem de estar lá, e abrir.
        assertTrue(Files.exists(backupFile))
        val reopened = repository()
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
    }

    @Test
    fun `falha de gravacao durante a recuperacao pela copia deixa a copia para a proxima tentativa`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        corruptLastByte(vaultFile)
        fault = { if (it == WriteStep.MAIN_ABOUT_TO_BE_REPLACED) throw IOException("erro de E/S ao trocar o arquivo") }

        val failing = repository()
        assertFailsWith<IOException> { failing.unlock(master.toCharArray()) }
        assertEquals(VaultState.Loading, failing.state.value)
        fault = {}

        val reopened = repository()
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
    }

    @Test
    fun `recuperacao pela copia conserta o principal e deixa a copia como estava`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        val backup = Files.readAllBytes(backupFile)
        corruptLastByte(vaultFile)

        assertEquals(UnlockResult.Success(recoveredFromBackup = true), repository().unlock(master.toCharArray()))

        assertContentEquals(backup, Files.readAllBytes(backupFile))
        assertEquals(listOf("vault.bak", "vault.sgl"), fileNames())
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
    }

    @Test
    fun `morte do processo antes de gravar a troca de senha mestra deixa a senha antiga valendo sozinha`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        fault = { if (it == WriteStep.MAIN_ABOUT_TO_BE_REPLACED) throw SimulatedCrash() }

        assertFailsWith<SimulatedCrash> {
            repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray())
        }
        fault = {}

        // A troca não aconteceu: vale a senha antiga, com o conteúdo inteiro, e a nova não abre nada.
        assertFalse(Files.exists(backupFile))
        assertEquals(UnlockResult.WrongPassword, repository().unlock("nova senha mestra".toCharArray()))
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI", "E-mail"), entries(reopened).map { it.title })
    }

    @Test
    fun `morte do processo antes de gravar uma alteracao comum deixa o cofre como estava`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        fault = { if (it == WriteStep.MAIN_ABOUT_TO_BE_REPLACED) throw SimulatedCrash() }

        assertFailsWith<SimulatedCrash> { repository.addEntry(EntryDetails("E-mail"), "Senha#9") }
        fault = {}

        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
    }

    @Test
    fun `pedido de trancar que chega durante o desbloqueio por senha mantem o cofre trancado`() = scope.runTest {
        repository().create(master.toCharArray())
        val repository = repository()
        repository.initialize()

        // O desbloqueio já começou (está esperando a vez de derivar a chave) quando a tela apaga.
        val unlocking = async(start = CoroutineStart.UNDISPATCHED) { repository.unlock(master.toCharArray()) }
        repository.lock()

        assertEquals(UnlockResult.Interrupted, unlocking.await())
        assertEquals(VaultState.Locked, repository.state.value)
        assertNull(repository.copyOfVaultKey())
        // Pedido novo, feito depois de trancar, abre normalmente.
        assertEquals(UnlockResult.Success(), repository.unlock(master.toCharArray()))
    }

    @Test
    fun `pedido de trancar que chega durante o desbloqueio por biometria mantem o cofre trancado`() = scope.runTest {
        val first = repository()
        first.create(master.toCharArray())
        val key = assertNotNull(first.copyOfVaultKey())
        val repository = repository()
        repository.initialize()

        val unlocking = async(start = CoroutineStart.UNDISPATCHED) { repository.unlockWithKey(key) }
        repository.lock()

        assertEquals(UnlockResult.Interrupted, unlocking.await())
        assertEquals(VaultState.Locked, repository.state.value)
    }

    @Test
    fun `pedido de trancar durante a recuperacao pela copia nao grava nada e mantem o cofre trancado`() = scope.runTest {
        val first = repository()
        first.create(master.toCharArray())
        first.addGlpi()
        first.addEntry(EntryDetails("E-mail"), "Senha#9")
        corruptLastByte(vaultFile)
        val damaged = Files.readAllBytes(vaultFile)
        val repository = repository()
        repository.initialize()

        val unlocking = async(start = CoroutineStart.UNDISPATCHED) { repository.unlock(master.toCharArray()) }
        repository.lock()

        assertEquals(UnlockResult.Interrupted, unlocking.await())
        assertEquals(VaultState.Locked, repository.state.value)
        assertContentEquals(damaged, Files.readAllBytes(vaultFile))
        assertEquals(UnlockResult.Success(recoveredFromBackup = true), repository.unlock(master.toCharArray()))
    }

    @Test
    fun `copia de seguranca de outro cofre e trocada pela do cofre atual ao abrir`() = scope.runTest {
        // Estado que a 1.0.0 deixava ao morrer no meio da troca de senha mestra: o principal já na
        // senha nova e a cópia ainda abrindo com a antiga.
        val old = repository(folder.root.toPath().resolve("antigo"))
        old.create("senha mestra antiga".toCharArray())
        old.addEntry(EntryDetails("Conteúdo antigo"), "Velha#1")
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        Files.copy(folder.root.toPath().resolve("antigo/vault.sgl"), backupFile, StandardCopyOption.REPLACE_EXISTING)
        assertTrue(opensWith(backupFile, "senha mestra antiga"))
        val main = Files.readAllBytes(vaultFile)

        assertEquals(UnlockResult.Success(), repository().unlock(master.toCharArray()))

        assertContentEquals(main, Files.readAllBytes(vaultFile))
        assertContentEquals(main, Files.readAllBytes(backupFile))
        assertEquals(UnlockResult.WrongPassword, repository().unlock("senha mestra antiga".toCharArray()))
        assertContentEquals(main, Files.readAllBytes(vaultFile))
    }

    @Test
    fun `copia de seguranca ilegivel e refeita ao abrir o cofre`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        Files.write(backupFile, "lixo".toByteArray())

        assertEquals(UnlockResult.Success(), repository().unlock(master.toCharArray()))

        assertContentEquals(Files.readAllBytes(vaultFile), Files.readAllBytes(backupFile))
    }

    @Test
    fun `abrir o cofre nao regrava a copia de seguranca do mesmo cofre`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        repository.addEntry(EntryDetails("E-mail"), "Senha#9")
        val main = Files.readAllBytes(vaultFile)
        val backup = Files.readAllBytes(backupFile)
        assertFalse(main.contentEquals(backup))

        assertEquals(UnlockResult.Success(), repository().unlock(master.toCharArray()))

        assertContentEquals(main, Files.readAllBytes(vaultFile))
        assertContentEquals(backup, Files.readAllBytes(backupFile))
    }

    @Test
    fun `restaurar gera sal e chave novos e usa o custo de derivacao deste aparelho`() = scope.runTest {
        // Backup fabricado com o custo mínimo aceito e com uma chave do cofre que o autor conhece.
        val cheapest = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)
        val stronger = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB * 2, iterations = 2, parallelism = 1)
        val other = VaultRepository(
            storage = VaultStorage(folder.root.toPath().resolve("outro")),
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            clock = clock,
            kdfParams = cheapest
        )
        other.create(master.toCharArray())
        other.addEntry(EntryDetails("Do backup"), "Backup#1")
        val backup = assertNotNull(other.storedFile())
        val backupKey = assertNotNull(other.copyOfVaultKey())
        val repository = VaultRepository(
            storage = VaultStorage(folder.root.toPath().resolve("cofre")),
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            clock = clock,
            kdfParams = stronger
        )

        assertEquals(RestoreResult.Success(entryCount = 1), repository.restore(backup, master.toCharArray()))

        val restoredHeader = VaultFile.parse(Files.readAllBytes(vaultFile)).header
        val backupHeader = VaultFile.parse(backup).header
        assertEquals(stronger, restoredHeader.kdfParams)
        assertFalse(restoredHeader.salt.contentEquals(backupHeader.salt))
        assertFalse(assertNotNull(repository.copyOfVaultKey()).contentEquals(backupKey))
        // A chave do backup não abre o cofre restaurado; a senha mestra do backup, sim.
        repository.lock()
        assertEquals(UnlockResult.KeyRejected, repository.unlockWithKey(backupKey))
        assertEquals(UnlockResult.Success(), repository.unlock(master.toCharArray()))
        assertEquals(listOf("Do backup"), entries(repository).map { it.title })
        assertTrue(opensWith(backupFile, master))
    }

    private fun entryJson(
        id: String = "a",
        title: String = "Banco",
        password: String = "Senha#1",
        rotationDays: Int = 0,
        history: String = "[]"
    ) = """{"id":"$id","title":"$title","password":"$password","passwordSince":1,"rotationDays":$rotationDays,""" +
        """"history":$history,"createdAt":1,"updatedAt":1}"""

    @Test
    fun `backup fabricado com item fora do que o app grava e recusado inteiro`() = scope.runTest {
        val forged = mapOf(
            "identificador vazio" to entryJson(id = ""),
            "identificador só com espaços" to entryJson(id = "  "),
            "nome vazio" to entryJson(title = ""),
            "nome só com espaços" to entryJson(title = "   "),
            "senha vazia" to entryJson(password = ""),
            "validade negativa" to entryJson(rotationDays = -5),
            "validade acima do máximo" to entryJson(rotationDays = EntryDetails.MAX_ROTATION_DAYS + 1),
            "validade gigante" to entryJson(rotationDays = Int.MAX_VALUE),
            "senha vazia no histórico" to entryJson(history = """[{"password":"","since":1,"until":2}]""")
        )

        for ((what, entry) in forged) {
            val repository = repository(folder.root.toPath().resolve("novo-${forged.keys.indexOf(what)}"))
            val backup = fabricate("""{"schemaVersion":1,"entries":[${entryJson(id = "bom")},$entry]}""")

            assertEquals(RestoreResult.InvalidFile, repository.restore(backup, master.toCharArray()), what)
            assertNull(repository.storedFile(), what)
        }
    }

    @Test
    fun `backup fabricado com versao de conteudo zero ou negativa e recusado`() = scope.runTest {
        for (version in listOf(0, -7)) {
            val repository = repository(folder.root.toPath().resolve("novo$version"))
            val backup = fabricate("""{"schemaVersion":$version,"entries":[${entryJson()}]}""")

            assertEquals(RestoreResult.InvalidFile, repository.restore(backup, master.toCharArray()))
            assertNull(repository.storedFile())
        }
    }

    @Test
    fun `backup gravado pelo proprio app passa pela conferencia da restauracao com o historico inteiro`() = scope.runTest {
        val other = repository(folder.root.toPath().resolve("outro"))
        other.create(master.toCharArray())
        val entry = other.addGlpi()
        clock.advanceDays(60)
        other.changePassword(entry.id, "Segunda#2")
        other.addEntry(EntryDetails("Sem validade", notes = "linha 1\nlinha 2"), "Outra#3")
        val backup = assertNotNull(other.storedFile())
        val repository = repository()

        assertEquals(RestoreResult.Success(entryCount = 2), repository.restore(backup, master.toCharArray()))

        val restored = entries(repository)
        assertEquals(entries(other), restored)
        assertEquals(listOf("Primeira#1"), restored.first().history.map { it.password })
    }

    @Test
    fun `cofre deste aparelho com valores estranhos continua abrindo e nao quebra os calculos`() = scope.runTest {
        // Um cofre que já está no aparelho nunca é recusado por conteúdo: seria trancar o dono para fora.
        val strange = """{"schemaVersion":0,"entries":[
            {"id":"","title":" ","password":"","passwordSince":${Long.MAX_VALUE - 10},"rotationDays":1,"createdAt":1,"updatedAt":1},
            {"id":"b","title":"B","password":"x","passwordSince":${Long.MIN_VALUE},"rotationDays":${Int.MAX_VALUE},"createdAt":1,"updatedAt":1},
            {"id":"c","title":"C","password":"x","passwordSince":5,"rotationDays":-5,"createdAt":1,"updatedAt":1,
             "history":[{"password":"","since":9,"until":3}]}
        ]}"""
        Files.createDirectories(vaultFile.parent)
        Files.write(vaultFile, fabricate(strange))
        val repository = repository()

        assertEquals(UnlockResult.Success(), repository.unlock(master.toCharArray()))

        val now = clock.millis()
        val (first, second, third) = entries(repository)
        assertIs<Expiry.Valid>(first.expiry(now))
        assertTrue(assertIs<Expiry.Valid>(second.expiry(now)).daysLeft > 0)
        assertEquals(Expiry.None, third.expiry(now))
        assertNull(third.reuseOf("nunca usada"))
    }

    @Test
    fun `conferir a senha mestra diz se e a atual sem mudar nada`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        val main = Files.readAllBytes(vaultFile)
        val revision = repository.revision.value

        assertTrue(repository.verifyMasterPassword(master.toCharArray()))
        assertFalse(repository.verifyMasterPassword("outra senha".toCharArray()))
        assertFalse(repository.verifyMasterPassword(CharArray(0)))

        assertContentEquals(main, Files.readAllBytes(vaultFile))
        assertEquals(revision, repository.revision.value)
        assertEquals(1, entries(repository).size)
    }

    @Test
    fun `conferir a senha mestra acompanha a troca e exige o cofre aberto`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        assertTrue(repository.changeMasterPassword(master.toCharArray(), "nova senha mestra".toCharArray()))

        assertFalse(repository.verifyMasterPassword(master.toCharArray()))
        assertTrue(repository.verifyMasterPassword("nova senha mestra".toCharArray()))

        repository.lock()
        assertFailsWith<VaultLockedException> { repository.verifyMasterPassword("nova senha mestra".toCharArray()) }
    }

    @Test
    fun `texto com metade de um emoji e gravado como aparece na tela`() = scope.runTest {
        // O campo corta o texto em 128 posições e pode partir um emoji ao meio. Essa metade não tem
        // forma em UTF-8: antes, o disco guardava "?" e a tela continuava mostrando outra coisa.
        val half = "\uD83D"
        val repository = repository()
        repository.create(master.toCharArray())

        val added = repository.addEntry(EntryDetails("Banco$half", username = "maria$half", notes = "nota$half"), "Senha#1$half")
        val changed = repository.changePassword(added.id, "Outra#2$half")

        assertEquals("Banco\uFFFD", added.title)
        assertEquals("Senha#1\uFFFD", added.password)
        assertEquals("Outra#2\uFFFD", changed.password)
        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(entries(repository), entries(reopened))
        assertEquals(listOf("Senha#1\uFFFD"), entries(reopened).single().history.map { it.password })
    }

    @Test
    fun `copia de seguranca que nao se deixa ler nao impede de abrir o principal integro`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        // Erro de leitura que não é "arquivo inexistente": no lugar da cópia há um diretório.
        Files.deleteIfExists(backupFile)
        Files.createDirectory(backupFile)

        val reopened = repository()
        assertEquals(UnlockResult.Success(), reopened.unlock(master.toCharArray()))
        assertEquals(listOf("GLPI"), entries(reopened).map { it.title })
        reopened.lock()
        assertEquals(UnlockResult.Success(), reopened.unlockWithKey(assertNotNull(repository.copyOfVaultKey())))
    }

    @Test
    fun `senha errada com a copia de seguranca ilegivel continua sendo senha errada`() = scope.runTest {
        val repository = repository()
        repository.create(master.toCharArray())
        repository.addGlpi()
        Files.deleteIfExists(backupFile)
        Files.createDirectory(backupFile)

        // "Erro de armazenamento" aqui tiraria a tentativa da contagem do freio contra palpites.
        assertEquals(UnlockResult.WrongPassword, repository().unlock("um palpite errado".toCharArray()))
    }

    @Test
    fun `pedido de trancar feito depois de o chamador anotar a contagem impede o cofre de abrir`() = scope.runTest {
        val first = repository()
        first.create(master.toCharArray())
        val key = assertNotNull(first.copyOfVaultKey())
        val repository = repository()
        repository.initialize()

        // A tela anota a contagem, grava a tentativa (ou espera a digital) e só então chama o
        // desbloqueio. A tela apaga nesse meio-tempo.
        val noted = repository.lockRequestCount
        repository.lock()

        assertEquals(UnlockResult.Interrupted, repository.unlock(master.toCharArray(), noted))
        assertEquals(UnlockResult.Interrupted, repository.unlockWithKey(key, noted))
        assertEquals(VaultState.Locked, repository.state.value)
        // Sem pedido de trancar no meio, a mesma chamada abre.
        assertEquals(UnlockResult.Success(), repository.unlock(master.toCharArray(), repository.lockRequestCount))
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

package io.github.danielfreitasdev.sigilo.core.vault

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE

/** Pontos de uma gravação em que os testes simulam falha ou morte do processo. */
internal enum class WriteStep {
    /** O arquivo novo acabou de assumir o lugar de `vault.sgl`. */
    MAIN_REPLACED,

    /** A cópia de segurança nova foi escrita no temporário e está para assumir `vault.bak`. */
    BACKUP_TEMP_WRITTEN
}

/**
 * Grava o cofre em disco de forma atômica: ou a versão nova fica inteira, ou a antiga continua
 * intacta. Um arquivo de senhas pela metade (bateria acabou no meio da gravação) seria perda total.
 *
 * A versão anterior é mantida em `vault.bak` como rede de segurança contra corrupção do arquivo
 * principal. A cópia também é gravada de forma atômica (temporário próprio, sincronizado e
 * renomeado), então nunca fica pela metade.
 */
class VaultStorage internal constructor(private val directory: Path, private val reached: (WriteStep) -> Unit) {
    constructor(directory: Path) : this(directory, {})

    private val main: Path = directory.resolve("vault.sgl")
    private val backup: Path = directory.resolve("vault.bak")
    private val temp: Path = directory.resolve("vault.tmp")
    private val backupTemp: Path = directory.resolve("vault.bak.tmp")

    fun exists(): Boolean = Files.exists(main) || Files.exists(backup)

    fun read(): ByteArray? = readOrNull(main)

    fun readBackup(): ByteArray? = readOrNull(backup)

    /**
     * @param keepPrevious `true` no dia a dia: a versão anterior vira a cópia de segurança. `false`
     * quando a versão anterior não pode sobreviver (troca de senha mestra ou restauração: ela ainda
     * abriria com a senha antiga) ou não presta (estava corrompida): a cópia passa a ser igual ao
     * arquivo novo.
     *
     * Com `false`, a cópia antiga é apagada ANTES de o arquivo novo assumir o lugar. Se o processo
     * morresse entre os dois passos com a cópia antiga ainda lá, o próximo desbloqueio com a senha
     * antiga veria "senha errada" no principal, abriria a cópia e a gravaria por cima: a troca de
     * senha seria desfeita em silêncio.
     */
    fun write(bytes: ByteArray, keepPrevious: Boolean = true) {
        Files.createDirectories(directory)
        writeDurably(temp, bytes)
        if (keepPrevious) {
            readOrNull(main)?.let(::replaceBackup)
        } else {
            Files.deleteIfExists(backupTemp)
            Files.deleteIfExists(backup)
            syncDirectory()
        }
        Files.move(temp, main, ATOMIC_MOVE, REPLACE_EXISTING)
        syncDirectory()
        reached(WriteStep.MAIN_REPLACED)
        if (!keepPrevious) refreshBackupAfterMain(bytes)
    }

    fun delete() {
        Files.deleteIfExists(main)
        Files.deleteIfExists(backup)
        Files.deleteIfExists(temp)
        Files.deleteIfExists(backupTemp)
    }

    /**
     * O cofre já está gravado; a cópia é só rede de segurança. Se ela falhar, a operação não pode
     * falhar junto (o chamador acharia que nada foi salvo), e o que sobra é ficar sem cópia, nunca
     * com uma cópia de conteúdo anterior.
     */
    private fun refreshBackupAfterMain(bytes: ByteArray) {
        try {
            replaceBackup(bytes)
        } catch (_: Exception) {
            runCatching { Files.deleteIfExists(backupTemp) }
            runCatching { Files.deleteIfExists(backup) }
        }
    }

    private fun replaceBackup(bytes: ByteArray) {
        writeDurably(backupTemp, bytes)
        reached(WriteStep.BACKUP_TEMP_WRITTEN)
        Files.move(backupTemp, backup, ATOMIC_MOVE, REPLACE_EXISTING)
        syncDirectory()
    }

    private fun writeDurably(path: Path, bytes: ByteArray) {
        FileChannel.open(path, CREATE, WRITE, TRUNCATE_EXISTING).use { channel ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            // Sem o force, o "gravado" pode estar só na memória do sistema quando a energia cai.
            channel.force(true)
        }
    }

    private fun readOrNull(path: Path): ByteArray? = try {
        Files.readAllBytes(path)
    } catch (_: NoSuchFileException) {
        null
    }

    /** Garante que a troca de nome também chegou ao disco. Nem todo sistema de arquivos permite. */
    private fun syncDirectory() {
        try {
            FileChannel.open(directory, READ).use { it.force(true) }
        } catch (_: java.io.IOException) {
            // Sincronizar o diretório é um reforço; o conteúdo do arquivo já foi sincronizado acima.
        }
    }
}

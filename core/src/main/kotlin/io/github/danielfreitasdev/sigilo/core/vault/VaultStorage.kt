package io.github.danielfreitasdev.sigilo.core.vault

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

/**
 * Grava o cofre em disco de forma atômica: ou a versão nova fica inteira, ou a antiga continua
 * intacta. Um arquivo de senhas pela metade (bateria acabou no meio da gravação) seria perda total.
 *
 * A versão anterior é mantida em `vault.bak` como rede de segurança contra corrupção do arquivo
 * principal.
 */
class VaultStorage(private val directory: Path) {
    private val main: Path = directory.resolve("vault.sgl")
    private val backup: Path = directory.resolve("vault.bak")
    private val temp: Path = directory.resolve("vault.tmp")

    fun exists(): Boolean = Files.exists(main) || Files.exists(backup)

    fun read(): ByteArray? = readOrNull(main)

    fun readBackup(): ByteArray? = readOrNull(backup)

    /**
     * @param keepPrevious `true` no dia a dia: a versão anterior vira a cópia de segurança. `false`
     * quando a versão anterior não pode sobreviver (troca de senha mestra: ela ainda abriria com a
     * senha antiga) ou não presta (estava corrompida): a cópia passa a ser igual ao arquivo novo.
     */
    fun write(bytes: ByteArray, keepPrevious: Boolean = true) {
        Files.createDirectories(directory)
        FileChannel.open(temp, CREATE, WRITE, TRUNCATE_EXISTING).use { channel ->
            val buffer = java.nio.ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            // Sem o force, o "gravado" pode estar só na memória do sistema quando a energia cai.
            channel.force(true)
        }
        if (keepPrevious && Files.exists(main)) Files.copy(main, backup, REPLACE_EXISTING)
        Files.move(temp, main, ATOMIC_MOVE, REPLACE_EXISTING)
        if (!keepPrevious) Files.copy(main, backup, REPLACE_EXISTING)
        syncDirectory()
    }

    fun delete() {
        Files.deleteIfExists(main)
        Files.deleteIfExists(backup)
        Files.deleteIfExists(temp)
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

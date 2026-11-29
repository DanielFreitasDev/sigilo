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
    /**
     * O arquivo novo está inteiro no temporário e a cópia de segurança já recebeu o tratamento
     * pedido (mantida, apagada ou intacta): o próximo passo é assumir o lugar de `vault.sgl`.
     */
    MAIN_ABOUT_TO_BE_REPLACED,

    /** O arquivo novo acabou de assumir o lugar de `vault.sgl`. */
    MAIN_REPLACED,

    /** A cópia de segurança nova foi escrita no temporário e está para assumir `vault.bak`. */
    BACKUP_TEMP_WRITTEN
}

/** O que uma gravação faz com a cópia de segurança (`vault.bak`). */
enum class PreviousVersion {
    /** Dia a dia: o arquivo que está sendo substituído vira a cópia de segurança. */
    KEEP,

    /**
     * Troca de senha mestra ou restauração: a cópia antiga ainda abriria com a senha antiga, então
     * é apagada ANTES de o arquivo novo assumir o lugar, e depois regravada igual ao arquivo novo.
     */
    DISCARD,

    /**
     * Recuperação: o arquivo principal está danificado e a cópia é a única versão boa. Ela não é
     * tocada, nem antes nem depois: tem o mesmo conteúdo e a mesma senha do arquivo que entra.
     */
    UNTOUCHED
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
     * Com [PreviousVersion.DISCARD], a cópia antiga é apagada ANTES de o arquivo novo assumir o
     * lugar. Se o processo morresse entre os dois passos com a cópia antiga ainda lá, o próximo
     * desbloqueio com a senha antiga veria "senha errada" no principal, abriria a cópia e a gravaria
     * por cima: a troca de senha seria desfeita em silêncio.
     *
     * Com [PreviousVersion.UNTOUCHED] vale o contrário: enquanto o principal danificado não for
     * substituído, a cópia é o único arquivo que abre. Apagá-la antes deixaria o cofre inteiro num
     * temporário que ninguém lê, à mercê de uma queda de energia.
     */
    fun write(bytes: ByteArray, previous: PreviousVersion = PreviousVersion.KEEP) {
        Files.createDirectories(directory)
        writeDurably(temp, bytes)
        when (previous) {
            PreviousVersion.KEEP -> readOrNull(main)?.let(::replaceBackup)

            PreviousVersion.DISCARD -> {
                Files.deleteIfExists(backupTemp)
                Files.deleteIfExists(backup)
                syncDirectory()
            }

            PreviousVersion.UNTOUCHED -> Unit
        }
        reached(WriteStep.MAIN_ABOUT_TO_BE_REPLACED)
        Files.move(temp, main, ATOMIC_MOVE, REPLACE_EXISTING)
        syncDirectory()
        reached(WriteStep.MAIN_REPLACED)
        if (previous == PreviousVersion.DISCARD) resetBackup(bytes)
    }

    fun delete() {
        Files.deleteIfExists(main)
        Files.deleteIfExists(backup)
        Files.deleteIfExists(temp)
        Files.deleteIfExists(backupTemp)
    }

    /**
     * Deixa a cópia de segurança igual a [bytes], que já são o conteúdo de `vault.sgl`. A cópia é só
     * rede de segurança: se regravá-la falhar, a operação não pode falhar junto (o chamador acharia
     * que nada foi salvo), e o que sobra é ficar sem cópia, nunca com uma cópia de conteúdo anterior.
     */
    internal fun resetBackup(bytes: ByteArray) {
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

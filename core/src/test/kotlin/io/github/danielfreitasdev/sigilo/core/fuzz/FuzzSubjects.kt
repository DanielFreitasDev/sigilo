package io.github.danielfreitasdev.sigilo.core.fuzz

import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import java.security.SecureRandom
import java.util.SplittableRandom

/** Os arquivos válidos que servem de base e de "doador" de blocos para a adulteração. */
internal class FuzzSubjects {
    val fixtureBytes: ByteArray = checkNotNull(FuzzSubjects::class.java.getResourceAsStream("/fixtures/vault-1.0.0.sgl")).use {
        it.readBytes()
    }
    private val fixtureArgon2 = FuzzArgon2.anchoredOn(fixtureBytes, FIXTURE_PASSWORD)

    val fixture: FuzzTargets.Subject = FuzzTargets.Subject(
        name = "vault-1.0.0.sgl",
        file = fixtureBytes,
        password = FIXTURE_PASSWORD,
        argon2 = fixtureArgon2,
        expected = RepoHarness(fixtureArgon2).use { harness ->
            val (result, repository) = harness.restoreWithEntries(fixtureBytes, FIXTURE_PASSWORD)
            check(result is RestoreResult.Success) { "o arquivo fixo não abre com o dublê ancorado: $result" }
            checkNotNull(entriesOf(repository))
        }
    )

    private val ownArgon2 = FuzzArgon2()
    private val ownRandom = SplittableRandom(20261129)
    private val sealedA = sealNew("senha-propria-A", sampleContent(ownRandom, 3), ownArgon2)
    private val sealedB = sealNew("senha-propria-A", sampleContent(ownRandom, 2), ownArgon2)

    /** Mesmo cabeçalho e chave de A, conteúdo diferente: um estado anterior legítimo do mesmo cofre (reversão). */
    private val sameHeaderOlder: ByteArray = VaultFile.seal(
        VaultFile.parse(sealedA.file).header,
        sealedA.vaultKey,
        encodeContent(sampleContent(ownRandom, 1)),
        SecureRandom()
    )

    val own: FuzzTargets.Subject = FuzzTargets.Subject("próprio", sealedA.file, sealedA.password, ownArgon2, sealedA.content.entries)

    /** Arquivos válidos de OUTROS cofres (cabeçalhos diferentes) e o próprio arquivo fixo, para trocar blocos. */
    val donors: List<ByteArray> = listOf(sealedB.file, fixtureBytes, sealedA.file)

    /** Qualquer um destes é um arquivo legítimo: não conta como adulteração. */
    val knownValid: List<ByteArray> = listOf(sealedA.file, sealedB.file, fixtureBytes, sameHeaderOlder)

    /** Sementes do parser: arquivos válidos de vários tamanhos. */
    val parserSeeds: List<ByteArray> = listOf(fixtureBytes, sealedA.file, sealedB.file, sameHeaderOlder)

    /** Cabeçalho do arquivo fixo com o conteúdo cifrado de outro cofre. */
    val fixtureHeaderWithForeignPayload: ByteArray =
        VaultFile.parse(fixtureBytes).header.bytes + VaultFile.parse(sealedB.file).sealedPayload
}

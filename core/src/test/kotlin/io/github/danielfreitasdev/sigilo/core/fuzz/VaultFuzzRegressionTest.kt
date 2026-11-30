package io.github.danielfreitasdev.sigilo.core.fuzz

import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Regressão determinística (semente fixa, sem relógio) do fuzzing do núcleo: parser do arquivo,
 * adulteração do arquivo inteiro, decodificação do conteúdo autêntico e hostil, codificação da
 * senha e gerador. A campanha longa (`FuzzCampaign`) roda os mesmos alvos com orçamentos muito maiores.
 *
 * O Argon2id aqui é um dublê (`FuzzArgon2`) que depende de senha, sal e parâmetros; o real só roda
 * uma vez, para o arquivo fixo da 1.0.0. Alvo de duração: abaixo de 20 s no total.
 */
class VaultFuzzRegressionTest {
    private fun assertClean(report: Report) {
        assertTrue(report.executions > 0, "alvo sem execuções: ${report.target}")
        assertEquals(emptyList(), report.failures, report.summary())
    }

    @Test
    fun `parse so lanca InvalidVaultFileException e aloca proporcional ao arquivo`() {
        assertClean(FuzzTargets.parse(seed = 1, budget = Budget(150_000), seeds = subjects.parserSeeds))
        assertClean(FuzzTargets.parseLarge(sizeBytes = 32 * 1024 * 1024, seedFile = subjects.fixtureBytes))
    }

    @Test
    fun `arquivo fixo da 1_0_0 abre e toda inversao de um bit, truncamento e extensao e recusada`() {
        assertClean(FuzzTargets.baseline(subjects.fixture))
        assertEquals(2, subjects.fixture.expected.size)
        assertClean(FuzzTargets.tamperExhaustive(subjects.fixture, subjects.knownValid, allByteValues = false))
    }

    @Test
    fun `mutacoes aleatorias e troca de blocos entre arquivos validos nunca sao aceitas`() {
        assertClean(FuzzTargets.baseline(subjects.own))
        assertClean(FuzzTargets.tamperExhaustive(subjects.own, subjects.knownValid, allByteValues = false))
        assertClean(FuzzTargets.tamper(2, Budget(20_000), subjects.own, subjects.donors, subjects.knownValid))
        assertClean(FuzzTargets.tamper(3, Budget(8_000), subjects.fixture, subjects.donors, subjects.knownValid))
        // Cabeçalho do arquivo fixo com o conteúdo de outro cofre: tem de ser recusado.
        RepoHarness(subjects.fixture.argon2).use { harness ->
            val result = harness.restore(subjects.fixtureHeaderWithForeignPayload, FIXTURE_PASSWORD)
            assertTrue(result !is RestoreResult.Success, "aceitou cabeçalho + conteúdo de cofres diferentes")
        }
    }

    @Test
    fun `json autentico e hostil so produz resultados selados e o modelo nao lanca`() {
        assertClean(FuzzTargets.hostileJson(seed = 4, budget = Budget(7_000), maxBig = 40_000, maxDepth = 5_000))
    }

    @Test
    fun `codificacao da senha nunca lanca, e deterministica e segue a referencia`() {
        assertClean(FuzzTargets.passwordEncoding(seed = 5, budget = Budget(30_000), maxChars = 5_000))
    }

    @Test
    fun `gerador respeita as opcoes e o tamanho`() {
        assertClean(FuzzTargets.generator(seed = 6, budget = Budget(10_000), hugeWord = 20_000))
    }

    @Test
    fun `texto do item gravado e reaberto e o mesmo que a tela mostrou, com ou sem surrogate solto`() {
        assertClean(FuzzTargets.entryTextRoundTrip(seed = 7, budget = Budget(500)))
    }

    private companion object {
        lateinit var subjects: FuzzSubjects

        @BeforeClass
        @JvmStatic
        fun prepare() {
            subjects = FuzzSubjects()
        }
    }
}

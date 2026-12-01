package io.github.danielfreitasdev.sigilo.core.strength

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

class StrengthEstimatorTest {
    private val estimator = sharedEstimator

    @Test
    fun `senhas famosas tiram nota minima e vem com alerta em portugues`() {
        for (password in listOf("123456", "password", "qwerty", "senha123", "12345678")) {
            assertEquals(StrengthLevel.VERY_WEAK, estimator.estimate(password).level, password)
        }
        assertEquals("Essa senha está entre as 10 mais comuns.", estimator.estimate("123456").warning)
    }

    @Test
    fun `palavras e nomes em portugues sao reconhecidos como fracos`() {
        // Sem os dicionários pt-BR, "cachorro" pareceria 8 letras aleatórias e tiraria nota bem maior.
        for (password in listOf("cachorro", "saudade", "guilherme", "coração", "brasileiro")) {
            assertEquals(StrengthLevel.VERY_WEAK, estimator.estimate(password).level, password)
        }
    }

    @Test
    fun `trocadilho em cima de um nome continua fraco`() {
        val disguised = estimator.estimate("D@n!el")

        assertEquals(StrengthLevel.VERY_WEAK, disguised.level)
        assertTrue(disguised.crackSeconds.offlineFastHash < 1.0)
    }

    @Test
    fun `senha longa e aleatoria tira nota maxima`() {
        val strong = estimator.estimate("x7#Qm2\$vLp9@Wz4&Tn6!")

        assertEquals(StrengthLevel.EXCELLENT, strong.level)
        assertTrue(strong.crackSeconds.offlineFastHash > 100 * 365.25 * 86400)
    }

    @Test
    fun `as formas das frases do gerador sao medidas como palavras e nao como letras aleatorias`() {
        // "malhada" (feminino de adjetivo) e "cochila" (terceira pessoa) não estão em nenhum outro
        // dicionário. Como sete letras sem sentido valeriam 10 milhões de tentativas (uns 24 bits).
        for (form in listOf("malhada", "cochila", "tucano")) {
            assertTrue(estimator.estimate(form).bits < 15, "$form medida com ${estimator.estimate(form).bits} bits")
        }
        // A frase inteira, vista depois no detalhe do item, sem o teto da receita.
        assertTrue(estimator.estimate("VacaMalhadaCochila").bits < 48, "${estimator.estimate("VacaMalhadaCochila").bits} bits")
    }

    @Test
    fun `usar palavra ligada ao proprio item derruba a estimativa`() {
        val unrelated = estimator.estimate("Zyxomar#48")
        val related = estimator.estimate("Zyxomar#48", relatedWords = listOf("zyxomar"))

        assertTrue(related.guessesLog10 < unrelated.guessesLog10)
    }

    @Test
    fun `os cenarios de ataque ficam em ordem do mais lento ao mais rapido`() {
        val times = estimator.estimate("Mesa#Verde42").crackSeconds

        assertTrue(times.onlineThrottled > times.onlineUnthrottled)
        assertTrue(times.onlineUnthrottled > times.offlineSlowHash)
        assertTrue(times.offlineSlowHash > times.offlineFastHash)
    }

    @Test
    fun `a nota acompanha o tempo de quebra mostrado ao usuario`() {
        val year = 365.25 * 86_400

        assertEquals(StrengthLevel.VERY_WEAK, StrengthLevel.of(0.0))
        assertEquals(StrengthLevel.VERY_WEAK, StrengthLevel.of(59.9))
        assertEquals(StrengthLevel.WEAK, StrengthLevel.of(60.0))
        assertEquals(StrengthLevel.WEAK, StrengthLevel.of(86_399.0))
        // O caso que motivou a escala própria: 11 dias de resistência não pode ser "excelente".
        assertEquals(StrengthLevel.FAIR, StrengthLevel.of(11.0 * 86_400))
        assertEquals(StrengthLevel.FAIR, StrengthLevel.of(year - 1))
        assertEquals(StrengthLevel.STRONG, StrengthLevel.of(year))
        assertEquals(StrengthLevel.STRONG, StrengthLevel.of(99 * year))
        assertEquals(StrengthLevel.EXCELLENT, StrengthLevel.of(100 * year))
        assertEquals(StrengthLevel.EXCELLENT, StrengthLevel.of(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `senha vazia tem nota zero e senha enorme nao trava`() {
        assertEquals(PasswordStrength.EMPTY, estimator.estimate(""))
        assertNotNull(estimator.estimate("aB3\$".repeat(200)))
    }

    private companion object {
        val sharedEstimator = StrengthEstimator()
    }
}

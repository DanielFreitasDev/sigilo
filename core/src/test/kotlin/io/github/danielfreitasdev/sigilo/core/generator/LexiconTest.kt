package io.github.danielfreitasdev.sigilo.core.generator

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

class LexiconTest {
    private val lexicon = Lexicon.portuguese.value

    @Test
    fun `a lista do app tem palavras bastantes para doze bits por palavra`() {
        // A força de uma frase-senha é o número de palavras vezes log2 do tamanho da lista. Com 4.096
        // palavras cada uma vale 12 bits; a calibração dos níveis conta com isso, e o README e a
        // documentação de segurança dizem "mais de 4.700 palavras".
        assertTrue(lexicon.words.size > 4_700, "só ${lexicon.words.size} palavras")
        assertTrue(lexicon.shortWords.size >= 1_024, "só ${lexicon.shortWords.size} palavras curtas")
    }

    @Test
    fun `toda palavra e so letras minusculas sem acento e nenhuma se repete`() {
        val shape = Regex("[a-z]{3,12}")

        assertEquals(emptyList(), lexicon.words.filterNot(shape::matches))
        assertEquals(lexicon.words.size, lexicon.words.toSet().size)
        assertTrue(lexicon.shortWords.all { it.length <= Lexicon.SHORT_WORD_LETTERS })
    }

    @Test
    fun `nenhuma forma usada em frase pertence a duas classes`() {
        // É o que garante que de uma frase pronta só se chega a um molde: a conta de entropia depende disso.
        val nouns = lexicon.nouns.map { it.text }
        val adjectives = lexicon.adjectives.flatMap { listOf(it.masculine, it.feminine) }.distinct()
        val verbs = lexicon.verbs.map { it.third }
        val all = nouns + adjectives + verbs + Lexicon.CONNECTORS

        assertEquals(all.size, all.toSet().size)
        assertEquals(adjectives.size, lexicon.adjectives.sumOf { if (it.masculine == it.feminine) 1L else 2L }.toInt())
    }

    @Test
    fun `as formas incluem os femininos e as terceiras pessoas que so as frases usam`() {
        val forms = lexicon.forms.toSet()

        assertEquals(lexicon.forms.size, forms.size)
        assertTrue(forms.containsAll(lexicon.words))
        assertTrue(forms.containsAll(lexicon.adjectives.map { it.feminine }))
        assertTrue(forms.containsAll(lexicon.verbs.map { it.third }))
        // "malhada" e "cochila" não são palavras-base: sem as formas, o medidor não as conheceria.
        assertTrue("malhada" in forms && "malhada" !in lexicon.words)
        assertTrue("cochila" in forms && "cochila" !in lexicon.words)
    }

    @Test
    fun `ha palavras de toda categoria e classe`() {
        for (kind in NounKind.entries) {
            assertTrue(lexicon.nounsOf(setOf(kind)).size >= 30, "poucos substantivos de $kind")
            assertTrue(lexicon.nounsOf(setOf(kind)).any { it.gender == Gender.FEMININE }, "$kind sem feminino")
            assertTrue(lexicon.nounsOf(setOf(kind)).any { it.gender == Gender.MASCULINE }, "$kind sem masculino")
        }
        for (kind in AdjectiveKind.entries) assertTrue(lexicon.adjectivesOf(setOf(kind)).size >= 10, "poucos adjetivos de $kind")
        assertTrue(lexicon.verbs.size >= 100, "poucos verbos")
    }

    @Test
    fun `o feminino e deduzido pela regra ou lido depois da barra`() {
        val parsed = Lexicon.parse(listOf("@ cor", "amarelo azul", "@ temperamento", "sonhador/sonhadora"))

        assertEquals(
            listOf("amarelo" to "amarela", "azul" to "azul", "sonhador" to "sonhadora"),
            parsed.adjectives.map { it.masculine to it.feminine }
        )
    }

    @Test
    fun `a leitura tira os acentos e separa por categoria e genero`() {
        val parsed = Lexicon.parse(
            listOf("# comentário", "", "@ animal f", "onça égua", "@ fruta m", "limão", "@ verbo", "compor/compõe", "@ palavra", "três")
        )

        assertEquals(
            listOf(
                Noun("onca", Gender.FEMININE, NounKind.ANIMAL),
                Noun("egua", Gender.FEMININE, NounKind.ANIMAL),
                Noun("limao", Gender.MASCULINE, NounKind.PRODUCE)
            ),
            parsed.nouns
        )
        assertEquals(listOf(Verb("compor", "compoe")), parsed.verbs)
        assertEquals(listOf("onca", "egua", "limao", "compor", "tres"), parsed.words)
    }

    @Test
    fun `arquivo com defeito e recusado com a linha do erro`() {
        fun rejected(vararg lines: String): String =
            assertFailsWith<IllegalArgumentException> { Lexicon.parse(lines.toList()) }.message.orEmpty()

        assertTrue("linha 2" in rejected("@ animal m", "gato gato"), "palavra repetida")
        assertTrue("repetida" in rejected("@ animal m", "maca", "@ fruta f", "maçã"), "repetida depois de tirar o acento")
        assertTrue("já é usada" in rejected("@ fruta f", "castanha", "@ cor", "castanho"), "feminino igual a um substantivo")
        assertTrue("já é usada" in rejected("@ objeto f", "lava", "@ verbo", "lavar/lava"), "verbo igual a um substantivo")
        assertTrue("palavra de ligação" in rejected("@ verbo", "nadar/na"), "forma igual a palavra de ligação")
        assertTrue("cabeçalho" in rejected("@ bicho m", "gato"), "categoria desconhecida")
        assertTrue("cabeçalho" in rejected("@ animal", "gato"), "substantivo sem gênero")
        assertTrue("antes de um cabeçalho" in rejected("gato"), "palavra solta")
        assertTrue("letra minúscula" in rejected("@ animal m", "Gato"), "maiúscula")
        assertTrue("letra minúscula" in rejected("@ animal m", "beija-flor"), "hífen")
        assertTrue("letras" in rejected("@ animal m", "rã"), "curta demais")
        assertTrue("terceira pessoa" in rejected("@ verbo", "correr"), "verbo sem a terceira pessoa")
        assertTrue("barra" in rejected("@ animal m", "gato/gata"), "substantivo com barra")
    }
}

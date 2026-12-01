package io.github.danielfreitasdev.sigilo.core.generator

import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

class NaturalGrammarTest {
    private val lexicon = Lexicon.portuguese.value
    private val grammar = NaturalGrammar(lexicon)
    private val nouns = lexicon.nouns.associateBy { it.text }
    private val adjectives = lexicon.adjectives.flatMap { listOf(it.masculine to it, it.feminine to it) }.toMap()
    private val verbs = lexicon.verbs.map { it.third }.toSet()

    private fun phrases(contentWords: Int, count: Int = 400): List<List<Token>> {
        val random = Random(contentWords.toLong())
        return List(count) { grammar.phrase(contentWords, Draw(random)) }
    }

    /** A estrutura da frase: S de substantivo, A de adjetivo, V de verbo e as palavras de ligação por extenso. */
    private fun shape(phrase: List<Token>): String = phrase.joinToString(" ") { token ->
        when {
            token.connector -> token.text
            token.text in nouns -> "S"
            token.text in adjectives -> "A"
            token.text in verbs -> "V"
            else -> error("\"${token.text}\" não é forma de nenhuma classe")
        }
    }

    @Test
    fun `a frase tem a quantidade pedida de palavras de conteudo`() {
        for (size in NaturalGrammar.MIN_WORDS..NaturalGrammar.MAX_WORDS) {
            for (phrase in phrases(size)) assertEquals(size, phrase.count { !it.connector }, shape(phrase))
        }
    }

    @Test
    fun `no e na concordam com o lugar`() {
        for (size in NaturalGrammar.MIN_WORDS..NaturalGrammar.MAX_WORDS) {
            for (phrase in phrases(size)) {
                phrase.forEachIndexed { index, token ->
                    if (token.connector && token.text in setOf("no", "na")) {
                        val place = assertNotNull(nouns[phrase[index + 1].text])
                        assertEquals(if (place.gender == Gender.FEMININE) "na" else "no", token.text, phrase.joinToString(" ") { it.text })
                    }
                }
            }
        }
    }

    @Test
    fun `o adjetivo concorda com o substantivo que ele descreve e combina com a categoria dele`() {
        for (size in NaturalGrammar.MIN_WORDS..NaturalGrammar.MAX_WORDS) {
            for (phrase in phrases(size)) {
                phrase.forEachIndexed { index, token ->
                    val adjective = adjectives[token.text]?.takeIf { !token.connector } ?: return@forEachIndexed
                    // Em "torta de limão gelada" quem está gelada é a torta: o adjetivo pula o complemento.
                    val afterComplement = index >= 3 && phrase[index - 2].connector && phrase[index - 2].text == "de"
                    val noun = assertNotNull(nouns[phrase[if (afterComplement) index - 3 else index - 1].text])
                    val text = phrase.joinToString(" ") { it.text }

                    assertEquals(adjective.agreeingWith(noun.gender), token.text, text)
                    assertTrue(
                        adjective.kind in NaturalGrammar.adjectivesFor(noun.kind),
                        "${adjective.kind} não combina com ${noun.kind}: $text"
                    )
                }
            }
        }
    }

    @Test
    fun `cada tamanho de frase tem moldes de estruturas diferentes e todos aparecem`() {
        val expected = mapOf(
            2 to setOf("S A", "S com S", "S de S", "S V", "S no S", "S na S"),
            3 to setOf("S A no S", "S A na S", "S V no S", "S V na S", "S A com S", "S de S A", "S A V", "S de S com S"),
            4 to setOf("S A V no S", "S A V na S", "S A no S A", "S A na S A", "S de S A com S", "S V no S A", "S V na S A")
        )

        for ((size, shapes) in expected) assertEquals(shapes, phrases(size, count = 2_000).map(::shape).toSet(), "frases de $size palavras")
    }

    @Test
    fun `as frases variam`() {
        val texts = phrases(2, count = 2_000).map { phrase -> phrase.joinToString(" ") { it.text } }

        assertTrue(texts.toSet().size > 1_980, "só ${texts.toSet().size} frases diferentes em 2.000")
    }

    @Test
    fun `o complemento faz sentido para o que vem antes do de`() {
        for (phrase in phrases(2, count = 3_000).filter { shape(it) == "S de S" }) {
            val head = assertNotNull(nouns[phrase[0].text])
            val complement = assertNotNull(nouns[phrase[2].text])
            val allowed = when (head.kind) {
                NounKind.OBJECT -> setOf(NounKind.MATERIAL)
                NounKind.DISH -> setOf(NounKind.PRODUCE, NounKind.SPICE)
                NounKind.NATURE -> setOf(NounKind.TIME)
                else -> error("${head.kind} não deveria abrir uma frase com \"de\"")
            }
            assertTrue(complement.kind in allowed, phrase.joinToString(" ") { it.text })
        }
    }

    @Test
    fun `quem age e bicho ou gente e a comida leva acompanhamento de comer`() {
        for (phrase in phrases(2, count = 3_000)) {
            val first = assertNotNull(nouns[phrase[0].text])
            when (shape(phrase)) {
                "S V" -> assertTrue(first.kind in setOf(NounKind.ANIMAL, NounKind.PERSON), phrase.joinToString(" ") { it.text })

                "S com S" -> {
                    assertTrue(first.kind in setOf(NounKind.FOOD, NounKind.DISH))
                    assertTrue(assertNotNull(nouns[phrase[2].text]).kind in setOf(NounKind.FOOD, NounKind.PRODUCE, NounKind.SPICE))
                }
            }
        }
    }

    @Test
    fun `tamanho de frase fora do intervalo e recusado`() {
        assertFailsWith<IllegalArgumentException> { grammar.phrase(1, Draw(Random(1))) }
        assertFailsWith<IllegalArgumentException> { grammar.phrase(9, Draw(Random(1))) }
    }

    @Test
    fun `lexico sem uma categoria que as frases usam e recusado ao montar a gramatica`() {
        val onlyAnimals = Lexicon.parse(listOf("@ animal m", "gato", "@ temperamento", "manso", "@ verbo", "dormir/dorme"))

        assertFailsWith<IllegalArgumentException> { NaturalGrammar(onlyAnimals) }
    }
}

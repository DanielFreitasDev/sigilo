package io.github.danielfreitasdev.sigilo.core.generator

import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.ASPECT
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.COLOR
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.SIZE
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.TASTE
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.TEMPER
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.TEMPERATURE
import io.github.danielfreitasdev.sigilo.core.generator.AdjectiveKind.WEATHER
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.ABSTRACT
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.ANIMAL
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.DISH
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.FOOD
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.MATERIAL
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.NATURE
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.OBJECT
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.PERSON
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.PLACE
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.PLANT
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.PRODUCE
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.SPICE
import io.github.danielfreitasdev.sigilo.core.generator.NounKind.TIME

/**
 * Uma palavra de uma senha em montagem.
 *
 * @property connector palavra de ligação ("com", "de", "na"): fica por extenso, sem troca de letra
 * nem maiúscula sorteada, para a frase continuar legível.
 * @property keepCase palavra do usuário: as maiúsculas que ele digitou no meio dela ficam.
 */
internal class Token(val text: String, val connector: Boolean = false, val keepCase: Boolean = false)

/**
 * Monta frases curtas em português que fazem sentido: o adjetivo concorda com o substantivo
 * ("montanha verde", "pincel amarelo"), a comida leva um acompanhamento ("café com canela"), o
 * objeto é de um material ("anel de prata") e quem age é bicho ou gente ("gato dorme na varanda").
 *
 * Cada frase segue um molde, e todo molde de um mesmo tamanho tem uma estrutura diferente dos
 * outros (a ordem das classes de palavra e das palavras de ligação). Como o léxico não deixa uma
 * forma pertencer a duas classes, de uma lista de palavras só se chega a um molde e a um sorteio: a
 * entropia somada em [Draw] é exata enquanto a senha mostrar onde cada palavra começa (inicial
 * maiúscula ou separador). Com as palavras emendadas sem nada que as separe, vale a aproximação
 * descrita em [WordComposer].
 */
internal class NaturalGrammar(private val lexicon: Lexicon) {

    /** Uma frase com [contentWords] palavras de conteúdo; as de ligação vêm a mais. */
    fun phrase(contentWords: Int, draw: Draw): List<Token> {
        require(contentWords in MIN_WORDS..MAX_WORDS) { "quantidade de palavras fora do intervalo" }
        // Frases longas são duas menores em sequência. A divisão é fixa para cada tamanho: quem lê a
        // senha sabe onde uma termina e a outra começa.
        return clauseSizes(contentWords).flatMap { size -> draw.pick(molds.getValue(size))(draw) }
    }

    private val anything = lexicon.nouns
    private val actors = lexicon.nounsOf(setOf(ANIMAL, PERSON))
    private val things = lexicon.nounsOf(setOf(ANIMAL, PERSON, OBJECT))
    private val meals = lexicon.nounsOf(setOf(FOOD, DISH))
    private val sides = lexicon.nounsOf(setOf(FOOD, PRODUCE, SPICE))
    private val dishes = lexicon.nounsOf(setOf(DISH))
    private val heads = lexicon.nounsOf(setOf(OBJECT, DISH, NATURE))
    private val places = lexicon.nounsOf(setOf(PLACE, NATURE))

    private val molds: Map<Int, List<(Draw) -> List<Token>>> = mapOf(
        2 to listOf(
            // "MontanhaVerde"
            { draw -> described(anything, draw) },
            // "CafeComCanela"
            { draw -> listOf(word(draw.pick(meals))) + with(draw) },
            // "AnelDePrata", "SucoDeManga", "ChuvaDeVerao"
            { draw -> draw.pick(heads).let { head -> listOf(word(head)) + of(head, draw) } },
            // "GatoDorme"
            { draw -> listOf(word(draw.pick(actors)), action(draw)) },
            // "LoboNaMontanha"
            { draw -> listOf(word(draw.pick(things))) + at(draw) }
        ),
        3 to listOf(
            // "GatoPretoNaJanela"
            { draw -> described(things, draw) + at(draw) },
            // "PintorSonhaNaPraia"
            { draw -> listOf(word(draw.pick(actors)), action(draw)) + at(draw) },
            // "CafeQuenteComCanela"
            { draw -> described(meals, draw) + with(draw) },
            // "TortaDeLimaoGelada": o adjetivo concorda com a torta, e não com o limão.
            { draw -> draw.pick(heads).let { head -> listOf(word(head)) + of(head, draw) + quality(head, draw) } },
            // "GatoPretoDorme"
            { draw -> described(actors, draw) + action(draw) },
            // "BoloDeCenouraComChocolate"
            { draw -> draw.pick(dishes).let { dish -> listOf(word(dish)) + of(dish, draw) + with(draw) } }
        ),
        4 to listOf(
            // "GatoPretoDormeNaVaranda"
            { draw -> described(actors, draw) + action(draw) + at(draw) },
            // "GatoPretoNaJanelaAzul"
            { draw -> described(things, draw) + describedAt(draw) },
            // "TortaDeLimaoGeladaComCanela"
            { draw -> draw.pick(dishes).let { dish -> listOf(word(dish)) + of(dish, draw) + quality(dish, draw) + with(draw) } },
            // "PintorSonhaNaPraiaDeserta"
            { draw -> listOf(word(draw.pick(actors)), action(draw)) + describedAt(draw) }
        )
    )

    init {
        // Um molde sem palavras para sortear travaria só na hora de gerar a senha; melhor falhar já.
        val pools = listOf(anything, actors, things, meals, sides, dishes, heads, places, lexicon.verbs) +
            NounKind.entries.map { lexicon.adjectivesOf(adjectivesFor(it)) } +
            listOf(OBJECT, DISH, NATURE).map { complementsOf(it) }
        require(pools.none { it.isEmpty() }) { "o léxico não tem palavras de todas as categorias que as frases usam" }
    }

    private fun word(noun: Noun) = Token(noun.text)

    /** Um substantivo de [pool] e um adjetivo que combina com ele, concordando em gênero. */
    private fun described(pool: List<Noun>, draw: Draw): List<Token> = draw.pick(pool).let { noun ->
        listOf(word(noun)) +
            quality(noun, draw)
    }

    private fun quality(noun: Noun, draw: Draw): List<Token> =
        listOf(Token(draw.pick(lexicon.adjectivesOf(adjectivesFor(noun.kind))).agreeingWith(noun.gender)))

    private fun action(draw: Draw) = Token(draw.pick(lexicon.verbs).third)

    private fun with(draw: Draw): List<Token> = listOf(Token("com", connector = true), word(draw.pick(sides)))

    /** "de" e o complemento que faz sentido para [head]: o material do objeto, o ingrediente do preparo, a época do tempo que faz. */
    private fun of(head: Noun, draw: Draw): List<Token> = listOf(Token("de", connector = true), word(draw.pick(complementsOf(head.kind))))

    private fun complementsOf(kind: NounKind): List<Noun> = lexicon.nounsOf(
        when (kind) {
            DISH -> setOf(PRODUCE, SPICE)
            NATURE -> setOf(TIME)
            else -> setOf(MATERIAL)
        }
    )

    /** "no" ou "na", conforme o gênero do lugar, e o lugar. */
    private fun at(draw: Draw): List<Token> = at(draw.pick(places))

    private fun at(place: Noun): List<Token> = listOf(
        Token(
            if (place.gender ==
                Gender.FEMININE
            ) {
                "na"
            } else {
                "no"
            },
            connector = true
        ),
        word(place)
    )

    private fun describedAt(draw: Draw): List<Token> = draw.pick(places).let { place -> at(place) + quality(place, draw) }

    companion object {
        const val MIN_WORDS = 2
        const val MAX_WORDS = 8

        private fun clauseSizes(contentWords: Int): List<Int> = when (contentWords) {
            in 2..4 -> listOf(contentWords)
            5 -> listOf(3, 2)
            6 -> listOf(3, 3)
            7 -> listOf(4, 3)
            else -> listOf(4, 4)
        }

        internal fun adjectivesFor(kind: NounKind): Set<AdjectiveKind> = when (kind) {
            ANIMAL -> setOf(COLOR, SIZE, TEMPER)
            PERSON -> setOf(TEMPER)
            FOOD, DISH, PRODUCE, SPICE -> setOf(TASTE, TEMPERATURE)
            PLANT -> setOf(COLOR, SIZE, ASPECT)
            NATURE -> setOf(COLOR, SIZE, WEATHER, TEMPERATURE, ASPECT)
            OBJECT -> setOf(COLOR, SIZE, ASPECT)
            PLACE -> setOf(SIZE, WEATHER, ASPECT)
            MATERIAL -> setOf(COLOR, ASPECT)
            TIME -> setOf(WEATHER, TEMPERATURE, ASPECT)
            ABSTRACT -> setOf(ASPECT)
        }
    }
}

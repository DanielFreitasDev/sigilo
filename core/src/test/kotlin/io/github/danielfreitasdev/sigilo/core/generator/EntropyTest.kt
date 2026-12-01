package io.github.danielfreitasdev.sigilo.core.generator

import java.math.BigInteger
import java.util.Random
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

/**
 * A entropia que o gerador informa é uma afirmação de segurança: "quem conhece a receita precisa
 * de tantas tentativas". Aqui ela é conferida contra a definição, sem confiar na conta do próprio
 * gerador: com um léxico minúsculo, todos os caminhos de sorteio possíveis são percorridos, a chance
 * de cada senha é somada, e essa chance tem de ser exatamente 2 elevado a menos os bits informados.
 * Se duas sequências de sorteio diferentes chegassem à mesma senha, a chance somada seria maior e
 * o teste falharia.
 *
 * A posição sorteada dos números e símbolos não entra na conta do gerador, de propósito, e nas
 * palavras do usuário as trocas de letras e a maiúscula sorteada também não. Nas receitas que
 * sorteiam essas coisas, a entropia informada tem de ficar abaixo da real, e por pouco.
 */
class EntropyTest {
    /** Um exemplar de cada categoria que as frases usam, com gêneros e formas que exercitam a concordância. */
    private val tinyLines = listOf(
        // "bala" e "baia" diferem só por "l" e "i": se os dois virassem "1", seriam a mesma senha.
        "@ animal m", "gato", "@ pessoa f", "pintora", "@ comida m", "bolo", "@ preparo f", "torta bala",
        "@ fruta m", "limao", "@ tempero f", "canela", "@ natureza f", "praia baia", "@ objeto m", "anel",
        "@ lugar m", "jardim", "@ material f", "prata", "@ tempo m", "verao",
        "@ temperamento", "manso", "@ sabor", "doce", "@ aspecto", "antigo raro", "@ cor", "azul",
        "@ verbo", "dormir/dorme", "@ palavra", "sempre"
    )
    private val tiny = Lexicon.parse(tinyLines)

    /**
     * O mesmo léxico com "pintor", "travesso" e "atravessar": "pintora" + "travessa" (substantivo e
     * adjetivo) e "pintor" + "atravessa" (substantivo e verbo) só se distinguem pela inicial maiúscula
     * de cada palavra. Uma maiúscula sorteada no meio da palavra apagaria a diferença.
     */
    private val boundaries = Lexicon.parse(
        tinyLines + listOf("@ pessoa m", "pintor", "@ temperamento", "travesso", "@ verbo", "atravessar/atravessa")
    )

    /**
     * @param uncountedChoices quantos resultados diferentes têm as escolhas que a receita sorteia sem
     * contar (a posição dos números e, nas palavras do usuário, as trocas e a maiúscula). Com 1, a
     * entropia informada tem de ser exatamente a real.
     * @param lexicon as palavras percorridas; o padrão é o léxico mínimo [tiny].
     */
    private fun assertExact(spec: WordPasswordSpec, uncountedChoices: Int = 1, lexicon: Lexicon = tiny) {
        val paths = EveryPath()
        val generator = PasswordGenerator(paths, lazyOf(lexicon))
        val chance = HashMap<String, Double>()
        val bits = HashMap<String, Double>()
        var runs = 0
        do {
            paths.restart()
            val password = assertNotNull(generator.words(spec))
            chance.merge(password.value, paths.probability, Double::plus)
            val before = bits.put(password.value, password.entropyBits)
            if (before !=
                null
            ) {
                assertEquals(before, password.entropyBits, 1e-9, "\"${password.value}\" sai de receitas com entropias diferentes")
            }
            check(++runs < MAX_RUNS) { "caminhos demais para percorrer: diminua a receita do teste" }
        } while (paths.advance())

        assertEquals(1.0, chance.values.sum(), 1e-6, "as chances de todas as senhas somam 1")
        assertTrue(chance.size > 50, "só ${chance.size} senhas: a receita do teste não exercita nada")
        for ((password, probability) in chance) {
            val real = -Draw.log2(probability)
            val reported = bits.getValue(password)
            // Nunca prometer mais do que a senha tem...
            assertTrue(reported <= real + 1e-6, "\"$password\": informados $reported bits, reais só $real ($spec)")
            // ...nem deixar de contar mais do que as escolhas que ficam de fora de propósito.
            assertTrue(
                real - reported <= Draw.log2(uncountedChoices.toDouble()) + 1e-6,
                "\"$password\": informados $reported bits, reais $real ($spec)"
            )
        }
    }

    private fun tidy(digits: Int, symbols: Int) = Decoration.Tidy(digits, symbols)

    @Test
    fun `frase com sentido de duas palavras, com numero e simbolo em posicao sorteada`() =
        // Fim, início ou meio (um dígito só não se divide em volta), e o meio tem até duas junções.
        assertExact(WordPasswordSpec(WordSource.Natural(2), placement = Placement.MIXED, decoration = tidy(1, 1)), uncountedChoices = 6)

    @Test
    fun `frase de tres palavras com separador sorteado e trocas de letras`() = assertExact(
        WordPasswordSpec(
            WordSource.Natural(3),
            digits = false,
            separator = Separator.RANDOM,
            substitution = Substitution.LIGHT,
            decoration = tidy(0, 0)
        )
    )

    @Test
    fun `frase de quatro palavras com o numero entre duas delas`() = assertExact(
        WordPasswordSpec(WordSource.Natural(4), symbols = false, placement = Placement.INSIDE, decoration = tidy(1, 0)),
        // Três junções na frase de quatro palavras, fora as palavras de ligação: no máximo sete.
        uncountedChoices = 7
    )

    @Test
    fun `frase de cinco palavras, que sao duas frases menores em sequencia`() =
        assertExact(WordPasswordSpec(WordSource.Natural(5), digits = false, symbols = false))

    @Test
    fun `palavras independentes com muitas trocas e maiusculas sorteadas`() = assertExact(
        WordPasswordSpec(
            WordSource.Independent(2),
            separator = Separator.HYPHEN,
            substitution = Substitution.HEAVY,
            mixedCase = true,
            digits = false,
            decoration = tidy(0, 0)
        )
    )

    @Test
    fun `frase com trocas, maiuscula sorteada, ponto e numero, como no modo hibrido`() = assertExact(
        // Sem símbolo acrescentado (o ponto já é um), para os caminhos a percorrer caberem no teste.
        WordPasswordSpec(
            WordSource.Natural(2),
            separator = Separator.DOT,
            substitution = Substitution.HEAVY,
            mixedCase = true,
            decoration = tidy(1, 0)
        )
    )

    @Test
    fun `frase so em minusculas, com as palavras separadas por hifen`() = assertExact(
        WordPasswordSpec(WordSource.Natural(3), uppercase = false, digits = false, separator = Separator.HYPHEN, decoration = tidy(0, 0))
    )

    @Test
    fun `sem separador a maiuscula sorteada nao entra, e a conta continua exata`() {
        val spec = WordPasswordSpec(WordSource.Natural(2), symbols = false, mixedCase = true, decoration = tidy(1, 0))

        assertExact(spec, lexicon = boundaries)
        // Só as iniciais são maiúsculas: é por elas que se vê onde cada palavra começa.
        val generator = PasswordGenerator(Random(1), lazyOf(boundaries))
        repeat(200) {
            val password = assertNotNull(generator.words(spec)).value
            assertTrue(Regex("(?:[A-Z][a-z]+)+[0-9]").matches(password), password)
        }
    }

    @Test
    fun `o separador sorteado nunca se confunde com uma letra trocada`() {
        // "sol" + "rapaz" e "solar" + "paz": com "@" no papel de separador e o "a" trocado por "@", as
        // duas listas dariam "sol@r@p@z". Só minúsculas, e também com a maiúscula sorteada.
        val pairs = Lexicon.parse(listOf("@ palavra", "sol solar rapaz paz"))
        for (mixed in listOf(false, true)) {
            assertExact(
                WordPasswordSpec(
                    WordSource.Independent(2),
                    uppercase = mixed,
                    digits = false,
                    separator = Separator.RANDOM,
                    substitution = Substitution.HEAVY,
                    mixedCase = mixed,
                    decoration = tidy(0, 0)
                ),
                lexicon = pairs
            )
        }
    }

    @Test
    fun `o simbolo acrescentado entre duas palavras emendadas nunca se confunde com uma letra trocada`() {
        // Só minúsculas, sem separador e sem números: o símbolo no meio é o que separa as palavras. Se
        // fosse "@", "sol" + "@" + "r@p@z" e "sol@r" + "@" + "p@z" dariam a mesma senha.
        // Com trocas leves também: "sol" + "@" + "r@bolo" e "sol@r" + "@" + "bolo".
        val cases = mapOf(
            Substitution.HEAVY to Lexicon.parse(listOf("@ palavra", "sol solar rapaz paz")),
            Substitution.LIGHT to Lexicon.parse(listOf("@ palavra", "sol solar rabolo bolo"))
        )
        for ((substitution, pairs) in cases) {
            assertExact(
                WordPasswordSpec(
                    WordSource.Independent(2),
                    uppercase = false,
                    digits = false,
                    placement = Placement.INSIDE,
                    substitution = substitution,
                    decoration = tidy(0, 1)
                ),
                lexicon = pairs
            )
        }
    }

    @Test
    fun `uma palavra so nao sorteia separador`() = assertExact(
        WordPasswordSpec(
            WordSource.Independent(1),
            separator = Separator.RANDOM,
            substitution = Substitution.HEAVY,
            decoration = tidy(1, 0)
        )
    )

    @Test
    fun `palavras do usuario com numeros em volta, no meio e em posicao sorteada`() {
        for (placement in Placement.entries) {
            assertExact(
                WordPasswordSpec(
                    WordSource.Custom("casa azul"),
                    separator = Separator.DOT,
                    placement = placement,
                    substitution = Substitution.LIGHT,
                    decoration = tidy(2, 1)
                ),
                // "casa" tem seis trocas possíveis (três letras, duas opções cada) e "azul", uma. A posição
                // "variada" ainda escolhe entre fim, início, em volta e a única junção.
                uncountedChoices = if (placement == Placement.MIXED) 24 else 6
            )
        }
    }

    @Test
    fun `uma palavra so do usuario, partida no meio pelos numeros`() = assertExact(
        WordPasswordSpec(
            WordSource.Custom("caramelo"),
            symbols = false,
            placement = Placement.MIXED,
            substitution = Substitution.HEAVY,
            decoration = tidy(2, 0)
        ),
        // Seis maneiras de trocar duas das quatro letras com troca, uma de quatro posições e, no meio,
        // um de cinco pontos de corte dentro de "caramelo".
        uncountedChoices = 6 * 20
    )

    @Test
    fun `nas palavras do usuario so o que e acrescentado conta`() {
        // Trocas e maiúsculas sorteadas à vontade: a entropia informada é a dos dois dígitos e do símbolo,
        // que, com trocas ligadas, sai dos dez símbolos que não são troca de letra.
        val spec =
            WordPasswordSpec(
                WordSource.Custom("caramelo azul"),
                substitution = Substitution.HEAVY,
                mixedCase = true,
                decoration = tidy(2, 1)
            )
        val generator = PasswordGenerator(Random(1))

        repeat(50) { assertEquals(Draw.log2(100.0 * 10), assertNotNull(generator.words(spec)).entropyBits, 1e-9) }
    }

    @Test
    fun `o trecho de caracteres sorteados da a mesma chance a todo texto valido`() {
        // Alfabeto "ab1x", três posições, com ao menos uma letra de "ab" e o "1": 64 textos ao todo,
        // menos 8 sem "a" nem "b", menos 27 sem "1", mais o "xxx" tirado duas vezes. Sobram 30.
        assertEquals(BigInteger.valueOf(30), Draw.countBlocks(listOf(2, 1), 4, 3))
        val random = Random(20261130)
        val seen = HashMap<String, Int>()
        val samples = 60_000

        repeat(samples) {
            val draw = Draw(random)
            val text = draw.block(listOf("ab", "1"), "x", 3)
            assertEquals(Draw.log2(30.0), draw.bits, 1e-9)
            assertTrue(text.any { it in "ab" } && '1' in text, text)
            seen.merge(text, 1, Int::plus)
        }

        assertEquals(30, seen.size)
        // Esperado: 2.000 de cada. Com 60 mil sorteios o desvio padrão é de uns 44; 250 é folga de sobra.
        assertTrue(seen.values.all { abs(it - samples / 30) < 250 }, "$seen")
    }

    @Test
    fun `a entropia do reforco aleatorio e a do trecho sorteado e a palavra do usuario nao soma nada`() {
        val generator = PasswordGenerator(Random(1))
        val plain = WordTuning(substitution = Substitution.NONE)

        val alone =
            assertNotNull(
                generator.words(WordPasswordSpec.preset(WordStrategy.CUSTOM, Difficulty.EASY, plain.copy(filler = 0), "caramelo"))
            )
        val digits =
            assertNotNull(
                generator.words(
                    WordPasswordSpec.preset(WordStrategy.CUSTOM, Difficulty.EASY, plain.copy(filler = 4, symbols = false), "caramelo")
                )
            )
        val easy = assertNotNull(generator.words(WordPasswordSpec.preset(WordStrategy.CUSTOM, Difficulty.EASY, plain, "caramelo")))

        // "Caramelo" sem nada sorteado: quem conhece a palavra acerta de primeira.
        assertEquals(0.0, alone.entropyBits, 1e-9)
        // "Caramelo2703": dez mil combinações de quatro dígitos.
        assertEquals(Draw.log2(10_000.0), digits.entropyBits, 1e-9)
        // Fácil: cinco caracteres entre números e símbolos, com ao menos um de cada (23^5 - 10^5 - 13^5).
        assertEquals(Draw.log2(5_965_050.0), easy.entropyBits, 1e-9)
    }

    @Test
    fun `cada palavra sorteada soma log2 do tamanho da lista`() {
        val lexicon = Lexicon.portuguese.value
        val generator = PasswordGenerator(Random(1))
        val plain =
            WordPasswordSpec(
                WordSource.Independent(4),
                uppercase = false,
                digits = false,
                separator = Separator.HYPHEN,
                decoration = tidy(0, 0)
            )

        val all = assertNotNull(generator.words(plain))
        val short = assertNotNull(generator.words(plain.copy(source = WordSource.Independent(3, shortOnly = true))))

        assertEquals(4 * Draw.log2(lexicon.words.size.toDouble()), all.entropyBits, 1e-9)
        assertEquals(3 * Draw.log2(lexicon.shortWords.size.toDouble()), short.entropyBits, 1e-9)
        assertTrue(all.entropyBits >= 48.0, "quatro palavras deveriam passar de 48 bits")
    }

    private companion object {
        const val MAX_RUNS = 3_000_000
    }
}

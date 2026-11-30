package io.github.danielfreitasdev.sigilo.core.generator

import io.github.danielfreitasdev.sigilo.core.strength.StrengthEstimator
import io.github.danielfreitasdev.sigilo.core.strength.StrengthLevel
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PasswordGeneratorTest {
    private val symbols = PasswordGenerator.SYMBOLS

    /** Roda a mesma verificação com muitas sementes: um gerador só é confiável se acertar sempre. */
    private fun forManySeeds(check: (PasswordGenerator) -> Unit) {
        for (seed in 1L..300L) check(PasswordGenerator(Random(seed)))
    }

    @Test
    fun `senha aleatoria tem o tamanho pedido e ao menos um caractere de cada tipo`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            val spec = RandomPasswordSpec.forDifficulty(difficulty)
            val password = generator.random(spec)

            assertEquals(spec.length, password.length)
            assertTrue(password.any(Char::isUpperCase), password)
            assertTrue(password.any(Char::isLowerCase), password)
            assertTrue(password.any(Char::isDigit), password)
            assertEquals(spec.symbols, password.any { it in symbols }, password)
            assertTrue(password.all { it.isLetterOrDigit() || it in symbols }, password)
        }
    }

    @Test
    fun `tipos desligados nunca aparecem`() = forManySeeds { generator ->
        val onlyDigits = generator.random(RandomPasswordSpec(8, uppercase = false, lowercase = false, symbols = false))
        val noSymbolsNoDigits = generator.random(RandomPasswordSpec(24, digits = false, symbols = false))

        assertTrue(onlyDigits.all(Char::isDigit), onlyDigits)
        assertTrue(noSymbolsNoDigits.all(Char::isLetter), noSymbolsNoDigits)
    }

    @Test
    fun `evitar caracteres parecidos remove O 0 o I l 1`() = forManySeeds { generator ->
        val password = generator.random(RandomPasswordSpec(64, avoidAmbiguous = true))

        assertTrue(password.none { it in "O0oIl1" }, password)
    }

    @Test
    fun `tamanho minimo igual ao numero de tipos ainda inclui todos`() = forManySeeds { generator ->
        val password = generator.random(RandomPasswordSpec(4))

        assertTrue(password.any(Char::isUpperCase) && password.any(Char::isLowerCase), password)
        assertTrue(password.any(Char::isDigit) && password.any { it in symbols }, password)
    }

    @Test
    fun `receita impossivel e recusada`() {
        val generator = PasswordGenerator(Random(1))

        assertFailsWith<IllegalArgumentException> {
            generator.random(
                RandomPasswordSpec(12, uppercase = false, lowercase = false, digits = false, symbols = false)
            )
        }
        assertFailsWith<IllegalArgumentException> { generator.random(RandomPasswordSpec(3)) }
        assertFailsWith<IllegalArgumentException> { generator.random(RandomPasswordSpec(65)) }
    }

    @Test
    fun `a dificuldade maior gera senha mais longa`() {
        val lengths = Difficulty.entries.map { RandomPasswordSpec.forDifficulty(it).length }

        assertEquals(lengths.sorted(), lengths)
        assertEquals(lengths.distinct(), lengths)
    }

    @Test
    fun `senha com palavra mantem a palavra reconhecivel`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            val password = assertNotNull(generator.fromWord(WordPasswordSpec("Daniel", difficulty)))

            // Cada letra pode aparecer como ela mesma (maiúscula ou minúscula) ou como seu trocadilho.
            assertTrue(Regex("[dD][aA@4][nN][iI!1][eE3][lL1]").containsMatchIn(password), password)
        }
    }

    @Test
    fun `senha com palavra tem os tipos pedidos e cresce com a dificuldade`() = forManySeeds { generator ->
        val lengths = Difficulty.entries.map { difficulty ->
            val password = assertNotNull(generator.fromWord(WordPasswordSpec("cachorro", difficulty)))
            assertTrue(password.any(Char::isUpperCase), password)
            assertTrue(password.any(Char::isLowerCase), password)
            assertTrue(password.any(Char::isDigit), password)
            assertTrue(password.any { it in symbols }, password)
            assertTrue(password.all { it.isLetterOrDigit() || it in symbols }, password)
            password.length
        }

        assertEquals(listOf(13, 16, 19, 27), lengths)
    }

    @Test
    fun `cada dificuldade entrega mais forca mesmo para quem conhece a palavra`() {
        val estimator = StrengthEstimator()
        val generator = PasswordGenerator(Random(11))

        val levels = Difficulty.entries.map { difficulty ->
            // A pior das 20 amostras é o que vale: o usuário recebe qualquer uma delas.
            (1..20).minOf {
                val password = assertNotNull(generator.fromWord(WordPasswordSpec("cachorro", difficulty)))
                estimator.estimate(password, relatedWords = listOf("cachorro")).level
            }
        }

        assertEquals(listOf(StrengthLevel.WEAK, StrengthLevel.FAIR, StrengthLevel.STRONG, StrengthLevel.EXCELLENT), levels)
    }

    @Test
    fun `sem numeros e sem simbolos a senha com palavra so tem letras`() = forManySeeds { generator ->
        val spec = WordPasswordSpec("Daniel", Difficulty.HARD, digits = false, symbols = false)
        val password = assertNotNull(generator.fromWord(spec))

        assertTrue(password.all(Char::isLetter), password)
        assertTrue(password.contains("daniel", ignoreCase = true), password)
    }

    @Test
    fun `sem maiusculas a senha com palavra nao tem nenhuma`() = forManySeeds { generator ->
        val password =
            assertNotNull(generator.fromWord(WordPasswordSpec("Daniel", Difficulty.EXTREME, uppercase = false)))

        assertTrue(password.none(Char::isUpperCase), password)
    }

    @Test
    fun `palavra toda substituivel ainda ganha a maiuscula pedida`() = forManySeeds { generator ->
        // "sis" pode virar "$1$": a maiúscula precisa vir do trecho aleatório.
        val password = assertNotNull(generator.fromWord(WordPasswordSpec("sis", Difficulty.EXTREME)))

        assertTrue(password.any(Char::isUpperCase), password)
    }

    @Test
    fun `no nivel facil o trecho aleatorio vem depois da palavra`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord(WordPasswordSpec("Daniel", Difficulty.EASY)))

        assertTrue(Regex("^[dD][aA@4][nN][iI!1][eE3][lL1]").containsMatchIn(password), password)
    }

    @Test
    fun `acentos saem e varias palavras se juntam`() {
        assertEquals("SaoJoao", PasswordGenerator.sanitizeWord("São João"))
        assertEquals("saojoao", PasswordGenerator.sanitizeWord("são joão", capitalizeWords = false))
        assertEquals("coracao", PasswordGenerator.sanitizeWord("  coração!! "))
        assertEquals(PasswordGenerator.MAX_WORD_LENGTH, PasswordGenerator.sanitizeWord("a".repeat(80)).length)
    }

    @Test
    fun `palavra sem letra nem numero nao gera senha`() {
        val generator = PasswordGenerator(Random(1))

        assertNull(generator.fromWord(WordPasswordSpec("")))
        assertNull(generator.fromWord(WordPasswordSpec("  !!! ")))
    }

    @Test
    fun `sugestoes sao distintas e nunca repetem senha ja usada`() {
        val generator = PasswordGenerator(Random(7))
        val used = generator.suggestions(3) { generator.fromWord(WordPasswordSpec("Daniel", Difficulty.EASY)) }.toSet()

        // Mesma semente: sem a exclusão, as três primeiras sugestões seriam exatamente as já usadas.
        val fresh = PasswordGenerator(Random(7))
        val suggestions = fresh.suggestions(6, exclude = used) {
            fresh.fromWord(WordPasswordSpec("Daniel", Difficulty.EASY))
        }

        assertEquals(6, suggestions.size)
        assertEquals(6, suggestions.toSet().size)
        assertFalse(suggestions.any { it in used })
    }

    @Test
    fun `tipo desligado nao aparece nem quando vem da propria palavra`() {
        val words = listOf("Rua123", "2024", "sis", "Daniel")
        val switches = listOf(false, true)
        for (seed in 1L..40L) {
            val generator = PasswordGenerator(Random(seed))
            for (word in words) {
                for (difficulty in Difficulty.entries) {
                    for (uppercase in switches) {
                        for (digits in switches) {
                            for (symbols in switches) {
                                val spec = WordPasswordSpec(word, difficulty, uppercase, digits, symbols)
                                val password = generator.fromWord(spec)
                                val label = "$word $spec semente $seed: $password"
                                if (word == "2024" && !digits) {
                                    // Sem números não sobra nada da palavra: mesmo resultado de palavra vazia.
                                    assertNull(password, label)
                                    continue
                                }
                                assertNotNull(password, label)
                                if (!uppercase) assertFalse(password.any(Char::isUpperCase), label)
                                if (!digits) assertFalse(password.any(Char::isDigit), label)
                                if (!symbols) assertTrue(password.all(Char::isLetterOrDigit), label)
                                assertTrue(password.all { it.isLetterOrDigit() || it in PasswordGenerator.SYMBOLS }, label)
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `com simbolos e sem numeros os trocadilhos de Daniel sao so arroba e exclamacao`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            val spec = WordPasswordSpec("Daniel", difficulty, digits = false, symbols = true)
            val password = assertNotNull(generator.fromWord(spec))

            // A palavra aparece com cada letra igual ou trocada pelo único trocadilho sem número dela.
            val disguised = Regex("[dD][aA@][nN][iI!][eE][lL]").findAll(password).map { it.value }.toList()
            assertTrue(disguised.any { '@' in it || '!' in it }, "$difficulty: $password")
            assertFalse(password.any(Char::isDigit), password)
        }
    }

    @Test
    fun `o texto de depuracao da receita nao revela a palavra`() {
        val spec = WordPasswordSpec("NomeDoFilho", Difficulty.HARD)

        assertFalse("NomeDoFilho" in spec.toString(), spec.toString())
        assertFalse("nomedofilho" in spec.toString().lowercase(), spec.toString())
    }

    @Test
    fun `sugestoes param quando nao ha mais o que gerar`() {
        val generator = PasswordGenerator(Random(1))

        assertEquals(emptyList(), generator.suggestions(5) { null })
        assertEquals(listOf("fixa"), generator.suggestions(5) { "fixa" })
        assertEquals(emptyList(), generator.suggestions(5, exclude = setOf("fixa")) { "fixa" })
    }

    @Test
    fun `os exemplos da documentacao sao trocadilhos que o gerador produz de verdade`() {
        // O README e a documentação do código mostram estes exemplos. Uma versão anterior mostrava
        // trocadilhos com mais trocas do que o gerador faz numa palavra desse tamanho.
        fun produces(word: String, disguised: String): Boolean = (1L..3_000L).any { seed ->
            Difficulty.entries.any { difficulty ->
                PasswordGenerator(Random(seed)).fromWord(WordPasswordSpec(word, difficulty))?.contains(disguised) == true
            }
        }

        assertTrue(produces("cachorro", "C@ch0rro"), "README: cachorro vira C@ch0rro")
        assertTrue(produces("Marina", "M@r!na"), "documentação do gerador: Marina vira M@r!na")
    }
}

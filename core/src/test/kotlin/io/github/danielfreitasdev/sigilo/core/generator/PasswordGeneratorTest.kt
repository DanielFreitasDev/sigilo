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

    /** A receita do modo personalizado para [word], no nível [difficulty], com as escolhas de [tuning]. */
    private fun custom(word: String, difficulty: Difficulty = Difficulty.MEDIUM, tuning: WordTuning = WordTuning()) =
        WordPasswordSpec.preset(WordStrategy.CUSTOM, difficulty, tuning, word)

    private fun PasswordGenerator.fromWord(
        word: String,
        difficulty: Difficulty = Difficulty.MEDIUM,
        tuning: WordTuning = WordTuning()
    ): String? = words(custom(word, difficulty, tuning))?.value

    // ---------------------------------------------------------------- senha aleatória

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
    fun `toda senha aleatoria valida tem a mesma chance de sair`() {
        // Quatro caracteres, só números e símbolos. Das 241.280 senhas com ao menos um de cada, 101.400
        // têm dois números e dois símbolos: 42,0%. O método antigo (garantir um de cada tipo, completar
        // com qualquer um e embaralhar) dava mais chance às senhas equilibradas e chegava a 49,2%.
        val generator = PasswordGenerator(Random(20261130))
        val spec = RandomPasswordSpec(4, uppercase = false, lowercase = false)
        val samples = 100_000

        val balanced = (1..samples).count { generator.random(spec).count(Char::isDigit) == 2 }

        assertEquals(0.4203, balanced.toDouble() / samples, 0.008)
    }

    @Test
    fun `a entropia da senha aleatoria e a conta exata das senhas possiveis`() {
        // Um tipo só: todas as combinações valem.
        assertEquals(8 * Draw.log2(10.0), RandomPasswordSpec(8, uppercase = false, lowercase = false, symbols = false).entropyBits, 1e-9)
        // Números e símbolos em quatro posições: as 241.280 do teste acima.
        assertEquals(Draw.log2(241_280.0), RandomPasswordSpec(4, uppercase = false, lowercase = false).entropyBits, 1e-9)
        // Os quatro níveis do app, do mais fraco ao mais forte (a documentação cita estes números).
        val bits = Difficulty.entries.map { RandomPasswordSpec.forDifficulty(it).entropyBits }
        assertEquals(listOf(69, 99, 124, 199), bits.map { it.toInt() })
    }

    // ---------------------------------------------------------------- palavra do usuário

    @Test
    fun `senha com palavra mantem a palavra reconhecivel`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            val password = assertNotNull(generator.fromWord("Daniel", difficulty))

            // Cada letra pode aparecer como ela mesma (maiúscula ou minúscula) ou como seu trocadilho.
            assertTrue(Regex("[dD][aA@4][nN][iI!1][eE3][lL1]").containsMatchIn(password), password)
        }
    }

    @Test
    fun `senha com palavra tem os tipos pedidos e cresce com a dificuldade`() = forManySeeds { generator ->
        val lengths = Difficulty.entries.map { difficulty ->
            val password = assertNotNull(generator.fromWord("cachorro", difficulty))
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
                val password = assertNotNull(generator.words(custom("cachorro", difficulty)))
                estimator.estimate(password.value, relatedWords = listOf("cachorro"), entropyBits = password.entropyBits).level
            }
        }

        assertEquals(listOf(StrengthLevel.WEAK, StrengthLevel.FAIR, StrengthLevel.STRONG, StrengthLevel.EXCELLENT), levels)
    }

    @Test
    fun `sem numeros e sem simbolos a senha com palavra so tem letras`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord("Daniel", Difficulty.HARD, WordTuning(digits = false, symbols = false)))

        assertTrue(password.all(Char::isLetter), password)
        assertTrue(password.contains("daniel", ignoreCase = true), password)
    }

    @Test
    fun `sem maiusculas a senha com palavra nao tem nenhuma`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord("Daniel", Difficulty.EXTREME, WordTuning(uppercase = false)))

        assertTrue(password.none(Char::isUpperCase), password)
    }

    @Test
    fun `sem minusculas a senha com palavra nao tem nenhuma`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord("Daniel", Difficulty.EXTREME, WordTuning(lowercase = false)))

        assertTrue(password.none(Char::isLowerCase), password)
        assertTrue(password.any(Char::isUpperCase), password)
    }

    @Test
    fun `palavra toda substituivel ainda ganha a maiuscula pedida`() = forManySeeds { generator ->
        // Em "sis" toda letra tem trocadilho; a inicial nunca é trocada e leva a maiúscula.
        val password = assertNotNull(generator.fromWord("sis", Difficulty.EXTREME))

        assertTrue(password.any(Char::isUpperCase), password)
    }

    @Test
    fun `palavra sem letras recebe a maiuscula pedida no trecho aleatorio`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            val password = assertNotNull(generator.fromWord("2024", difficulty))

            assertTrue(password.any(Char::isUpperCase), "$difficulty: $password")
        }
    }

    @Test
    fun `palavra sem minusculas recebe a minuscula pedida no trecho aleatorio`() = forManySeeds { generator ->
        for (difficulty in Difficulty.entries) {
            for (word in listOf("2024", "NASA")) {
                val password = assertNotNull(generator.fromWord(word, difficulty, WordTuning(substitution = Substitution.NONE)))

                assertTrue(password.any(Char::isLowerCase), "$word $difficulty: $password")
            }
        }
    }

    @Test
    fun `palavra curta demais para ser partida leva os numeros no fim`() = forManySeeds { generator ->
        val inside = WordTuning(placement = Placement.INSIDE, substitution = Substitution.NONE, symbols = false, filler = 2)

        // Três letras não deixam duas de cada lado; com quatro, o corte é no meio.
        assertTrue(Regex("Sol[0-9]{2}").matches(assertNotNull(generator.fromWord("sol", Difficulty.EASY, inside))))
        assertTrue(Regex("Ga[0-9]{2}to").matches(assertNotNull(generator.fromWord("gato", Difficulty.EASY, inside))))
        // Com uma letra só e a posição variada, sobram o início, o fim e em volta. A minúscula pedida,
        // que a palavra não tem, vem no reforço.
        val single = assertNotNull(generator.fromWord("s", Difficulty.EASY, inside.copy(placement = Placement.MIXED)))
        assertTrue(Regex("[0-9a-z]{0,2}S[0-9a-z]{0,2}").matches(single) && single.length == 3, single)
    }

    @Test
    fun `com o reforco entre duas palavras o separador continua aparecendo`() = forManySeeds { generator ->
        val tuning =
            WordTuning(
                placement = Placement.INSIDE,
                separator = Separator.RANDOM,
                substitution = Substitution.NONE,
                digits = false,
                filler = 0
            )
        val bare = assertNotNull(generator.fromWord("casa azul", Difficulty.EASY, tuning))
        val reinforced = assertNotNull(generator.fromWord("casa azul", Difficulty.MEDIUM, tuning.copy(filler = 3)))

        assertTrue(Regex("Casa[${Regex.escape(symbols)}]Azul").matches(bare), bare)
        // "Casa", três caracteres, o separador e "Azul": o separador sorteado não some.
        assertTrue(Regex("Casa.{3}[${Regex.escape(symbols)}]Azul").matches(reinforced), reinforced)
    }

    @Test
    fun `no nivel facil o trecho aleatorio vem depois da palavra`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord("Daniel", Difficulty.EASY))

        assertTrue(Regex("^[dD][aA@4][nN][iI!1][eE3][lL1]").containsMatchIn(password), password)
    }

    @Test
    fun `acentos saem e as palavras digitadas ficam separadas`() {
        assertEquals(listOf("Sao", "Joao"), PasswordGenerator.customWords("São João"))
        assertEquals(listOf("coracao"), PasswordGenerator.customWords("  coração!! "))
        assertEquals(listOf("cafe", "com", "canela"), PasswordGenerator.customWords("café, com/canela"))
        assertEquals(listOf("Rua"), PasswordGenerator.customWords("Rua123", keepDigits = false))
        assertEquals(emptyList(), PasswordGenerator.customWords("2024", keepDigits = false))
        assertEquals(PasswordGenerator.MAX_WORD_LENGTH, PasswordGenerator.customWords("a".repeat(80)).single().length)
        // O limite vale para a soma das palavras: a última é cortada e as seguintes ficam de fora.
        assertEquals(listOf("a".repeat(20), "bbbb"), PasswordGenerator.customWords("a".repeat(20) + " bbbbbbbb cc"))
    }

    @Test
    fun `varias palavras do usuario entram todas e na ordem digitada`() = forManySeeds { generator ->
        val plain = WordTuning(substitution = Substitution.NONE, placement = Placement.END)

        val joined = assertNotNull(generator.fromWord("café com canela", Difficulty.EASY, plain))
        val dotted = assertNotNull(generator.fromWord("café com canela", Difficulty.EASY, plain.copy(separator = Separator.DOT)))

        assertTrue(joined.startsWith("CafeComCanela"), joined)
        assertTrue(dotted.startsWith("Cafe.Com.Canela"), dotted)
    }

    @Test
    fun `palavra sem letra nem numero nao gera senha`() {
        val generator = PasswordGenerator(Random(1))

        assertNull(generator.fromWord(""))
        assertNull(generator.fromWord("  !!! "))
        assertNull(generator.fromWord("2024", tuning = WordTuning(digits = false)))
    }

    @Test
    fun `sugestoes sao distintas e nunca repetem senha ja usada`() {
        val generator = PasswordGenerator(Random(7))
        val used = generator.generated(3) { generator.words(custom("Daniel", Difficulty.EASY)) }.map { it.value }.toSet()

        // Mesma semente: sem a exclusão, as três primeiras sugestões seriam exatamente as já usadas.
        val fresh = PasswordGenerator(Random(7))
        val suggestions = fresh.generated(6, exclude = used) { fresh.words(custom("Daniel", Difficulty.EASY)) }.map { it.value }

        assertEquals(6, suggestions.size)
        assertEquals(6, suggestions.toSet().size)
        assertFalse(suggestions.any { it in used })
    }

    @Test
    fun `tipo desligado nao aparece nem quando vem da propria palavra`() {
        val words = listOf("Rua123", "2024", "sis", "Daniel", "meu cachorro")
        val switches = listOf(false, true)
        for (seed in 1L..40L) {
            val generator = PasswordGenerator(Random(seed))
            for (word in words) {
                for (difficulty in Difficulty.entries) {
                    for (uppercase in switches) {
                        for (digits in switches) {
                            for (symbols in switches) {
                                val tuning = WordTuning(uppercase = uppercase, digits = digits, symbols = symbols)
                                val password = generator.fromWord(word, difficulty, tuning)
                                val label = "$word $difficulty $tuning semente $seed: $password"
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
            val password = assertNotNull(generator.fromWord("Daniel", difficulty, WordTuning(digits = false)))

            // A palavra aparece com cada letra igual ou trocada pelo único trocadilho sem número dela.
            val disguised = Regex("[dD][aA@][nN][iI!][eE][lL]").findAll(password).map { it.value }.toList()
            assertTrue(disguised.any { '@' in it || '!' in it }, "$difficulty: $password")
            assertFalse(password.any(Char::isDigit), password)
        }
    }

    @Test
    fun `as trocas de letras preservam a inicial e nunca pegam duas letras vizinhas`() = forManySeeds { generator ->
        for (substitution in listOf(Substitution.LIGHT, Substitution.HEAVY)) {
            // Sem maiúsculas sorteadas e sem trecho aleatório: o que mudou na palavra foi só a troca.
            val spec = custom("esteticista", Difficulty.EASY, WordTuning(substitution = substitution, filler = 0))
            val password = assertNotNull(generator.words(spec)).value

            assertEquals("esteticista".length, password.length, password)
            assertEquals('E', password.first(), password)
            val swapped = password.indices.filter { !password[it].isLetter() }
            assertTrue(swapped.isNotEmpty(), "nenhuma troca em $password")
            assertTrue(swapped.zipWithNext().none { (a, b) -> b == a + 1 }, "trocas vizinhas em $password")
        }
    }

    @Test
    fun `o l nunca e trocado, porque o 1 ja vale pelo i`() = forManySeeds { generator ->
        // Se "i" e "l" virassem ambos "1", "bala" e "baia" dariam a mesma senha, e "p1nce1" não se lê.
        for (word in listOf("pincel", "bala", "leal")) {
            val spec = custom(word, Difficulty.EXTREME, WordTuning(symbols = false, substitution = Substitution.HEAVY, filler = 0))
            val password = assertNotNull(generator.words(spec)).value

            assertEquals(word.count { it == 'l' }, password.count { it.equals('l', ignoreCase = true) }, password)
        }
    }

    @Test
    fun `cada numero ou simbolo de troca vale por uma letra so`() {
        val substitutes = WordComposer.LEET_SYMBOLS.values + WordComposer.LEET_DIGITS.values

        assertEquals(substitutes.size, substitutes.toSet().size, "um mesmo caractere substitui duas letras: $substitutes")
    }

    @Test
    fun `mesmo com muitas trocas no maximo metade das letras trocaveis muda`() = forManySeeds { generator ->
        // "psicologo" tem seis letras com troca possível depois da inicial (o "l" fica, por causa do "i").
        val spec = custom("psicologo", Difficulty.EASY, WordTuning(substitution = Substitution.HEAVY, filler = 0))
        val password = assertNotNull(generator.words(spec)).value

        assertTrue(password.count { !it.isLetter() } in 2..3, password)
    }

    @Test
    fun `nos niveis altos cada palavra ganha no maximo uma maiuscula alem da inicial`() = forManySeeds { generator ->
        val spec = custom("meu cachorro caramelo", Difficulty.EXTREME, WordTuning(separator = Separator.DOT, filler = 0))
        val words = assertNotNull(generator.words(spec)).value.split('.')

        assertEquals(3, words.size)
        assertTrue(words.all { it.first().isUpperCase() && it.count(Char::isUpperCase) <= 2 }, "$words")
    }

    @Test
    fun `nas palavras do usuario a maiuscula sorteada entra mesmo sem separador`() {
        // As palavras do usuário são conhecidas e não somam bits: emendadas, também ganham a maiúscula
        // a mais dos níveis altos, como com separador. Nas palavras sorteadas pelo app, não.
        val spec = custom("meu cachorro caramelo", Difficulty.EXTREME, WordTuning(filler = 0, substitution = Substitution.NONE))
        var raised = 0

        forManySeeds { generator ->
            val password = assertNotNull(generator.words(spec)).value
            assertTrue(password.equals("MeuCachorroCaramelo", ignoreCase = true) && password.count(Char::isUpperCase) in 3..6, password)
            if (password.count(Char::isUpperCase) > 3) raised++
        }

        assertTrue(raised > 200, "só $raised de 300 senhas com maiúscula a mais")
    }

    @Test
    fun `o separador sorteado nunca e um simbolo de troca de letra`() = forManySeeds { generator ->
        val tuning = WordTuning(separator = Separator.RANDOM, wordCount = 3, uppercase = false, substitution = Substitution.HEAVY)
        val password = assertNotNull(generator.words(WordPasswordSpec.preset(WordStrategy.PASSPHRASE, Difficulty.EASY, tuning))).value
        // As junções ficam nos lugares em que a palavra seguinte começa; trocas nunca pegam a inicial.
        val separators = Regex("[a-z0-9@!$]+([^a-z0-9@!$])[a-z0-9@!$]+\\1[a-z0-9@!$]+").matchEntire(password)

        assertNotNull(separators, password)
        assertFalse(separators.groupValues[1].single() in "@!$", password)
    }

    @Test
    fun `com trocas ligadas o simbolo acrescentado nunca e um simbolo de troca`() = forManySeeds { generator ->
        // Híbrida tem trocas de letras; os "@", "!" e "$" da senha são todos letras trocadas. No nível
        // Médio, com a posição no fim, a senha termina num símbolo e três dígitos.
        val spec = WordPasswordSpec.preset(WordStrategy.HYBRID, Difficulty.MEDIUM, WordTuning(placement = Placement.END))
        val password = assertNotNull(generator.words(spec)).value
        val added = password[password.length - 4]

        assertTrue(added in symbols && password.takeLast(3).all(Char::isDigit), password)
        assertFalse(added in "@!$", password)
    }

    @Test
    fun `sem trocas de letras a palavra entra por extenso`() = forManySeeds { generator ->
        val password = assertNotNull(generator.fromWord("caramelo", Difficulty.EASY, WordTuning(substitution = Substitution.NONE)))

        assertTrue(password.startsWith("Caramelo"), password)
    }

    @Test
    fun `o reforco aleatorio tem o tamanho pedido, inclusive nenhum`() = forManySeeds { generator ->
        val bare = WordTuning(substitution = Substitution.NONE)

        assertEquals("Caramelo", generator.fromWord("caramelo", Difficulty.EASY, bare.copy(filler = 0)))
        for (filler in listOf(1, 2, 4, 24)) {
            val password = assertNotNull(generator.fromWord("caramelo", Difficulty.EASY, bare.copy(filler = filler)))
            assertEquals("Caramelo".length + filler, password.length, password)
            assertTrue(password.startsWith("Caramelo"), password)
        }
        // Só números ligados e quatro de reforço: o formato "Caramelo2703" do pedido do dono.
        val digitsOnly = assertNotNull(generator.fromWord("caramelo", Difficulty.EASY, bare.copy(filler = 4, symbols = false)))
        assertTrue(Regex("^Caramelo[0-9]{4}$").matches(digitsOnly), digitsOnly)
    }

    @Test
    fun `o texto de depuracao da receita nao revela a palavra nem a senha`() {
        val spec = custom("NomeDoFilho", Difficulty.HARD)
        val password = assertNotNull(PasswordGenerator(Random(1)).words(spec))

        assertFalse("nomedofilho" in spec.toString().lowercase(), spec.toString())
        assertFalse(password.value in password.toString(), password.toString())
        assertFalse("nomedofilho" in password.toString().lowercase(), password.toString())
    }

    @Test
    fun `sugestoes param quando nao ha mais o que gerar`() {
        val generator = PasswordGenerator(Random(1))

        assertEquals(emptyList(), generator.suggestions(5) { null })
        assertEquals(listOf("fixa"), generator.suggestions(5) { "fixa" })
        assertEquals(emptyList(), generator.suggestions(5, exclude = setOf("fixa")) { "fixa" })
        assertEquals(emptyList(), generator.generated(5) { null })
        assertEquals(1, generator.generated(5) { GeneratedPassword("fixa", 1.0) }.size)
    }

    @Test
    fun `os exemplos da documentacao sao trocadilhos que o gerador produz de verdade`() {
        // O README e a documentação do código mostram estes exemplos. Uma versão anterior mostrava
        // trocadilhos com mais trocas do que o gerador faz numa palavra desse tamanho.
        fun produces(word: String, disguised: String): Boolean = (1L..3_000L).any { seed ->
            Difficulty.entries.any { difficulty -> PasswordGenerator(Random(seed)).fromWord(word, difficulty)?.contains(disguised) == true }
        }

        assertTrue(produces("cachorro", "C@ch0rro"), "README: cachorro vira C@ch0rro")
        assertTrue(produces("Marina", "M@r!na"), "documentação do gerador: Marina vira M@r!na")
    }

    @Test
    fun `os formatos que o dono pediu para a palavra caramelo saem do gerador`() {
        // Pedido do dono: "Caramelo2703", "27Caramelo03", "C4ramelo2703", "C@ramel0#27". Os dígitos são
        // sorteados, então o que se confere é o formato.
        fun produces(tuning: WordTuning, format: Regex): Boolean = (1L..40_000L).any { seed ->
            PasswordGenerator(Random(seed)).fromWord("caramelo", Difficulty.EASY, tuning)?.let(format::matches) == true
        }
        val digits = WordTuning(symbols = false, filler = 4)

        assertTrue(produces(digits.copy(substitution = Substitution.NONE), Regex("Caramelo[0-9]{4}")))
        assertTrue(produces(digits.copy(substitution = Substitution.NONE, placement = Placement.AROUND), Regex("[0-9]{2}Caramelo[0-9]{2}")))
        assertTrue(produces(digits.copy(substitution = Substitution.NONE, placement = Placement.INSIDE), Regex("Cara[0-9]{4}melo")))
        assertTrue(produces(digits, Regex("C4ramelo[0-9]{4}")))
        assertTrue(produces(WordTuning(filler = 3), Regex("C@ramel0#[0-9]{2}")))
    }
}

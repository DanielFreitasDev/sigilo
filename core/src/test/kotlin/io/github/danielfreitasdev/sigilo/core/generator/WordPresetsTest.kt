package io.github.danielfreitasdev.sigilo.core.generator

import io.github.danielfreitasdev.sigilo.core.strength.StrengthEstimator
import io.github.danielfreitasdev.sigilo.core.strength.StrengthLevel
import java.io.File
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

/** As receitas de cada modo com palavras, nível por nível: o formato das senhas e a força que entregam. */
class WordPresetsTest {
    private val lexicon = Lexicon.portuguese.value
    private val symbols = PasswordGenerator.SYMBOLS
    private val automatic = WordStrategy.entries.filter { it != WordStrategy.CUSTOM }

    private fun samples(
        strategy: WordStrategy,
        difficulty: Difficulty,
        tuning: WordTuning = WordTuning(),
        count: Int = 200,
        seed: Long = 7
    ): List<GeneratedPassword> {
        val generator = PasswordGenerator(Random(seed))
        val spec = WordPasswordSpec.preset(strategy, difficulty, tuning)
        return List(count) { assertNotNull(generator.words(spec)) }
    }

    private fun values(strategy: WordStrategy, difficulty: Difficulty, tuning: WordTuning = WordTuning(), count: Int = 200) =
        samples(strategy, difficulty, tuning, count).map { it.value }

    // ---------------------------------------------------------------- força

    @Test
    fun `cada nivel de cada modo entrega ao menos a forca prometida a quem conhece a receita`() {
        // Fácil resiste minutos, Média dias, Difícil anos e Extrema mais de um século (offline, 10 mil
        // tentativas por segundo). Vale a pior de 150 amostras: o usuário recebe qualquer uma delas.
        val promised = listOf(StrengthLevel.WEAK, StrengthLevel.FAIR, StrengthLevel.STRONG, StrengthLevel.EXCELLENT)
        for (strategy in automatic) {
            val worst = Difficulty.entries.map { difficulty ->
                samples(strategy, difficulty, count = 150).minOf { estimator.estimate(it.value, entropyBits = it.entropyBits).level }
            }
            Difficulty.entries.forEachIndexed { index, difficulty ->
                assertTrue(
                    worst[index] >= promised[index],
                    "$strategy $difficulty entrega ${worst[index]}; o prometido é ${promised[index]}"
                )
            }
        }
    }

    // ---------------------------------------------------------------- pior caso exato

    private fun log2(size: Int): Double {
        assertTrue(size > 0, "grupo de palavras vazio")
        return Draw.log2(size.toDouble())
    }

    private fun nouns(vararg kinds: NounKind) = log2(lexicon.nounsOf(kinds.toSet()).size)

    private fun adjectives(kind: NounKind) = log2(lexicon.adjectivesOf(NaturalGrammar.adjectivesFor(kind)).size)

    /** O menor grupo de adjetivos entre os de [kinds]: o substantivo sorteado pode ser de qualquer um deles. */
    private fun fewestAdjectives(vararg kinds: NounKind) = kinds.minOf(::adjectives)

    private fun complements(kind: NounKind) = when (kind) {
        NounKind.DISH -> nouns(NounKind.PRODUCE, NounKind.SPICE)
        NounKind.NATURE -> nouns(NounKind.TIME)
        else -> nouns(NounKind.MATERIAL)
    }

    /**
     * A menor entropia de uma frase de [size] palavras de conteúdo numa só oração: o sorteio do molde
     * mais o molde mais pobre, com o menor grupo de palavras em cada escolha que depende da anterior.
     * Repete os moldes de `NaturalGrammar`, na mesma ordem; o teste de amostragem abaixo confere que
     * nenhuma frase de verdade fica abaixo deste valor, o que pega um molde novo esquecido aqui.
     */
    private fun clauseFloor(size: Int): Double {
        val a = NounKind.ANIMAL
        val p = NounKind.PERSON
        val o = NounKind.OBJECT
        val actors = nouns(a, p)
        val things = nouns(a, p, o)
        val meals = nouns(NounKind.FOOD, NounKind.DISH)
        val sides = nouns(NounKind.FOOD, NounKind.PRODUCE, NounKind.SPICE)
        val dishes = nouns(NounKind.DISH)
        val heads = nouns(o, NounKind.DISH, NounKind.NATURE)
        val places = nouns(NounKind.PLACE, NounKind.NATURE)
        val verbs = log2(lexicon.verbs.size)
        val placeAdjectives = fewestAdjectives(NounKind.PLACE, NounKind.NATURE)
        val molds = when (size) {
            2 -> listOf(
                log2(lexicon.nouns.size) + fewestAdjectives(*NounKind.entries.toTypedArray()),
                meals + sides,
                heads + listOf(o, NounKind.DISH, NounKind.NATURE).minOf(::complements),
                actors + verbs,
                things + places
            )

            3 -> listOf(
                things + fewestAdjectives(a, p, o) + places,
                actors + verbs + places,
                meals + fewestAdjectives(NounKind.FOOD, NounKind.DISH) + sides,
                heads + listOf(o, NounKind.DISH, NounKind.NATURE).minOf { complements(it) + adjectives(it) },
                actors + fewestAdjectives(a, p) + verbs,
                dishes + complements(NounKind.DISH) + sides
            )

            4 -> listOf(
                actors + fewestAdjectives(a, p) + verbs + places,
                things + fewestAdjectives(a, p, o) + places + placeAdjectives,
                dishes + complements(NounKind.DISH) + adjectives(NounKind.DISH) + sides,
                actors + verbs + places + placeAdjectives
            )

            else -> error("oração de $size palavras")
        }
        return log2(molds.size) + molds.min()
    }

    /** As orações de uma frase com [words] palavras de conteúdo, como `NaturalGrammar` as divide. */
    private fun clauses(words: Int) = when (words) {
        in 2..4 -> listOf(words)
        5 -> listOf(3, 2)
        6 -> listOf(3, 3)
        7 -> listOf(4, 3)
        else -> listOf(4, 4)
    }

    /**
     * A menor entropia que a receita de [strategy] no nível [difficulty] pode informar, para qualquer
     * senha. As trocas de letras e a maiúscula sorteada contam zero: o valor é um limite inferior
     * verdadeiro, e não o menor de algumas amostras.
     */
    private fun floorBits(strategy: WordStrategy, difficulty: Difficulty): Double {
        val spec = WordPasswordSpec.preset(strategy, difficulty)
        val words = when (val source = spec.source) {
            is WordSource.Independent -> source.count * log2(if (source.shortOnly) lexicon.shortWords.size else lexicon.words.size)
            is WordSource.Natural -> clauses(source.count).sumOf(::clauseFloor)
            is WordSource.Custom -> error("a palavra do usuário não tem piso")
        }
        val tidy = spec.decoration as Decoration.Tidy
        val separatorShows = spec.effectiveSeparator != Separator.NONE
        val symbolCount = if (!spec.symbols) {
            0
        } else if (tidy.symbols == 0 && !separatorShows) {
            1
        } else {
            tidy.symbols
        }
        val symbolChoices = if (spec.substitution ==
            Substitution.NONE
        ) {
            PasswordGenerator.SYMBOLS.length
        } else {
            WordComposer.NON_LEET_SYMBOLS.length
        }
        val digits = if (spec.digits) maxOf(1, tidy.digits) else 0
        val separator = if (spec.effectiveSeparator == Separator.RANDOM) log2(WordComposer.NON_LEET_SYMBOLS.length) else 0.0
        return words + digits * log2(10) + symbolCount * log2(symbolChoices) + separator
    }

    @Test
    fun `o pior caso de cada receita cresce a cada nivel e passa do minimo de cada nota`() {
        // Bits que dão um minuto, um dia, um ano e cem anos a 10 mil tentativas por segundo, em média.
        val thresholds = listOf(20.2, 30.7, 39.3, 45.9)
        for (strategy in automatic) {
            val floors = Difficulty.entries.map { floorBits(strategy, it) }

            assertEquals(floors.sorted(), floors, "$strategy: o pior caso deveria crescer com o nível")
            floors.forEachIndexed { index, bits ->
                assertTrue(bits >= thresholds[index], "$strategy ${Difficulty.entries[index]}: o pior caso tem só $bits bits")
            }
        }
    }

    /** A linha do modo que começa com [name] na tabela de "Sobre o gerador", em `docs/SEGURANCA.md`. */
    private fun documentedRow(name: String): List<Int> {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").isFile) dir = dir.parentFile
        val document = File(checkNotNull(dir) { "raiz do repositório não encontrada" }, "docs/SEGURANCA.md").readLines()
        val row = document.singleOrNull { it.startsWith("| $name ") } ?: error("docs/SEGURANCA.md sem a linha \"$name\" na tabela")
        return row.split('|').map(String::trim).filter(String::isNotEmpty).drop(1).map(String::toInt)
    }

    @Test
    fun `nenhuma receita fica abaixo da tabela da documentacao de seguranca`() {
        // docs/SEGURANCA.md, "Sobre o gerador": o pior caso de cada modo, nível por nível, arredondado
        // para baixo. Lido do próprio documento: mudar a tabela ou o código sem mudar o outro falha aqui.
        val documented = mapOf(
            WordStrategy.MEMORABLE to documentedRow("Memorável"),
            WordStrategy.NATURAL to documentedRow("Natural"),
            WordStrategy.HYBRID to documentedRow("Híbrida"),
            WordStrategy.PASSPHRASE to documentedRow("Frase-senha")
        )
        for ((strategy, table) in documented) {
            val floors = Difficulty.entries.map { floorBits(strategy, it) }

            // A tabela mostra o número inteiro de bits do pior caso: nem acima, nem bem abaixo dele.
            assertEquals(table, floors.map { it.toInt() }, "$strategy: piores casos ${floors.map { "%.2f".format(it) }}")
        }
    }

    @Test
    fun `nenhuma senha sorteada fica abaixo do pior caso calculado`() {
        // Liga a conta exata acima aos moldes de verdade: um molde mais pobre acrescentado a
        // `NaturalGrammar` e esquecido em `clauseFloor` apareceria aqui.
        for (strategy in automatic) {
            for (difficulty in Difficulty.entries) {
                val floor = floorBits(strategy, difficulty)
                val lowest = samples(strategy, difficulty, count = 5_000, seed = 41).minOf { it.entropyBits }

                assertTrue(lowest >= floor - 1e-9, "$strategy $difficulty: senha com $lowest bits, abaixo do pior caso calculado $floor")
            }
        }
    }

    @Test
    fun `os exemplos do README existem na lista de palavras e nos moldes`() {
        val nouns = lexicon.nouns.associateBy { it.text }
        val adjectives = lexicon.adjectives.associateBy { it.masculine }
        // "MontanhaVerde!29": substantivo e um adjetivo que combina com a categoria dele.
        assertTrue(assertNotNull(adjectives["verde"]).kind in NaturalGrammar.adjectivesFor(assertNotNull(nouns["montanha"]).kind))
        // "AnelDePrata", "GatoPretoNaVaranda" e "TortaDeLimaoGelada".
        assertEquals(NounKind.OBJECT to NounKind.MATERIAL, assertNotNull(nouns["anel"]).kind to assertNotNull(nouns["prata"]).kind)
        assertEquals(NounKind.ANIMAL, assertNotNull(nouns["gato"]).kind)
        assertEquals("preto", assertNotNull(adjectives["preto"]).agreeingWith(Gender.MASCULINE))
        assertEquals(NounKind.PLACE to Gender.FEMININE, assertNotNull(nouns["varanda"]).let { it.kind to it.gender })
        assertEquals(NounKind.DISH to Gender.FEMININE, assertNotNull(nouns["torta"]).let { it.kind to it.gender })
        assertEquals(NounKind.PRODUCE, assertNotNull(nouns["limao"]).kind)
        assertEquals("gelada", assertNotNull(adjectives["gelado"]).agreeingWith(Gender.FEMININE))
        // "C@f3.Com.C@n3la#825": o café é de comer e beber, e a canela é tempero.
        assertEquals(NounKind.FOOD to NounKind.SPICE, assertNotNull(nouns["cafe"]).kind to assertNotNull(nouns["canela"]).kind)
        // "GatoBola47" e "cavalo-bateria-grampo-janela".
        assertTrue(lexicon.shortWords.containsAll(listOf("gato", "bola")))
        assertTrue(lexicon.words.containsAll(listOf("cavalo", "bateria", "grampo", "janela")))
    }

    @Test
    fun `o teto da receita vale mesmo quando a senha parece complicada`() {
        // "MontanhaVerde!29" tem maiúscula, minúscula, número e símbolo, e mesmo assim sai de uma
        // receita com poucas combinações. O medidor sozinho, sem conhecer a receita, daria mais.
        val easy = samples(WordStrategy.NATURAL, Difficulty.EASY, count = 60)

        for (password in easy) {
            val capped = estimator.estimate(password.value, entropyBits = password.entropyBits)
            assertTrue(capped.bits <= password.entropyBits + 1e-6, "${capped.bits} bits acima do teto de ${password.entropyBits}")
            assertTrue(capped.level <= StrengthLevel.FAIR, "frase curta com nota ${capped.level}")
        }
        val uncapped = easy.count { estimator.estimate(it.value).bits > it.entropyBits + 1 }
        assertTrue(uncapped > easy.size / 2, "o medidor sozinho só passou do teto em $uncapped de ${easy.size}")
    }

    // ---------------------------------------------------------------- formato de cada modo

    @Test
    fun `memoravel sao palavras curtas com inicial maiuscula e um numero no fim`() {
        val shape = Regex("((?:[A-Z][a-z]{2,5}){2})([0-9]{2})")
        val short = lexicon.shortWords.toSet()

        for (password in values(WordStrategy.MEMORABLE, Difficulty.EASY)) {
            val words = assertNotNull(shape.matchEntire(password), password).groupValues[1]
            assertTrue(Regex("[A-Z][a-z]+").findAll(words).all { it.value.lowercase() in short }, password)
        }
    }

    @Test
    fun `natural e uma frase do lexico com simbolo e numero no fim`() {
        val shape = Regex("((?:[A-Z][a-z]+){2,3})([${Regex.escape(symbols)}])([0-9]{2})")
        val forms = (
            lexicon.nouns.map { it.text } + lexicon.adjectives.flatMap { listOf(it.masculine, it.feminine) } +
                lexicon.verbs.map { it.third } +
                Lexicon.CONNECTORS
            ).toSet()

        for (password in values(WordStrategy.NATURAL, Difficulty.EASY)) {
            val phrase = assertNotNull(shape.matchEntire(password), password).groupValues[1]
            assertTrue(Regex("[A-Z][a-z]+").findAll(phrase).all { it.value.lowercase() in forms }, password)
        }
    }

    @Test
    fun `frase-senha sao palavras minusculas do lexico ligadas por hifen`() {
        val words = lexicon.words.toSet()
        val counts = listOf(3, 4, 5, 6)

        Difficulty.entries.forEachIndexed { index, difficulty ->
            for (password in values(WordStrategy.PASSPHRASE, difficulty, count = 60)) {
                val parts = password.split('-')
                assertEquals(counts[index], parts.size, password)
                assertTrue(parts.all { it in words }, password)
            }
        }
    }

    @Test
    fun `hibrida tem ponto entre as palavras, trocas de letras e numeros`() {
        val passwords = values(WordStrategy.HYBRID, Difficulty.HARD)

        assertTrue(passwords.all { '.' in it && it.any(Char::isDigit) && it.any(Char::isUpperCase) }, "$passwords")
        // As palavras de ligação ficam por extenso: é o que mantém a frase legível.
        assertTrue(passwords.none { Regex("(^|\\.)(C0m|D3|N0|N4|N@)(\\.|$)").containsMatchIn(it) }, "$passwords")
        assertTrue(passwords.any { Regex("(^|\\.)(Com|De|No|Na)(\\.|$)").containsMatchIn(it) }, "$passwords")
        assertTrue(passwords.count { p -> p.any { it in "@!$" } } > passwords.size / 2, "poucas trocas por símbolo")
        // A posição dos números varia de uma senha para outra.
        assertTrue(
            passwords.any { it.first().isDigit() } && passwords.any { it.last().isDigit() } &&
                passwords.any { !it.first().isDigit() && !it.last().isDigit() }
        )
    }

    @Test
    fun `nos niveis altos a hibrida sorteia maiusculas no meio das palavras`() {
        // Com ponto entre as palavras, uma maiúscula logo depois de uma minúscula só pode ser sorteada.
        val inner = Regex("[a-z][A-Z]")
        val extreme = values(WordStrategy.HYBRID, Difficulty.EXTREME)

        assertTrue(values(WordStrategy.HYBRID, Difficulty.MEDIUM).none { inner.containsMatchIn(it) })
        assertTrue(extreme.count { inner.containsMatchIn(it) } > 100, "poucas maiúsculas sorteadas: $extreme")
        // No máximo uma por palavra, fora a inicial: nenhuma palavra sai com três maiúsculas.
        assertTrue(extreme.none { p -> p.split('.').any { word -> word.count(Char::isUpperCase) > 2 } }, "$extreme")
    }

    // ---------------------------------------------------------------- escolhas do usuário

    @Test
    fun `a quantidade de palavras pedida e respeitada`() {
        for (count in WordStrategy.PASSPHRASE.wordCounts!!) {
            val passwords = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(wordCount = count), count = 20)
            assertTrue(passwords.all { it.split('-').size == count }, "$count palavras: $passwords")
        }
        for (count in WordStrategy.MEMORABLE.wordCounts!!) {
            val passwords = values(WordStrategy.MEMORABLE, Difficulty.EASY, WordTuning(wordCount = count), count = 20)
            assertTrue(passwords.all { p -> p.count(Char::isUpperCase) == count }, "$count palavras: $passwords")
        }
    }

    @Test
    fun `cada separador aparece em todas as juncoes e sem simbolos nao ha separador`() {
        val separators = mapOf(Separator.HYPHEN to '-', Separator.DOT to '.', Separator.UNDERSCORE to '_')
        for ((separator, char) in separators) {
            val tuning = WordTuning(separator = separator, wordCount = 4, uppercase = false)
            assertTrue(
                values(WordStrategy.PASSPHRASE, Difficulty.EASY, tuning, count = 30).all { p ->
                    p.count { it == char } == 3 &&
                        p.all { it == char || it in 'a'..'z' }
                }
            )
        }
        val random = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(separator = Separator.RANDOM, wordCount = 4))
        // Um símbolo só, repetido nas três junções; de uma senha para outra ele muda.
        assertTrue(random.all { p -> p.filter { it in symbols }.let { it.length == 3 && it.toSet().size == 1 } }, "$random")
        assertTrue(random.map { p -> p.first { it in symbols } }.toSet().size > 8)

        val none = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(symbols = false))
        assertTrue(none.all { p -> p.all { it in 'a'..'z' } }, "$none")
    }

    @Test
    fun `com simbolos ligados e sem separador um simbolo entra mesmo assim`() {
        val passwords = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(separator = Separator.NONE, uppercase = true))

        assertTrue(passwords.all { p -> p.count { it in symbols } == 1 && p.last() in symbols }, "$passwords")
    }

    @Test
    fun `na frase-senha os numeros entram como mais uma palavra`() {
        val end = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(digits = true), count = 30)
        val start = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(digits = true, placement = Placement.START), count = 30)
        val inside = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(digits = true, placement = Placement.INSIDE), count = 30)
        val around = values(WordStrategy.PASSPHRASE, Difficulty.EASY, WordTuning(digits = true, placement = Placement.AROUND), count = 30)

        assertTrue(end.all { Regex("[a-z]+-[a-z]+-[a-z]+-[0-9]{2}").matches(it) }, "$end")
        assertTrue(start.all { Regex("[0-9]{2}-[a-z]+-[a-z]+-[a-z]+").matches(it) }, "$start")
        assertTrue(inside.all { Regex("[a-z]+(-[a-z]+)?-[0-9]{2}-[a-z]+(-[a-z]+)?").matches(it) && it.split('-').size == 4 }, "$inside")
        assertTrue(around.all { Regex("[0-9]-[a-z]+-[a-z]+-[a-z]+-[0-9]").matches(it) }, "$around")
    }

    @Test
    fun `a posicao pedida para o numero e o simbolo e respeitada na frase natural`() {
        val symbol = "[${Regex.escape(symbols)}]"
        val word = "(?:[A-Z][a-z]+)"
        val shapes = mapOf(
            Placement.END to Regex("$word{2,3}$symbol[0-9]{2}"),
            Placement.START to Regex("[0-9]{2}$symbol$word{2,3}"),
            Placement.AROUND to Regex("[0-9]$word{2,3}$symbol[0-9]"),
            Placement.INSIDE to Regex("$word{1,2}$symbol[0-9]{2}$word{1,2}")
        )
        for ((placement, shape) in shapes) {
            val passwords = values(WordStrategy.NATURAL, Difficulty.EASY, WordTuning(placement = placement), count = 60)
            assertTrue(passwords.all(shape::matches), "$placement: $passwords")
        }
        val mixed = values(WordStrategy.NATURAL, Difficulty.EASY, WordTuning(placement = Placement.MIXED))
        for (shape in shapes.values) assertTrue(mixed.any(shape::matches), "a posição variada nunca deu $shape")
    }

    @Test
    fun `tipo desligado some e tipo ligado aparece em todos os modos automaticos`() {
        val switches = listOf(false, true)
        for (strategy in automatic) {
            for (difficulty in Difficulty.entries) {
                for (uppercase in switches) {
                    for (lowercase in switches) {
                        if (!uppercase && !lowercase) continue
                        for (digits in switches) {
                            for (symbolsOn in switches) {
                                val tuning = WordTuning(uppercase = uppercase, lowercase = lowercase, digits = digits, symbols = symbolsOn)
                                for (password in values(strategy, difficulty, tuning, count = 12)) {
                                    val label = "$strategy $difficulty $tuning: $password"
                                    assertEquals(uppercase, password.any(Char::isUpperCase), label)
                                    assertEquals(lowercase, password.any(Char::isLowerCase), label)
                                    assertEquals(digits, password.any(Char::isDigit), label)
                                    assertEquals(symbolsOn, password.any { it in symbols }, label)
                                    assertTrue(password.all { it.isLetterOrDigit() || it in symbols }, label)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `sem maiusculas nem minusculas a receita e recusada`() {
        val spec = WordPasswordSpec.preset(WordStrategy.NATURAL, Difficulty.EASY, WordTuning(uppercase = false, lowercase = false))

        assertFailsWith<IllegalArgumentException> { PasswordGenerator(Random(1)).words(spec) }
    }

    @Test
    fun `trocar de nivel mantem os tipos e o estilo escolhidos e repoe as quantidades`() {
        val chosen =
            WordTuning(
                symbols = false,
                separator = Separator.DOT,
                placement = Placement.START,
                substitution = Substitution.HEAVY,
                wordCount = 6,
                filler = 3
            )

        val kept = chosen.forNewDifficulty()

        assertEquals(chosen.copy(wordCount = null, filler = null), kept)
        val spec = WordPasswordSpec.preset(WordStrategy.PASSPHRASE, Difficulty.EXTREME, kept)
        assertEquals(WordSource.Independent(6), spec.source)
        assertEquals(false, spec.symbols)
        assertEquals(Separator.NONE, spec.effectiveSeparator)
    }

    @Test
    fun `sem maiusculas e sem separador quase nenhum par de palavras se emenda de dois jeitos`() {
        // "mar" + "cacau" e "marca" + "cau" dariam o mesmo texto, se as quatro fossem palavras da lista.
        // A conta de entropia ignora esse caso; aqui se mede que ele é mesmo desprezível.
        val words = lexicon.words.toSet()
        var ambiguous = 0L
        for (longer in words) {
            for (cut in 1 until longer.length) {
                val shorter = longer.substring(0, cut)
                if (shorter !in words) continue
                val rest = longer.substring(cut)
                // (shorter, rest + x) e (longer, x) formam o mesmo texto para toda palavra x tal que rest + x também é palavra.
                ambiguous += words.count { it.length > rest.length && it.startsWith(rest) && it.substring(rest.length) in words }
            }
        }
        val pairs = words.size.toLong() * words.size

        assertTrue(ambiguous.toDouble() / pairs < 1e-4, "$ambiguous pares ambíguos em $pairs")
    }

    @Test
    fun `com as palavras emendadas quase nenhuma frase de duas palavras se le de dois jeitos`() {
        // Só minúsculas e sem separador: "pintora" + "travessa" e "pintor" + "atravessa" dão o mesmo
        // texto, por moldes diferentes. Percorre todas as frases de duas palavras e conta quantas
        // repetem o texto emendado de outra.
        val paths = EveryPath()
        val grammar = NaturalGrammar(lexicon)
        val seen = HashSet<Long>()
        var phrases = 0L
        var repeated = 0L
        do {
            paths.restart()
            // Um número de 64 bits no lugar do texto: são quase dois milhões de frases.
            var fingerprint = 1125899906842597L
            for (token in grammar.phrase(2, Draw(paths))) for (letter in token.text) fingerprint = 31 * fingerprint + letter.code
            phrases++
            if (!seen.add(fingerprint)) repeated++
        } while (paths.advance())

        assertTrue(phrases > 1_000_000, "só $phrases frases")
        assertTrue(repeated.toDouble() / phrases < 1e-4, "$repeated frases repetidas em $phrases")
    }

    private companion object {
        val estimator = StrengthEstimator()
    }
}

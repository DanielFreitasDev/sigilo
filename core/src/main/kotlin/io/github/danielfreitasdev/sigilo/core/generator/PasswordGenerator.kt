package io.github.danielfreitasdev.sigilo.core.generator

import java.util.Random

/** Nível de dificuldade escolhido pelo usuário; define o tamanho e a variedade da senha sugerida. */
enum class Difficulty { EASY, MEDIUM, HARD, EXTREME }

/** Receita de uma senha totalmente aleatória. */
data class RandomPasswordSpec(
    val length: Int,
    val uppercase: Boolean = true,
    val lowercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidAmbiguous: Boolean = false
) {
    val enabledClasses: Int get() = listOf(uppercase, lowercase, digits, symbols).count { it }

    /** Os grupos de caracteres ligados, já sem os que se confundem na leitura quando isso foi pedido. */
    internal val pools: List<String>
        get() = buildList {
            if (uppercase) add(WordComposer.UPPERCASE)
            if (lowercase) add(WordComposer.LOWERCASE)
            if (digits) add(WordComposer.DIGITS)
            if (symbols) add(WordComposer.SYMBOLS)
        }.map { pool -> if (avoidAmbiguous) pool.filterNot { it in AMBIGUOUS } else pool }

    /**
     * Entropia exata da receita: log2 do número de senhas que ela pode produzir, todas com a mesma
     * chance. É um pouco menos que "tamanho vezes log2 do alfabeto", porque as senhas sem algum dos
     * tipos pedidos ficam de fora.
     */
    val entropyBits: Double
        get() = Draw.log2(Draw.countBlocks(pools.map { it.length }, pools.sumOf { it.length }, length))

    companion object {
        const val MIN_LENGTH = 8
        const val MAX_LENGTH = 64

        /** Caracteres que se confundem na leitura: O/0, l/1/I. */
        private const val AMBIGUOUS = "O0oIl1"

        fun forDifficulty(difficulty: Difficulty): RandomPasswordSpec = when (difficulty) {
            Difficulty.EASY -> RandomPasswordSpec(length = 12, symbols = false, avoidAmbiguous = true)
            Difficulty.MEDIUM -> RandomPasswordSpec(length = 16)
            Difficulty.HARD -> RandomPasswordSpec(length = 20)
            Difficulty.EXTREME -> RandomPasswordSpec(length = 32)
        }
    }
}

/**
 * Gera sugestões de senha: caracteres aleatórios ([random]) ou palavras ([words]), sempre no
 * aparelho, sem consultar nada de fora.
 *
 * @param random fonte de aleatoriedade. Em produção é sempre um `SecureRandom` (aleatoriedade
 * criptográfica, imprevisível); os testes passam um `Random` com semente fixa para serem
 * reproduzíveis.
 * @param lexicon as palavras das frases. O padrão é a lista em português que vai no app, lida uma
 * vez só, por quem a pedir primeiro (no app, o medidor de força, na abertura e fora da thread da tela).
 */
class PasswordGenerator(private val random: Random, lexicon: Lazy<Lexicon> = Lexicon.portuguese) {
    private val lexicon by lexicon
    private val grammar by lazy { NaturalGrammar(this.lexicon) }

    /**
     * Uma senha de caracteres sorteados, com ao menos um de cada tipo pedido. Toda senha que cumpre a
     * receita tem exatamente a mesma chance de sair.
     */
    fun random(spec: RandomPasswordSpec): String {
        require(spec.enabledClasses > 0) { "escolha ao menos um tipo de caractere" }
        require(spec.length in spec.enabledClasses..RandomPasswordSpec.MAX_LENGTH) { "tamanho fora do intervalo" }
        return Draw(random).block(required = spec.pools, optional = "", length = spec.length)
    }

    /**
     * Uma senha feita com palavras: sorteadas da lista do app, combinadas numa frase com sentido ou
     * digitadas pelo usuário, conforme [WordPasswordSpec.source].
     *
     * A palavra do usuário continua reconhecível ("Marina" vira "M@r!na"), mas sozinha é fraca,
     * mesmo com trocas de letras: programas de quebra de senha conhecem essas substituições e quem
     * conhece o dono pode conhecer a palavra. A força vem do que é sorteado. A entropia devolvida
     * conta só isso.
     *
     * @return a senha, ou `null` se a receita for de palavras do usuário e não sobrar nenhuma letra
     * ou número aproveitável.
     */
    fun words(spec: WordPasswordSpec): GeneratedPassword? {
        require(spec.uppercase || spec.lowercase) { "palavras precisam de letras maiúsculas ou minúsculas" }
        val draw = Draw(random)
        val tokens = when (val source = spec.source) {
            is WordSource.Independent -> {
                require(source.count in 1..MAX_INDEPENDENT_WORDS) { "quantidade de palavras fora do intervalo" }
                val pool = if (source.shortOnly) lexicon.shortWords else lexicon.words
                List(source.count) { Token(draw.pick(pool)) }
            }

            is WordSource.Natural -> grammar.phrase(source.count, draw)

            is WordSource.Custom -> customWords(source.text, keepDigits = spec.digits).map { Token(it, keepCase = true) }
        }
        if (tokens.isEmpty()) return null
        return GeneratedPassword(WordComposer(draw, spec).compose(tokens), draw.bits)
    }

    /** Até [count] senhas diferentes entre si e diferentes de qualquer senha em [exclude]. */
    fun suggestions(count: Int, exclude: Set<String> = emptySet(), generate: () -> String?): List<String> =
        distinct(count, exclude, { it }, generate)

    /** Como [suggestions], para senhas que carregam a entropia da receita. */
    fun generated(count: Int, exclude: Set<String> = emptySet(), generate: () -> GeneratedPassword?): List<GeneratedPassword> =
        distinct(count, exclude, GeneratedPassword::value, generate)

    private fun <T : Any> distinct(count: Int, exclude: Set<String>, password: (T) -> String, generate: () -> T?): List<T> {
        val found = LinkedHashMap<String, T>()
        var attempts = 0
        while (found.size < count && attempts < count * MAX_ATTEMPTS_PER_SUGGESTION) {
            attempts++
            val candidate = generate() ?: break
            val key = password(candidate)
            if (key !in exclude) found.putIfAbsent(key, candidate)
        }
        return found.values.toList()
    }

    companion object {
        /** Quantas letras e números das palavras do usuário entram na senha; o resto é descartado. */
        const val MAX_WORD_LENGTH = 24
        const val MAX_INDEPENDENT_WORDS = 12
        private const val MAX_ATTEMPTS_PER_SUGGESTION = 20

        /** Só símbolos aceitos pela grande maioria dos sistemas (sem aspas, espaço, barras ou < >). */
        const val SYMBOLS = WordComposer.SYMBOLS

        private val NOT_ALPHANUMERIC = Regex("[^A-Za-z0-9]+")

        /**
         * As palavras digitadas pelo usuário, prontas para entrar numa senha: sem acentos ("ç" vira
         * "c", pois muitos sistemas recusam caracteres fora do ASCII), sem nada que não seja letra ou
         * número, e separadas onde ele separou ("café com canela" são três palavras).
         *
         * @param keepDigits sem números na receita, os dígitos digitados saem ("Rua123" vira "Rua").
         */
        fun customWords(text: String, keepDigits: Boolean = true): List<String> {
            val words = ArrayList<String>()
            var room = MAX_WORD_LENGTH
            for (part in NOT_ALPHANUMERIC.splitToSequence(Lexicon.stripAccents(text))) {
                val word = (if (keepDigits) part else part.filterNot(Char::isDigit)).take(room)
                if (word.isEmpty()) continue
                words += word
                room -= word.length
                if (room == 0) break
            }
            return words
        }
    }
}

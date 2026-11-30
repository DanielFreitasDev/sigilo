package io.github.danielfreitasdev.sigilo.core.generator

import java.text.Normalizer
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

    companion object {
        const val MIN_LENGTH = 8
        const val MAX_LENGTH = 64

        fun forDifficulty(difficulty: Difficulty): RandomPasswordSpec = when (difficulty) {
            Difficulty.EASY -> RandomPasswordSpec(length = 12, symbols = false, avoidAmbiguous = true)
            Difficulty.MEDIUM -> RandomPasswordSpec(length = 16)
            Difficulty.HARD -> RandomPasswordSpec(length = 20)
            Difficulty.EXTREME -> RandomPasswordSpec(length = 32)
        }
    }
}

/**
 * Receita de uma senha construída em volta de uma palavra do usuário (um nome, "cachorro"...),
 * com trocadilhos de letras por números e símbolos parecidos.
 */
data class WordPasswordSpec(
    val word: String,
    val difficulty: Difficulty = Difficulty.MEDIUM,
    val uppercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true
) {
    // A palavra costuma ser pessoal (nome de filho, de bicho) e vira parte da senha: fora de log.
    override fun toString(): String = "WordPasswordSpec(difficulty=$difficulty, uppercase=$uppercase, digits=$digits, symbols=$symbols)"
}

/**
 * Gera sugestões de senha.
 *
 * @param random fonte de aleatoriedade. Em produção é sempre um `SecureRandom` (aleatoriedade
 * criptográfica, imprevisível); os testes passam um `Random` com semente fixa para serem
 * reproduzíveis.
 */
class PasswordGenerator(private val random: Random) {

    fun random(spec: RandomPasswordSpec): String {
        require(spec.enabledClasses > 0) { "escolha ao menos um tipo de caractere" }
        require(spec.length in spec.enabledClasses..RandomPasswordSpec.MAX_LENGTH) { "tamanho fora do intervalo" }
        val pools = buildList {
            if (spec.uppercase) add(UPPERCASE)
            if (spec.lowercase) add(LOWERCASE)
            if (spec.digits) add(DIGITS)
            if (spec.symbols) add(SYMBOLS)
        }.map { pool -> if (spec.avoidAmbiguous) pool.filterNot { it in AMBIGUOUS } else pool }
        val all = pools.joinToString("")

        // Um caractere garantido de cada tipo pedido; o resto vem do conjunto inteiro. Embaralhar
        // no fim evita que os garantidos fiquem sempre nas primeiras posições.
        val chars = pools.map { it.pick() }.toMutableList()
        while (chars.size < spec.length) chars += all.pick()
        chars.shuffleSecurely()
        return chars.joinToString("")
    }

    /**
     * Monta uma senha em volta de [WordPasswordSpec.word]: a palavra continua reconhecível
     * ("Marina" vira "M@r!na"), e um trecho aleatório é colado nela.
     *
     * A palavra sozinha, mesmo com trocadilhos, é fraca: programas de quebra de senha conhecem
     * essas substituições. A força de verdade vem do trecho aleatório, que cresce com a
     * dificuldade.
     *
     * Opção desligada vale também para a própria palavra: sem números, os dígitos que o usuário
     * digitou ("Rua123") saem; sem maiúsculas, a palavra vai toda para minúsculas. Símbolos nunca
     * vêm da palavra, porque a limpeza só deixa letras e números.
     *
     * @return a senha, ou `null` se a palavra não tiver nenhuma letra ou número aproveitável.
     */
    fun fromWord(spec: WordPasswordSpec): String? {
        val cleaned = sanitizeWord(spec.word, capitalizeWords = spec.uppercase)
        val base = if (spec.digits) cleaned else cleaned.filterNot(Char::isDigit)
        if (base.isEmpty()) return null
        val rule = WordRule.of(spec.difficulty)
        val disguised = disguise(base, spec, rule)
        val padding = padding(
            length = maxOf(rule.minPadding, rule.targetLength - disguised.length),
            spec = spec,
            rule = rule,
            needsUppercase = spec.uppercase && disguised.none(Char::isUpperCase)
        )
        if (!rule.splitPadding) return disguised + padding
        val cut = random.nextInt(padding.length + 1)
        return padding.substring(0, cut) + disguised + padding.substring(cut)
    }

    /** Até [count] sugestões diferentes entre si e diferentes de qualquer senha em [exclude]. */
    fun suggestions(count: Int, exclude: Set<String> = emptySet(), generate: () -> String?): List<String> {
        val found = LinkedHashSet<String>()
        var attempts = 0
        while (found.size < count && attempts < count * MAX_ATTEMPTS_PER_SUGGESTION) {
            attempts++
            val candidate = generate() ?: break
            if (candidate !in exclude) found += candidate
        }
        return found.toList()
    }

    private fun disguise(base: String, spec: WordPasswordSpec, rule: WordRule): String {
        val letters = base.lowercase().toCharArray()
        val result = letters.toMutableList()

        // 1) Trocadilhos: sorteia quais posições trocar, garantindo ao menos uma troca possível.
        val swappable = letters.indices.filter { substitutesFor(letters[it], spec).isNotEmpty() }.toMutableList()
        swappable.shuffleSecurely()
        val swaps = if (swappable.isEmpty()) 0 else maxOf(1, swappable.size * rule.substitutionPercent / 100)
        val swapped = swappable.take(swaps).toSet()
        for (index in swapped) result[index] = substitutesFor(letters[index], spec).pick()

        // 2) Maiúsculas nas letras que sobraram: respeita o que o usuário digitou e, nas
        //    dificuldades altas, sorteia mais algumas.
        if (spec.uppercase) {
            val kept = letters.indices.filter { it !in swapped && letters[it].isLetter() }
            for (index in kept) {
                val randomUpper = rule.randomCase && random.nextInt(100) < RANDOM_UPPERCASE_PERCENT
                if (base[index].isUpperCase() || randomUpper) result[index] = letters[index].uppercaseChar()
            }
            ensureMixedCase(result, kept)
        }
        return result.joinToString("")
    }

    private fun ensureMixedCase(chars: MutableList<Char>, letterPositions: List<Int>) {
        if (letterPositions.size < 2) return
        if (letterPositions.none { chars[it].isUpperCase() }) {
            val first = letterPositions.first()
            chars[first] = chars[first].uppercaseChar()
        }
        if (letterPositions.none { chars[it].isLowerCase() }) {
            val last = letterPositions.last()
            chars[last] = chars[last].lowercaseChar()
        }
    }

    private fun substitutesFor(letter: Char, spec: WordPasswordSpec): String = buildString {
        if (spec.symbols) LEET_SYMBOLS[letter]?.let(::append)
        if (spec.digits) LEET_DIGITS[letter]?.let(::append)
    }

    /** Trecho aleatório colado na palavra. Garante os tipos pedidos mesmo sem trocadilho possível. */
    private fun padding(length: Int, spec: WordPasswordSpec, rule: WordRule, needsUppercase: Boolean): String {
        val pool = buildString {
            if (spec.digits) append(DIGITS)
            if (spec.symbols) append(SYMBOLS)
            if (rule.lettersInPadding || (!spec.digits && !spec.symbols)) {
                append(LOWERCASE)
                if (spec.uppercase) append(UPPERCASE)
            }
        }
        val separator = if (spec.symbols) listOf(SYMBOLS.pick()) else emptyList()
        val rest = mutableListOf<Char>()
        if (spec.digits) rest += DIGITS.pick()
        if (needsUppercase) rest += UPPERCASE.pick()
        while (separator.size + rest.size < length) rest += pool.pick()
        rest.shuffleSecurely()
        // Nas dificuldades baixas o símbolo fica na frente, como separador: "D@niel#482".
        val chars = (separator + rest).toMutableList()
        if (rule.splitPadding) chars.shuffleSecurely()
        return chars.joinToString("")
    }

    private fun String.pick(): Char = this[random.nextInt(length)]

    /** Fisher–Yates com a fonte de aleatoriedade injetada. */
    private fun <T> MutableList<T>.shuffleSecurely() {
        for (i in lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val swap = this[i]
            this[i] = this[j]
            this[j] = swap
        }
    }

    private data class WordRule(
        val targetLength: Int,
        val minPadding: Int,
        val substitutionPercent: Int,
        val randomCase: Boolean,
        val lettersInPadding: Boolean,
        val splitPadding: Boolean
    ) {
        companion object {
            /**
             * O tamanho do trecho aleatório é o que define a força, e foi calibrado com o medidor
             * para uma palavra comum de 8 letras: Fácil resiste minutos, Média dias, Difícil anos e
             * Extrema mais de um século (cenário offline de 10 mil tentativas por segundo).
             */
            fun of(difficulty: Difficulty) = when (difficulty) {
                Difficulty.EASY -> WordRule(11, 5, 30, randomCase = false, lettersInPadding = false, splitPadding = false)
                Difficulty.MEDIUM -> WordRule(16, 8, 50, randomCase = false, lettersInPadding = true, splitPadding = false)
                Difficulty.HARD -> WordRule(19, 10, 65, randomCase = true, lettersInPadding = true, splitPadding = true)
                Difficulty.EXTREME -> WordRule(27, 15, 80, randomCase = true, lettersInPadding = true, splitPadding = true)
            }
        }
    }

    companion object {
        const val MAX_WORD_LENGTH = 24
        private const val MAX_ATTEMPTS_PER_SUGGESTION = 20
        private const val RANDOM_UPPERCASE_PERCENT = 35

        private const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        private const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
        private const val DIGITS = "0123456789"

        /** Só símbolos aceitos pela grande maioria dos sistemas (sem aspas, espaço, barras ou < >). */
        const val SYMBOLS = "!@#$%&*?-_+=."

        /** Caracteres que se confundem na leitura: O/0, l/1/I. */
        private const val AMBIGUOUS = "O0oIl1"

        private val LEET_SYMBOLS = mapOf('a' to '@', 'i' to '!', 's' to '$')
        private val LEET_DIGITS = mapOf(
            'a' to '4', 'b' to '8', 'e' to '3', 'g' to '9', 'i' to '1',
            'l' to '1', 'o' to '0', 's' to '5', 't' to '7', 'z' to '2'
        )
        private val COMBINING_MARKS = Regex("\\p{Mn}+")

        /**
         * Limpa a palavra digitada: tira acentos ("ç" vira "c", pois muitos sistemas recusam
         * caracteres fora do ASCII), descarta o que não for letra ou número e junta várias
         * palavras numa só ("meu cachorro" vira "MeuCachorro").
         */
        fun sanitizeWord(word: String, capitalizeWords: Boolean = true): String {
            val plain = COMBINING_MARKS.replace(Normalizer.normalize(word, Normalizer.Form.NFD), "")
            val parts = plain.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
            val joined = if (parts.size > 1 && capitalizeWords) {
                parts.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
            } else {
                parts.joinToString("")
            }
            return joined.take(MAX_WORD_LENGTH)
        }
    }
}

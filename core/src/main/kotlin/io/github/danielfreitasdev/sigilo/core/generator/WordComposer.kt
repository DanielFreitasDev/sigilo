package io.github.danielfreitasdev.sigilo.core.generator

/**
 * Transforma as palavras de uma receita na senha: maiúsculas, trocas de letras por números e
 * símbolos parecidos, separadores e os números e símbolos acrescentados, na posição pedida.
 *
 * Tudo o que é sorteado aqui passa por [draw], que soma a entropia. Só entra na conta a escolha que
 * deixa uma marca inequívoca na senha; senão duas sequências diferentes de sorteios chegariam à
 * mesma senha e a força prometida seria maior que a real:
 *
 * - a posição dos números e símbolos é sorteada, mas não conta. "Cara27melo" com o "4" de uma troca
 *   colado nos dígitos pode ser lido de dois jeitos;
 * - nas palavras do usuário, as trocas de letras e a maiúscula sorteada também não contam: a palavra
 *   pode ser conhecida, e o que protege a senha é o reforço sorteado;
 * - cada número ou símbolo de troca vale por uma letra só (o "1" é do "i", e o "l" não tem troca),
 *   para "bala" e "baia" não virarem a mesma senha;
 * - com trocas ligadas, nenhum símbolo que o gerador acrescenta (o separador sorteado e os símbolos
 *   junto dos números) é "@", "!" ou "$": senão "sol" + "@" + "r@p@z" e "sol@r" + "@" + "p@z" dariam
 *   a mesma senha. Os números acrescentados não precisam disso: vêm sempre dois ou mais seguidos, e
 *   duas letras trocadas nunca ficam lado a lado;
 * - a maiúscula sorteada no meio da palavra só entra quando as palavras continuam separadas à vista.
 *
 * Sobra uma aproximação, medida em `WordPresetsTest`: com as palavras emendadas sem nada que as
 * separe (só minúsculas ou só maiúsculas, e sem separador), duas listas de palavras podem formar o
 * mesmo texto ("mar" + "cacau" e "marca" + "cau", "pintora" + "travessa" e "pintor" + "atravessa").
 * Acontece com uma fração ínfima das combinações, e nesses casos a conta fica um ou dois bits acima.
 */
internal class WordComposer(private val draw: Draw, private val spec: WordPasswordSpec) {

    fun compose(tokens: List<Token>): String {
        val words = tokens.map { token ->
            val chars = cased(token).toCharArray()
            if (!token.connector) disguise(chars, counted = !token.keepCase)
            chars
        }
        val separator = separatorFor(words.size)
        if (spec.mixedCase && spec.uppercase && spec.lowercase) {
            // Sem separador, a inicial maiúscula é o que mostra onde cada palavra começa: outra
            // maiúscula no meio faria "pintor" + "atravessa" passar por três palavras. As do usuário
            // podem, porque são conhecidas.
            val boundariesShow = separator.isNotEmpty() || words.size == 1
            words.forEachIndexed { index, chars ->
                val token = tokens[index]
                if (!token.connector && (token.keepCase || boundariesShow)) raiseOneLetter(chars, counted = !token.keepCase)
            }
        }
        val texts = words.map { String(it) }
        return when (val decoration = spec.decoration) {
            is Decoration.Tidy -> placeTidy(texts, separator, decoration)
            is Decoration.RandomBlock -> placeBlock(texts, separator, randomBlock(decoration, texts))
        }
    }

    // ---------------------------------------------------------------- letras

    private fun cased(token: Token): String = when {
        !spec.uppercase -> token.text.lowercase()

        !spec.lowercase -> token.text.uppercase()

        else -> {
            val body = if (token.keepCase) token.text else token.text.lowercase()
            val first = body.indexOfFirst(Char::isLetter)
            if (first < 0) body else body.replaceRange(first, first + 1, body[first].uppercase())
        }
    }

    /**
     * Troca algumas letras de uma palavra por números e símbolos parecidos, sem deixá-la
     * irreconhecível: a inicial nunca muda e duas letras vizinhas nunca são trocadas juntas.
     *
     * Programas de quebra de senha conhecem todas estas trocas. Elas servem a quem precisa cumprir
     * uma exigência de número ou símbolo, e somam à entropia só o pouco que a escolha de quais
     * letras trocar permite.
     *
     * @param counted se os sorteios somam entropia (veja o comentário da classe).
     */
    private fun disguise(chars: CharArray, counted: Boolean) {
        if (spec.substitution == Substitution.NONE) return
        val word = String(chars).lowercase()
        val initial = word.indexOfFirst(Char::isLetter)
        val candidates = word.indices.filter { it != initial && substitutesFor(word[it]).isNotEmpty() }
        if (candidates.isEmpty()) return
        // "Algumas" vai de uma troca a um terço das letras que têm troca; "muitas", de um terço à
        // metade (e a duas, quando só há duas ou três). Mais que isso e a palavra deixa de ser lida.
        val third = (candidates.size + 2) / 3
        val half = maxOf((candidates.size + 1) / 2, minOf(2, candidates.size))
        val amounts = if (spec.substitution == Substitution.HEAVY) third..half else 1..third
        for (position in spacedSubset(candidates, amounts, counted)) {
            val substitutes = substitutesFor(word[position])
            chars[position] = substitutes[choose(substitutes.length, counted)]
        }
    }

    private fun substitutesFor(letter: Char): String = buildString {
        if (spec.symbols) LEET_SYMBOLS[letter]?.let(::append)
        if (spec.digits) LEET_DIGITS[letter]?.let(::append)
    }

    private fun choose(bound: Int, counted: Boolean): Int = if (counted) draw.index(bound) else draw.uncounted(bound)

    /**
     * Algumas posições de [candidates] (em ordem crescente), sem duas vizinhas. A quantidade é
     * sorteada dentro de [amounts], até onde couber; depois, todo conjunto possível daquele tamanho
     * tem a mesma chance: conta quantos existem e sorteia o número de um deles. Variar a quantidade
     * faz a mesma palavra sair ora com uma troca, ora com duas.
     */
    private fun spacedSubset(candidates: List<Int>, amounts: IntRange, counted: Boolean): List<Int> {
        // Depois de escolher a posição i, a próxima que pode entrar é a primeira que não é vizinha dela.
        val next = IntArray(candidates.size) { i ->
            if (i + 1 < candidates.size &&
                candidates[i + 1] == candidates[i] + 1
            ) {
                i + 2
            } else {
                i + 1
            }
        }
        var largest = 0
        var cursor = 0
        while (cursor < candidates.size) {
            largest++
            cursor = next[cursor]
        }
        val most = minOf(amounts.last, largest)
        val least = minOf(amounts.first, most)
        val size = least + choose(most - least + 1, counted)
        // ways[i][j]: de quantas maneiras se escolhem j posições usando só as de índice i em diante.
        val ways = Array(candidates.size + 2) { IntArray(size + 1) }
        for (i in candidates.size + 1 downTo 0) {
            ways[i][0] = 1
            if (i < candidates.size) for (j in 1..size) ways[i][j] = ways[i + 1][j] + ways[next[i]][j - 1]
        }
        var number = choose(ways[0][size], counted)
        val chosen = ArrayList<Int>(size)
        var index = 0
        var left = size
        while (left > 0) {
            val skipping = ways[index + 1][left]
            if (number < skipping) {
                index++
            } else {
                number -= skipping
                chosen += candidates[index]
                index = next[index]
                left--
            }
        }
        return chosen
    }

    /**
     * Além da inicial, uma letra minúscula da palavra pode virar maiúscula: sorteia entre nenhuma e
     * cada uma delas, com a mesma chance. Uma por palavra, no máximo, para "C@ch0rro" virar
     * "C@cH0rro" e continuar legível.
     */
    private fun raiseOneLetter(chars: CharArray, counted: Boolean) {
        val lower = chars.indices.filter { chars[it] in 'a'..'z' }
        val choice = choose(lower.size + 1, counted)
        if (choice > 0) chars[lower[choice - 1]] = chars[lower[choice - 1]].uppercaseChar()
    }

    // ---------------------------------------------------------------- junção

    private fun separatorFor(wordCount: Int): String = when (val separator = spec.effectiveSeparator) {
        Separator.NONE -> ""

        // Com uma palavra só não há junção: nada é sorteado, para a entropia não contar o que não aparece.
        Separator.RANDOM -> if (wordCount > 1) draw.pick(NON_LEET_SYMBOLS).toString() else ""

        else -> separator.char.toString()
    }

    private fun placeTidy(words: List<String>, separator: String, decoration: Decoration.Tidy): String {
        val separatorShows = separator.isNotEmpty() && words.size > 1
        val symbolCount = when {
            !spec.symbols -> 0

            // Símbolos ligados e nenhum à vista: um entra, para o tipo pedido aparecer.
            decoration.symbols == 0 && !separatorShows -> 1

            else -> decoration.symbols
        }
        val digitCount = if (spec.digits) maxOf(1, decoration.digits) else 0
        // Com trocas por símbolo possíveis, o símbolo acrescentado não pode ser lido como letra trocada.
        val alphabet = if (spec.substitution != Substitution.NONE) NON_LEET_SYMBOLS else SYMBOLS
        val symbols = String(CharArray(symbolCount) { draw.pick(alphabet) })
        val digits = String(CharArray(digitCount) { draw.pick(DIGITS) })
        val joined = words.joinToString(separator)
        if (symbols.isEmpty() && digits.isEmpty()) return joined
        // Sem símbolo para fazer a divisa, o separador das palavras também separa os dígitos: "grampo-42".
        val seam = if (symbols.isEmpty()) separator else ""
        return when (pattern(words, splittable = digits.length >= 2)) {
            Placement.START -> digits + symbols + seam + joined

            Placement.AROUND -> {
                val half = (digits.length + 1) / 2
                digits.substring(0, half) + separator + joined + seam + symbols + digits.substring(half)
            }

            Placement.INSIDE -> inside(words, separator) { left, right ->
                if (words.size > 1) left + seam + symbols + digits + separator + right else left + symbols + digits + right
            }

            else -> joined + seam + symbols + digits
        }
    }

    private fun placeBlock(words: List<String>, separator: String, block: String): String {
        val joined = words.joinToString(separator)
        if (block.isEmpty()) return joined
        return when (pattern(words, splittable = block.length >= 2)) {
            Placement.START -> block + joined

            Placement.AROUND -> {
                // O corte deixa ao menos um caractere de cada lado; senão seria igual a "início" ou "fim".
                val cut = 1 + draw.uncounted(block.length - 1)
                block.substring(0, cut) + joined + block.substring(cut)
            }

            // O separador continua à vista ao lado do trecho: com duas palavras ele só aparece aqui.
            Placement.INSIDE -> inside(words, separator) { left, right ->
                if (words.size >
                    1
                ) {
                    left + block + separator + right
                } else {
                    left + block + right
                }
            }

            else -> joined + block
        }
    }

    /** A posição desta senha: a pedida, se couber; uma sorteada entre as que cabem; ou o fim. */
    private fun pattern(words: List<String>, splittable: Boolean): Placement {
        val fits = buildList {
            add(Placement.END)
            add(Placement.START)
            if (splittable) add(Placement.AROUND)
            if (words.size > 1 || words.single().length >= MIN_SPLIT_WORD) add(Placement.INSIDE)
        }
        return when (spec.placement) {
            Placement.MIXED -> fits[draw.uncounted(fits.size)]
            in fits -> spec.placement
            else -> Placement.END
        }
    }

    /** Entre duas palavras sorteadas ou, com uma palavra só, num ponto sorteado no meio dela. */
    private fun inside(words: List<String>, separator: String, join: (left: String, right: String) -> String): String {
        if (words.size > 1) {
            val boundary = 1 + draw.uncounted(words.size - 1)
            return join(words.take(boundary).joinToString(separator), words.drop(boundary).joinToString(separator))
        }
        val word = words.single()
        val cut = MIN_SPLIT_SIDE + draw.uncounted(word.length - 2 * MIN_SPLIT_SIDE + 1)
        return join(word.substring(0, cut), word.substring(cut))
    }

    /** O trecho aleatório de [Decoration.RandomBlock], com os tipos ligados e, havendo espaço, um de cada. */
    private fun randomBlock(decoration: Decoration.RandomBlock, words: List<String>): String {
        val required = buildList {
            if (spec.digits) add(DIGITS)
            if (spec.symbols) add(SYMBOLS)
            // Maiúsculas ou minúsculas pedidas e nenhuma nas palavras ("2024", "NASA"): vêm do trecho aleatório.
            if (spec.uppercase && words.none { word -> word.any(Char::isUpperCase) }) add(UPPERCASE)
            if (spec.lowercase && words.none { word -> word.any(Char::isLowerCase) }) add(LOWERCASE)
        }
        val needsLetters = decoration.letters || (!spec.digits && !spec.symbols)
        val optional = buildString {
            if (needsLetters && spec.lowercase && LOWERCASE !in required) append(LOWERCASE)
            if (needsLetters && spec.uppercase && UPPERCASE !in required) append(UPPERCASE)
        }
        // Reforço menor que o número de tipos: não há como exigir todos, então nenhum é exigido.
        return if (decoration.length >= required.size) {
            draw.block(required, optional, decoration.length)
        } else {
            draw.block(emptyList(), required.joinToString("") + optional, decoration.length)
        }
    }

    companion object {
        const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
        const val DIGITS = "0123456789"

        /** Só símbolos aceitos pela grande maioria dos sistemas (sem aspas, espaço, barras ou < >). */
        const val SYMBOLS = "!@#$%&*?-_+=."

        /** Uma palavra só é partida ao meio se sobrarem ao menos duas letras de cada lado. */
        private const val MIN_SPLIT_SIDE = 2
        private const val MIN_SPLIT_WORD = 2 * MIN_SPLIT_SIDE

        // Cada número ou símbolo aparece para uma letra só: de uma palavra trocada volta-se a uma única
        // palavra. Por isso o "l" não vira "1", que já é do "i".
        internal val LEET_SYMBOLS = mapOf('a' to '@', 'i' to '!', 's' to '$')

        /**
         * Os símbolos que não são troca de letra nenhuma: deles sai o separador sorteado e, com trocas
         * ligadas, os símbolos acrescentados junto dos números.
         */
        internal val NON_LEET_SYMBOLS = SYMBOLS.filterNot { it in LEET_SYMBOLS.values }
        internal val LEET_DIGITS = mapOf(
            'a' to '4', 'b' to '8', 'e' to '3', 'g' to '9', 'i' to '1',
            'o' to '0', 's' to '5', 't' to '7', 'z' to '2'
        )
    }
}

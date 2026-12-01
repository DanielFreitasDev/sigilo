package io.github.danielfreitasdev.sigilo.core.generator

/** As maneiras de montar uma senha com palavras. Cada uma tem a sua receita por nível em [WordPasswordSpec.preset]. */
enum class WordStrategy {
    /** Poucas palavras curtas e um número: "GatoBola47". */
    MEMORABLE,

    /** Frase com sentido e concordância: "MontanhaVerde!29", "CafeComCanela#82". */
    NATURAL,

    /** As palavras do próprio usuário, com trocas de letras e um reforço aleatório. */
    CUSTOM,

    /** Frase com sentido, mais trocas de letras, separadores e números espalhados: "C@f3.Com.C@nela#82". */
    HYBRID,

    /** Várias palavras sorteadas de forma independente da lista inteira: "cavalo-bateria-grampo-janela". */
    PASSPHRASE
    ;

    /** Quantas palavras dá para pedir; `null` quando as palavras vêm do usuário. */
    val wordCounts: IntRange?
        get() = when (this) {
            MEMORABLE -> 2..6
            NATURAL, HYBRID -> NaturalGrammar.MIN_WORDS..NaturalGrammar.MAX_WORDS
            PASSPHRASE -> 3..10
            CUSTOM -> null
        }
}

/** De onde vêm as palavras da senha. */
sealed interface WordSource {
    /** [count] palavras sorteadas uma a uma, sem relação entre si. [shortOnly] fica só com as curtas. */
    data class Independent(val count: Int, val shortOnly: Boolean = false) : WordSource

    /** Uma frase com sentido, com [count] palavras de conteúdo (as de ligação, como "com" e "de", não contam). */
    data class Natural(val count: Int) : WordSource

    /** O que o usuário digitou: uma ou mais palavras ou nomes. */
    data class Custom(val text: String) : WordSource {
        // Costuma ser pessoal (nome de filho, de bicho) e vira parte da senha: fora de log.
        override fun toString(): String = "Custom"
    }
}

/** O que vai entre uma palavra e a seguinte. Exceto [NONE], todos são símbolos e só valem com símbolos ligados. */
enum class Separator(internal val char: Char?) {
    NONE(null),
    HYPHEN('-'),
    DOT('.'),
    UNDERSCORE('_'),

    /**
     * Um símbolo sorteado, o mesmo em todas as junções. Nunca "@", "!" ou "$": eles também são trocas
     * de letras, e uma junção não poderia ser confundida com uma letra trocada.
     */
    RANDOM(null)
}

/** Onde ficam os números e símbolos acrescentados às palavras. */
enum class Placement {
    /** "Caramelo#27" */
    END,

    /** "27#Caramelo" */
    START,

    /** Metade antes e metade depois: "27Caramelo#03". */
    AROUND,

    /** Entre duas palavras, ou no meio da palavra quando ela é uma só: "Pincel#73Azul", "Cara#27melo". */
    INSIDE,

    /** Cada senha sorteia uma das posições acima. */
    MIXED
}

/** Quantas letras viram um número ou símbolo parecido ("a" vira "@", "e" vira "3"). */
enum class Substitution {
    NONE,

    /** Cerca de um terço das letras que têm troca. */
    LIGHT,

    /** Cerca de dois terços. */
    HEAVY
}

/** Os números e símbolos acrescentados às palavras. */
sealed interface Decoration {
    /**
     * Símbolos e depois dígitos, em quantidades fixas: "#73". Arrumado e fácil de lembrar. Com trocas
     * de letras ligadas, o símbolo nunca é "@", "!" ou "$", que poderiam ser lidos como letra trocada.
     */
    data class Tidy(val digits: Int, val symbols: Int) : Decoration {
        init {
            require(digits in 0..MAX_DIGITS && symbols in 0..MAX_SYMBOLS) { "quantidade de números ou símbolos fora do intervalo" }
        }
    }

    /**
     * [length] caracteres sorteados entre os tipos ligados, como no modo aleatório. É o que dá força à
     * senha feita com uma palavra que o atacante pode conhecer. [letters] inclui letras no sorteio.
     */
    data class RandomBlock(val length: Int, val letters: Boolean) : Decoration {
        init {
            require(length in FILLER_RANGE) { "reforço fora do intervalo" }
        }
    }

    companion object {
        const val MAX_DIGITS = 8
        const val MAX_SYMBOLS = 4
        val FILLER_RANGE = 0..24
    }
}

/** O que o usuário mudou por cima da receita do nível. `null` quer dizer "como a receita mandar". */
data class WordTuning(
    val uppercase: Boolean? = null,
    val lowercase: Boolean? = null,
    val digits: Boolean? = null,
    val symbols: Boolean? = null,
    val wordCount: Int? = null,
    val filler: Int? = null,
    val separator: Separator? = null,
    val placement: Placement? = null,
    val substitution: Substitution? = null
) {
    /**
     * Ao trocar de nível, as quantidades voltam a ser as do nível novo. Os tipos de caractere e o
     * estilo continuam os escolhidos: quem desligou os símbolos porque o sistema não aceita não
     * quer vê-los de volta por ter pedido uma senha mais forte.
     */
    fun forNewDifficulty(): WordTuning = copy(wordCount = null, filler = null)
}

/**
 * Receita de uma senha feita com palavras.
 *
 * Tipo de caractere desligado nunca aparece, nem vindo da palavra do usuário: sem números, os
 * dígitos que ele digitou ("Rua123") saem; sem maiúsculas, tudo vai para minúsculas. Tipo ligado
 * aparece ao menos uma vez sempre que a receita tem onde colocá-lo.
 *
 * @property mixedCase além da inicial, cada palavra pode ganhar mais uma maiúscula sorteada.
 */
data class WordPasswordSpec(
    val source: WordSource,
    val uppercase: Boolean = true,
    val lowercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val separator: Separator = Separator.NONE,
    val placement: Placement = Placement.END,
    val substitution: Substitution = Substitution.NONE,
    val mixedCase: Boolean = false,
    val decoration: Decoration = Decoration.Tidy(digits = 2, symbols = 1)
) {
    /** O separador que de fato vai para a senha: sem símbolos ligados, nenhum. */
    val effectiveSeparator: Separator get() = if (symbols) separator else Separator.NONE

    companion object {
        /** A receita de [strategy] no nível [difficulty], com as escolhas do usuário por cima. */
        fun preset(
            strategy: WordStrategy,
            difficulty: Difficulty,
            tuning: WordTuning = WordTuning(),
            customText: String = ""
        ): WordPasswordSpec {
            val base = base(strategy, difficulty, customText)
            val source = when (val original = base.source) {
                is WordSource.Independent -> original.copy(count = tuning.wordCount ?: original.count)
                is WordSource.Natural -> original.copy(count = tuning.wordCount ?: original.count)
                is WordSource.Custom -> original
            }
            val decoration = when (val original = base.decoration) {
                is Decoration.RandomBlock -> original.copy(length = tuning.filler ?: original.length)
                is Decoration.Tidy -> original
            }
            return base.copy(
                source = source,
                uppercase = tuning.uppercase ?: base.uppercase,
                lowercase = tuning.lowercase ?: base.lowercase,
                digits = tuning.digits ?: base.digits,
                symbols = tuning.symbols ?: base.symbols,
                separator = tuning.separator ?: base.separator,
                placement = tuning.placement ?: base.placement,
                substitution = tuning.substitution ?: base.substitution,
                decoration = decoration
            )
        }

        /**
         * As quantidades de cada nível foram calibradas com o medidor de força, no cenário offline de
         * 10 mil tentativas por segundo e supondo que o atacante conhece a receita (e, no modo
         * personalizado, as palavras): Fácil resiste minutos, Média dias, Difícil anos e Extrema mais
         * de um século. `WordPresetsTest` calcula o pior caso exato de cada linha desta tabela, a
         * partir do tamanho das listas de palavras, e confere a promessa contra ele.
         */
        private fun base(strategy: WordStrategy, difficulty: Difficulty, customText: String): WordPasswordSpec = when (strategy) {
            WordStrategy.MEMORABLE -> WordPasswordSpec(
                source = WordSource.Independent(count = pick(difficulty, 2, 3, 4, 5), shortOnly = true),
                symbols = false,
                decoration = Decoration.Tidy(digits = 2, symbols = 1)
            )

            WordStrategy.NATURAL -> WordPasswordSpec(
                source = WordSource.Natural(count = pick(difficulty, 2, 3, 4, 4)),
                decoration = Decoration.Tidy(digits = pick(difficulty, 2, 2, 2, 4), symbols = 1)
            )

            WordStrategy.HYBRID -> WordPasswordSpec(
                // As trocas de letras e a maiúscula sorteada não entram na promessa do nível: com palavras
                // curtas e poucas letras trocáveis elas somam quase nada. Por isso quatro palavras nos níveis altos.
                source = WordSource.Natural(count = pick(difficulty, 2, 2, 4, 4)),
                separator = Separator.DOT,
                placement = Placement.MIXED,
                substitution = if (difficulty == Difficulty.EASY) Substitution.LIGHT else Substitution.HEAVY,
                mixedCase = difficulty >= Difficulty.HARD,
                decoration = Decoration.Tidy(digits = pick(difficulty, 2, 3, 2, 4), symbols = 1)
            )

            WordStrategy.PASSPHRASE -> WordPasswordSpec(
                source = WordSource.Independent(count = pick(difficulty, 3, 4, 5, 6)),
                uppercase = false,
                digits = false,
                separator = Separator.HYPHEN,
                decoration = Decoration.Tidy(digits = 2, symbols = 0)
            )

            WordStrategy.CUSTOM -> WordPasswordSpec(
                source = WordSource.Custom(customText),
                placement = if (difficulty >= Difficulty.HARD) Placement.AROUND else Placement.END,
                substitution = if (difficulty >= Difficulty.HARD) Substitution.HEAVY else Substitution.LIGHT,
                mixedCase = difficulty >= Difficulty.HARD,
                decoration = Decoration.RandomBlock(length = pick(difficulty, 5, 8, 11, 19), letters = difficulty >= Difficulty.MEDIUM)
            )
        }

        private fun <T> pick(difficulty: Difficulty, easy: T, medium: T, hard: T, extreme: T): T = when (difficulty) {
            Difficulty.EASY -> easy
            Difficulty.MEDIUM -> medium
            Difficulty.HARD -> hard
            Difficulty.EXTREME -> extreme
        }
    }
}

/**
 * Uma senha sugerida e a entropia da receita que a gerou.
 *
 * @property entropyBits quantas tentativas, em potência de 2, precisaria quem conhece a receita
 * inteira e só não conhece os sorteios. É um teto para a força: o medidor ainda pode achar um
 * caminho mais curto (uma palavra muito comum, por exemplo), mas nunca um mais longo.
 */
data class GeneratedPassword(val value: String, val entropyBits: Double) {
    // Nunca deixar uma senha escapar para log ou relatório de erro por um toString acidental.
    override fun toString(): String = "GeneratedPassword(entropyBits=$entropyBits)"
}

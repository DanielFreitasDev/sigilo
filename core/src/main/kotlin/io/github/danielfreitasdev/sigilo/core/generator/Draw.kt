package io.github.danielfreitasdev.sigilo.core.generator

import java.math.BigInteger
import java.util.Random
import kotlin.math.ln

/**
 * Sorteios de uma senha, com a conta da entropia: cada escolha entre N opções igualmente prováveis
 * soma log2(N) bits. No fim, [bits] diz quantas tentativas, em potência de 2, precisaria quem
 * conhece a receita inteira (o modo, as opções e as listas de palavras) e só não conhece os
 * sorteios.
 *
 * A conta só vale se receitas diferentes não chegarem à mesma senha. Quem usa esta classe cuida
 * disso; onde não dá para garantir, o comentário do ponto de uso diz.
 *
 * @param random em produção é um `SecureRandom`. `Random.nextInt(limite)` já descarta os valores
 * que dariam mais chance a algumas opções, então as escolhas não têm viés.
 */
internal class Draw(private val random: Random) {
    var bits: Double = 0.0
        private set

    /** Um índice de 0 a [bound] - 1, todos com a mesma chance. */
    fun index(bound: Int): Int {
        require(bound > 0) { "nada para sortear" }
        if (bound == 1) return 0
        bits += log2(bound.toDouble())
        return random.nextInt(bound)
    }

    fun <T> pick(options: List<T>): T = options[index(options.size)]

    /**
     * Um índice sorteado que não soma entropia. Para escolhas que variam a senha mas que não dá para
     * garantir que deixem marca nela (a posição dos números, por exemplo): contar esses bits poderia
     * prometer mais força do que a senha tem; não contar só deixa a estimativa um pouco pessimista.
     */
    fun uncounted(bound: Int): Int = if (bound == 1) 0 else random.nextInt(bound)

    fun pick(options: String): Char = options[index(options.length)]

    /**
     * Um texto de [length] caracteres tirados de [required] e de [optional], em que cada grupo de
     * [required] aparece ao menos uma vez. Todo texto que cumpre a regra tem a mesma chance: sorteia
     * todos os caracteres do alfabeto inteiro e refaz enquanto faltar algum grupo.
     *
     * Garantir um caractere de cada grupo e completar com o resto, como muitos geradores fazem, dá
     * mais chance aos textos com os grupos bem distribuídos; aqui não há essa diferença.
     */
    fun block(required: List<String>, optional: String, length: Int): String {
        val alphabet = required.joinToString("") + optional
        require(length == 0 || alphabet.isNotEmpty()) { "escolha ao menos um tipo de caractere" }
        require(length >= required.size) { "tamanho menor que o número de tipos exigidos" }
        if (length == 0) return ""
        bits += log2(countBlocks(required.map { it.length }, alphabet.length, length))
        val chars = CharArray(length)
        do {
            for (position in chars.indices) chars[position] = alphabet[random.nextInt(alphabet.length)]
        } while (required.any { group -> chars.none { it in group } })
        return String(chars)
    }

    companion object {
        private val LN_2 = ln(2.0)

        /** Bits de mantissa que cabem com folga num `Double`. */
        private const val DOUBLE_BITS = 60

        fun log2(value: Double): Double = ln(value) / LN_2

        fun log2(value: BigInteger): Double {
            val shift = value.bitLength() - DOUBLE_BITS
            return if (shift > 0) log2(value.shiftRight(shift).toDouble()) + shift else log2(value.toDouble())
        }

        /**
         * Quantos textos de [length] caracteres, num alfabeto de [alphabetSize], têm ao menos um
         * caractere de cada grupo exigido (os grupos não se sobrepõem). Inclusão e exclusão: conta
         * todos, tira os que ficam sem um grupo, devolve os que ficaram sem dois, e assim por diante.
         */
        fun countBlocks(requiredSizes: List<Int>, alphabetSize: Int, length: Int): BigInteger {
            var total = BigInteger.ZERO
            for (mask in 0 until (1 shl requiredSizes.size)) {
                val missing = requiredSizes.filterIndexed { group, _ -> mask and (1 shl group) != 0 }
                val term = BigInteger.valueOf((alphabetSize - missing.sum()).toLong()).pow(length)
                total = if (missing.size % 2 == 0) total + term else total - term
            }
            return total
        }
    }
}

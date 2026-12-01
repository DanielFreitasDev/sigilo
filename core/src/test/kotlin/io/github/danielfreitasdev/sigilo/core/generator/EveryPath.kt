package io.github.danielfreitasdev.sigilo.core.generator

import java.util.Random

/**
 * Fonte de "aleatoriedade" que percorre, uma por vez, todas as sequências de sorteio possíveis de um
 * gerador, com a chance de cada uma. Serve para conferir a entropia informada contra a definição,
 * sem confiar na conta do próprio gerador. Uso: `do { restart(); gerar() } while (advance())`.
 */
internal class EveryPath : Random() {
    private val bounds = ArrayList<Int>()
    private val values = ArrayList<Int>()
    private var position = 0
    var probability = 1.0
        private set

    override fun nextInt(bound: Int): Int {
        if (position == values.size) {
            bounds += bound
            values += 0
        }
        check(bounds[position] == bound) { "o mesmo caminho pediu sorteios diferentes" }
        probability /= bound
        return values[position++]
    }

    fun restart() {
        position = 0
        probability = 1.0
    }

    /** Passa para a próxima sequência; `false` quando todas já foram percorridas. */
    fun advance(): Boolean {
        while (values.size > position) {
            values.removeAt(values.lastIndex)
            bounds.removeAt(bounds.lastIndex)
        }
        while (values.isNotEmpty()) {
            val last = values.lastIndex
            if (values[last] + 1 < bounds[last]) {
                values[last]++
                return true
            }
            values.removeAt(last)
            bounds.removeAt(last)
        }
        return false
    }
}

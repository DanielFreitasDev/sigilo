package io.github.danielfreitasdev.sigilo.ui.brand

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Guilhochê: o desenho de linhas finas entrelaçadas das cédulas, dos passaportes e dos mostradores
 * de relógio. Nasceu como proteção contra falsificação, porque é fácil de gerar por uma regra e
 * difícil de copiar à mão. É a textura da marca do Sigilo.
 *
 * Aqui fica só a geometria, em coordenadas unitárias (centro em 0,0 e raio 1 na borda), sem nada
 * do Android: dá para testar na JVM e reaproveitar em qualquer tamanho.
 */

/**
 * Uma faixa: [strands] fios que ondulam [lobes] vezes em volta de um círculo de raio [radius],
 * cada fio defasado do anterior para formarem uma trança.
 *
 * @property amplitude quanto cada fio se afasta do raio médio, para dentro e para fora.
 * @property harmonic peso de uma segunda ondulação, mais rápida, que dá a cada faixa um desenho próprio.
 */
data class GuillocheBand(
    val radius: Float,
    val amplitude: Float,
    val lobes: Int,
    val strands: Int,
    val phase: Float = 0f,
    val harmonic: Float = 0f
) {
    init {
        require(lobes > 0 && strands > 0) { "a faixa precisa de ao menos uma onda e um fio" }
    }

    /** Raio do ponto mais distante do centro que a faixa alcança. */
    val reach: Float get() = radius + amplitude * (1f + kotlin.math.abs(harmonic))

    /**
     * Pontos de um fio, como pares (x, y) em sequência. A curva é fechada: o último ponto repete o
     * primeiro.
     *
     * @param stepsPerLobe quantos segmentos de reta aproximam cada ondulação.
     */
    fun strandPoints(strand: Int, stepsPerLobe: Int = DEFAULT_STEPS_PER_LOBE): FloatArray {
        val steps = lobes * stepsPerLobe
        val offset = phase + TWO_PI * strand / strands
        val points = FloatArray((steps + 1) * 2)
        for (step in 0..steps) {
            val angle = TWO_PI * step / steps
            val wave = cos(lobes * angle + offset) + harmonic * cos(2 * lobes * angle - offset)
            val distance = radius + amplitude * wave
            points[step * 2] = distance * cos(angle)
            points[step * 2 + 1] = distance * sin(angle)
        }
        return points
    }

    companion object {
        const val DEFAULT_STEPS_PER_LOBE = 20
    }
}

/**
 * O selo de um item: duas faixas de guilhochê cujo desenho sai do nome do item. O mesmo nome dá
 * sempre o mesmo selo; nomes diferentes dão selos visivelmente diferentes. É o que faz cada senha
 * ter um rosto próprio na lista, sem depender de cor.
 */
data class Sigil(val outer: GuillocheBand, val inner: GuillocheBand) {
    companion object {
        private val OUTER_LOBES = intArrayOf(6, 7, 8, 9, 10, 11, 12, 14, 16)
        private val INNER_LOBES = intArrayOf(3, 4, 5, 6, 8)

        fun of(name: String): Sigil {
            val random = SeededRandom(name.trim().lowercase())
            val outerAmplitude = random.between(0.055f, 0.085f)
            val outer = GuillocheBand(
                radius = OUTER_EDGE - outerAmplitude,
                amplitude = outerAmplitude,
                lobes = OUTER_LOBES[random.below(OUTER_LOBES.size)],
                strands = 2 + random.below(2),
                phase = random.between(0f, TWO_PI),
                harmonic = random.between(0f, 0.45f)
            )
            val innerAmplitude = random.between(0.045f, 0.075f)
            val inner = GuillocheBand(
                // Colada por dentro da faixa externa, deixando o miolo livre para a inicial do item.
                radius = outer.radius - outerAmplitude - innerAmplitude - INNER_GAP,
                amplitude = innerAmplitude,
                lobes = INNER_LOBES[random.below(INNER_LOBES.size)],
                strands = 2 + random.below(2),
                phase = random.between(0f, TWO_PI),
                harmonic = random.between(0f, 0.6f)
            )
            return Sigil(outer, inner)
        }

        /** Até onde o desenho chega, deixando uma margem para a borda do círculo. */
        private const val OUTER_EDGE = 0.90f
        private const val INNER_GAP = 0.03f
    }
}

/**
 * Gerador de números determinístico: a mesma semente produz a mesma sequência em qualquer aparelho
 * e em qualquer versão do app. Não serve para nada secreto, só para desenhar.
 */
internal class SeededRandom(seed: String) {
    private var state: Long = seed.fold(FNV_OFFSET) { hash, char -> (hash xor char.code.toLong()) * FNV_PRIME }

    private fun next(): Long {
        // SplitMix64: espalha bem sementes parecidas ("Banco" e "Banca" dão desenhos distintos).
        state += -0x61c8864680b583ebL
        var mixed = state
        mixed = (mixed xor (mixed ushr 30)) * -0x40a7b892e31b1a47L
        mixed = (mixed xor (mixed ushr 27)) * -0x6b2fb644ecceee15L
        return mixed xor (mixed ushr 31)
    }

    fun below(bound: Int): Int = ((next() ushr 1) % bound).toInt()

    fun between(from: Float, to: Float): Float = from + (to - from) * ((next() ushr 40).toFloat() / (1L shl 24))

    private companion object {
        const val FNV_OFFSET = -0x340d631b7bdddcdbL
        const val FNV_PRIME = 0x100000001b3L
    }
}

/**
 * Contorno do selo da marca: um círculo de borda ondulada, como um lacre de cera ou um carimbo.
 * Devolve pares (x, y) em coordenadas unitárias; o ponto mais distante fica a [radius] do centro.
 */
fun sealOutline(radius: Float = 1f, scallops: Int = SEAL_SCALLOPS, depth: Float = SEAL_SCALLOP_DEPTH, steps: Int = 360): FloatArray {
    val points = FloatArray((steps + 1) * 2)
    for (step in 0..steps) {
        val angle = TWO_PI * step / steps
        val distance = radius * (1f + depth * cos(scallops * angle)) / (1f + depth)
        // Começa no topo e gira no sentido horário.
        points[step * 2] = distance * sin(angle)
        points[step * 2 + 1] = -distance * cos(angle)
    }
    return points
}

const val SEAL_SCALLOPS = 12
const val SEAL_SCALLOP_DEPTH = 0.052f

internal const val TWO_PI = (2 * PI).toFloat()

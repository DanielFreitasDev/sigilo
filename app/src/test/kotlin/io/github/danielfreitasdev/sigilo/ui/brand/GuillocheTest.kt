package io.github.danielfreitasdev.sigilo.ui.brand

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Test

/** Geometria do selo e do guilhochê: pura, sem Android. */
class GuillocheTest {
    private val manyNames = listOf(
        "",
        " ",
        "GLPI",
        "Banco",
        "Banca",
        "Bancos",
        "E-mail pessoal",
        "Conta de luz — CELPE",
        "Ação & Emoção",
        "ÀÉÎÕÜ çãõ",
        "🔐 Cofre 🔑",
        "👩‍👩‍👧‍👦",
        "x".repeat(5_000),
        "Um nome muito, muito longo para um item de cofre de senhas ".repeat(40)
    ) + (1..300).map { "item $it" }

    private fun Sigil.bands() = listOf(outer, inner)

    private fun radiusOf(points: FloatArray, index: Int) = hypot(points[index * 2].toDouble(), points[index * 2 + 1].toDouble())

    // --- Sigil.of ---

    @Test
    fun `o mesmo nome da sempre o mesmo selo`() {
        assertEquals(Sigil.of("GLPI do trabalho"), Sigil.of("GLPI do trabalho"))
    }

    @Test
    fun `o selo ignora maiusculas e espacos nas pontas`() {
        val base = Sigil.of("banco do brasil")

        assertEquals(base, Sigil.of("Banco do Brasil"))
        assertEquals(base, Sigil.of("  BANCO DO BRASIL \t\n"))
    }

    @Test
    fun `espacos no meio do nome contam`() {
        assertNotEquals(Sigil.of("banco do brasil"), Sigil.of("bancodobrasil"))
    }

    @Test
    fun `nomes parecidos dao selos diferentes`() {
        val banco = Sigil.of("Banco")
        val banca = Sigil.of("Banca")
        val bancos = Sigil.of("Bancos")

        assertNotEquals(banco, banca)
        assertNotEquals(banco, bancos)
        assertNotEquals(banca, bancos)
    }

    @Test
    fun `muitos nomes distintos dao quase todos selos distintos`() {
        val distinct = (1..300).map { Sigil.of("item $it") }.toSet()

        assertTrue(distinct.size >= 290, "só ${distinct.size} selos distintos em 300 nomes")
    }

    @Test
    fun `todos os pontos de todos os fios ficam dentro do circulo unitario`() {
        for (name in manyNames) {
            for (band in Sigil.of(name).bands()) {
                for (strand in 0 until band.strands) {
                    val points = band.strandPoints(strand)
                    for (i in 0 until points.size / 2) {
                        val r = radiusOf(points, i)
                        assertTrue(r < 1.0, "nome \"${name.take(20)}\": ponto a raio $r fora do círculo unitário")
                    }
                }
            }
        }
    }

    @Test
    fun `o desenho nao passa da margem de 0,94 da borda`() {
        // O raio externo máximo é 0,90 + 0,45 * 0,085 = 0,938 (harmônico no teto): sobra margem para a borda.
        for (name in manyNames) {
            val outer = Sigil.of(name).outer
            assertTrue(outer.reach < 0.94f, "alcance externo ${outer.reach}")
        }
    }

    @Test
    fun `a faixa interna deixa o miolo livre para a inicial`() {
        // Pior caso lendo Sigil.of: 0,90 - 2*0,085 (externa) - 0,075 (amplitude interna) - 0,03 (folga)
        // - 0,075 * (1 + 0,6) (amplitude com harmônico no teto) = 0,505. Exige-se mais que 0,5.
        for (name in manyNames) {
            val inner = Sigil.of(name).inner
            var minimum = Double.MAX_VALUE
            for (strand in 0 until inner.strands) {
                val points = inner.strandPoints(strand)
                for (i in 0 until points.size / 2) minimum = minOf(minimum, radiusOf(points, i))
            }
            assertTrue(minimum > 0.5, "nome \"${name.take(20)}\": a faixa interna chega a $minimum do centro")
        }
    }

    @Test
    fun `a faixa interna fica por dentro da externa sem contar o harmonico`() {
        // O desenho prevê uma folga de 0,03 entre as ondas base das duas faixas. O harmônico (segunda
        // ondulação) pode fazer as pontas das faixas se aproximarem além disso: isso é estético, não é
        // uma exigência da marca, então só a folga de projeto é conferida.
        for (name in manyNames) {
            val sigil = Sigil.of(name)
            val gap = (sigil.outer.radius - sigil.outer.amplitude) - (sigil.inner.radius + sigil.inner.amplitude)
            assertTrue(gap > 0.025f, "folga entre as faixas: $gap")
        }
    }

    @Test
    fun `cada faixa tem ao menos duas ondas e dois fios`() {
        for (name in manyNames) {
            for (band in Sigil.of(name).bands()) {
                assertTrue(band.lobes >= 3, "ondas: ${band.lobes}")
                assertTrue(band.strands in 2..3, "fios: ${band.strands}")
            }
        }
    }

    // --- GuillocheBand ---

    @Test
    fun `strandPoints devolve curva fechada com a quantidade de pontos esperada`() {
        val band = GuillocheBand(radius = 0.8f, amplitude = 0.06f, lobes = 7, strands = 3, phase = 0.4f, harmonic = 0.3f)

        for (strand in 0 until band.strands) {
            val points = band.strandPoints(strand)

            // (lobes * passos + 1) pontos, dois números por ponto.
            assertEquals((7 * GuillocheBand.DEFAULT_STEPS_PER_LOBE + 1) * 2, points.size)
            assertEquals(points[0], points[points.size - 2], 1e-4f)
            assertEquals(points[1], points[points.size - 1], 1e-4f)
        }
    }

    @Test
    fun `stepsPerLobe muda a quantidade de pontos`() {
        val band = GuillocheBand(radius = 0.8f, amplitude = 0.05f, lobes = 5, strands = 2)

        assertEquals((5 * 8 + 1) * 2, band.strandPoints(0, stepsPerLobe = 8).size)
        assertEquals((5 * 1 + 1) * 2, band.strandPoints(1, stepsPerLobe = 1).size)
    }

    @Test
    fun `sem ondulacao o fio e um circulo no raio da faixa`() {
        val band = GuillocheBand(radius = 0.7f, amplitude = 0f, lobes = 4, strands = 2)
        val points = band.strandPoints(0)

        for (i in 0 until points.size / 2) assertEquals(0.7, radiusOf(points, i), 1e-4)
    }

    @Test
    fun `os fios de uma faixa sao diferentes entre si`() {
        val band = GuillocheBand(radius = 0.8f, amplitude = 0.06f, lobes = 6, strands = 3)

        assertTrue(!band.strandPoints(0).contentEquals(band.strandPoints(1)))
        assertTrue(!band.strandPoints(1).contentEquals(band.strandPoints(2)))
    }

    @Test
    fun `reach e o ponto mais distante que a faixa alcanca`() {
        val band = GuillocheBand(radius = 0.8f, amplitude = 0.06f, lobes = 6, strands = 3, harmonic = 0.4f)
        var farthest = 0.0
        for (strand in 0 until band.strands) {
            val points = band.strandPoints(strand)
            for (i in 0 until points.size / 2) farthest = maxOf(farthest, radiusOf(points, i))
        }

        assertTrue(farthest <= band.reach + 1e-4, "pontos passam do alcance declarado: $farthest > ${band.reach}")
    }

    @Test
    fun `faixa sem ondas ou sem fios e recusada`() {
        for ((lobes, strands) in listOf(0 to 2, 2 to 0, -1 to 2)) {
            val failure = runCatching { GuillocheBand(0.5f, 0.05f, lobes, strands) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException, "lobes=$lobes strands=$strands deveria ser recusado")
        }
    }

    // --- sealOutline ---

    @Test
    fun `sealOutline fica dentro do raio pedido e toca nele`() {
        for (radius in listOf(0.5f, 1f, 3f)) {
            val points = sealOutline(radius)
            var farthest = 0.0
            for (i in 0 until points.size / 2) farthest = maxOf(farthest, radiusOf(points, i))

            assertTrue(farthest <= radius + 1e-4, "passa do raio $radius: $farthest")
            assertEquals(radius.toDouble(), farthest, 1e-3)
        }
    }

    @Test
    fun `sealOutline tem o numero de ondulacoes esperado`() {
        for (scallops in listOf(6, SEAL_SCALLOPS, 20)) {
            val points = sealOutline(scallops = scallops)
            val radii = (0 until points.size / 2).map { radiusOf(points, it) }
            // Cada ondulação é um máximo local do raio; a curva é fechada, então o último ponto repete o primeiro.
            val ring = radii.dropLast(1)
            val peaks = ring.indices.count { i ->
                val before = ring[(i - 1 + ring.size) % ring.size]
                val after = ring[(i + 1) % ring.size]
                ring[i] > before && ring[i] >= after
            }

            assertEquals(scallops, peaks, "ondulações contadas com scallops=$scallops")
        }
    }

    @Test
    fun `sealOutline e curva fechada que comeca no topo`() {
        val points = sealOutline()

        assertEquals(361 * 2, points.size)
        assertEquals(0f, points[0], 1e-5f)
        assertTrue(points[1] < 0f, "o primeiro ponto deveria estar no topo (y negativo)")
        assertEquals(points[0], points[points.size - 2], 1e-4f)
        assertEquals(points[1], points[points.size - 1], 1e-4f)
    }

    @Test
    fun `o raio de sealOutline segue a formula da ondulacao`() {
        val depth = SEAL_SCALLOP_DEPTH
        val points = sealOutline(steps = 360)
        for (step in 0..360 step 15) {
            val angle = 2 * PI * step / 360
            val expected = (1 + depth * cos(SEAL_SCALLOPS * angle)) / (1 + depth)
            assertEquals(expected, radiusOf(points, step), 1e-4, "passo $step")
        }
    }

    // --- SeededRandom ---

    @Test
    fun `SeededRandom com a mesma semente repete a sequencia`() {
        val first = SeededRandom("Banco")
        val second = SeededRandom("Banco")

        val a = List(20) { first.below(1000) }
        val b = List(20) { second.below(1000) }

        assertEquals(a, b)
    }

    @Test
    fun `SeededRandom com sementes parecidas diverge`() {
        val a = SeededRandom("Banco")
        val b = SeededRandom("Banca")

        assertNotEquals(List(10) { a.below(1_000_000) }, List(10) { b.below(1_000_000) })
    }

    @Test
    fun `SeededRandom e estavel entre versoes`() {
        // Valores fixos: se a sequência mudar, todos os selos já vistos pelo usuário mudam de rosto.
        val random = SeededRandom("GLPI")

        assertEquals(listOf(111, 273, 731, 236, 947), List(5) { random.below(1000) })
    }

    @Test
    fun `below respeita o limite`() {
        val random = SeededRandom("limites")

        repeat(5_000) {
            val value = random.below(7)
            assertTrue(value in 0 until 7, "below(7) devolveu $value")
        }
    }

    @Test
    fun `below com limite 1 sempre devolve zero`() {
        val random = SeededRandom("um")

        repeat(100) { assertEquals(0, random.below(1)) }
    }

    @Test
    fun `below alcanca todos os valores do intervalo`() {
        val random = SeededRandom("cobertura")

        val seen = List(2_000) { random.below(9) }.toSet()

        assertEquals((0 until 9).toSet(), seen)
    }

    @Test
    fun `between respeita os limites`() {
        val random = SeededRandom("entre")

        repeat(5_000) {
            val value = random.between(0.045f, 0.075f)
            assertTrue(value >= 0.045f && value < 0.075f, "between devolveu $value")
        }
    }

    @Test
    fun `between espalha os valores pelo intervalo`() {
        val random = SeededRandom("espalha")
        val values = List(2_000) { random.between(10f, 20f) }

        assertTrue(values.min() < 10.5f, "mínimo ${values.min()}")
        assertTrue(values.max() > 19.5f, "máximo ${values.max()}")
        assertEquals(15.0, values.average(), 0.3)
    }
}

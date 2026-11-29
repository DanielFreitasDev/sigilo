package io.github.danielfreitasdev.sigilo.core.strength

import kotlin.test.assertEquals
import org.junit.Test

class CrackTimeTest {
    private val year = 365.25 * 24 * 3600

    @Test
    fun `escolhe a unidade mais legivel para cada grandeza`() {
        assertEquals(CrackTime(CrackTimeUnit.INSTANT, 0), CrackTime.fromSeconds(0.0))
        assertEquals(CrackTime(CrackTimeUnit.INSTANT, 0), CrackTime.fromSeconds(0.99))
        assertEquals(CrackTime(CrackTimeUnit.SECONDS, 1), CrackTime.fromSeconds(1.0))
        assertEquals(CrackTime(CrackTimeUnit.SECONDS, 59), CrackTime.fromSeconds(59.9))
        assertEquals(CrackTime(CrackTimeUnit.MINUTES, 1), CrackTime.fromSeconds(60.0))
        assertEquals(CrackTime(CrackTimeUnit.HOURS, 23), CrackTime.fromSeconds(23.5 * 3600))
        assertEquals(CrackTime(CrackTimeUnit.DAYS, 12), CrackTime.fromSeconds(12.0 * 86400))
        assertEquals(CrackTime(CrackTimeUnit.MONTHS, 6), CrackTime.fromSeconds(190.0 * 86400))
        assertEquals(CrackTime(CrackTimeUnit.YEARS, 37), CrackTime.fromSeconds(37.4 * year))
        assertEquals(CrackTime(CrackTimeUnit.CENTURIES, 3), CrackTime.fromSeconds(350 * year))
        assertEquals(CrackTime(CrackTimeUnit.THOUSAND_YEARS, 12), CrackTime.fromSeconds(12_300 * year))
        assertEquals(CrackTime(CrackTimeUnit.MILLION_YEARS, 40), CrackTime.fromSeconds(40.9e6 * year))
        assertEquals(CrackTime(CrackTimeUnit.BILLION_YEARS, 2), CrackTime.fromSeconds(2.5e9 * year))
        assertEquals(CrackTime(CrackTimeUnit.ETERNITY, 0), CrackTime.fromSeconds(1e30))
        assertEquals(CrackTime(CrackTimeUnit.ETERNITY, 0), CrackTime.fromSeconds(Double.POSITIVE_INFINITY))
    }
}

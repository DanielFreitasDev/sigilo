package io.github.danielfreitasdev.sigilo.core.security

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class LockoutPolicyTest {
    @Test
    fun `os primeiros erros nao impoem espera`() {
        for (attempts in 0..LockoutPolicy.FREE_ATTEMPTS) assertEquals(0, LockoutPolicy.waitMillisAfter(attempts))
    }

    @Test
    fun `a espera cresce a cada erro e para em trinta minutos`() {
        val waits = (5..12).map(LockoutPolicy::waitMillisAfter)

        assertEquals(30_000, waits.first())
        assertTrue(waits.zipWithNext().all { (previous, next) -> next >= previous })
        assertEquals(1_800_000, waits.last())
        assertEquals(1_800_000, LockoutPolicy.waitMillisAfter(10_000))
    }
}

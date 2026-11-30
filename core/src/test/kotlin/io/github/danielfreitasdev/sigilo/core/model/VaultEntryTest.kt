package io.github.danielfreitasdev.sigilo.core.model

import java.util.concurrent.TimeUnit.DAYS
import java.util.concurrent.TimeUnit.HOURS
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class VaultEntryTest {
    private val created = 1_000_000_000_000L
    private val entry = VaultEntry(
        id = "1",
        title = "GLPI",
        password = "primeira",
        passwordSince = created,
        rotationDays = 60,
        createdAt = created,
        updatedAt = created
    )

    @Test
    fun `item sem validade nunca vence`() {
        assertEquals(Expiry.None, entry.copy(rotationDays = 0).expiry(created + DAYS.toMillis(5000)))
    }

    @Test
    fun `conta os dias que faltam arredondando para cima`() {
        assertEquals(Expiry.Valid(60), entry.expiry(created))
        assertEquals(Expiry.Valid(60), entry.expiry(created + HOURS.toMillis(1)))
        assertEquals(Expiry.Valid(59), entry.expiry(created + DAYS.toMillis(1)))
    }

    @Test
    fun `avisa quando faltam sete dias ou menos`() {
        assertEquals(Expiry.Valid(8), entry.expiry(created + DAYS.toMillis(52)))
        assertEquals(Expiry.Soon(7), entry.expiry(created + DAYS.toMillis(53)))
        assertEquals(Expiry.Soon(1), entry.expiry(created + DAYS.toMillis(60) - 1))
    }

    @Test
    fun `vence exatamente no prazo e conta os dias de atraso`() {
        assertEquals(Expiry.Expired(0), entry.expiry(created + DAYS.toMillis(60)))
        assertEquals(Expiry.Expired(3), entry.expiry(created + DAYS.toMillis(63)))
    }

    @Test
    fun `datas absurdas nao fazem a conta da validade dar a volta`() {
        // Sem limite, início perto do maior Long somado ao prazo virava um número negativo:
        // o item aparecia "vencendo em -600 milhões de dias".
        val farFuture = entry.copy(passwordSince = Long.MAX_VALUE - 10, rotationDays = 1)
        val farPast = entry.copy(passwordSince = Long.MIN_VALUE, rotationDays = 60)
        val endless = entry.copy(passwordSince = Long.MAX_VALUE, rotationDays = Int.MAX_VALUE)

        assertTrue(assertIs<Expiry.Valid>(farFuture.expiry(created)).daysLeft > 0)
        assertTrue(assertIs<Expiry.Expired>(farPast.expiry(created)).daysOverdue > 0)
        assertEquals(Expiry.Valid(Int.MAX_VALUE), endless.expiry(created))
        assertTrue(assertIs<Expiry.Expired>(entry.expiry(Long.MAX_VALUE)).daysOverdue > 0)
        assertEquals(Expiry.Valid(Int.MAX_VALUE), endless.expiry(Long.MIN_VALUE))
    }

    @Test
    fun `validade negativa conta como sem validade`() {
        assertEquals(Expiry.None, entry.copy(rotationDays = -5).expiry(created))
    }

    @Test
    fun `item bem formado tem identificador nome e senha e validade dentro da faixa`() {
        assertTrue(entry.isWellFormed)
        assertTrue(entry.copy(rotationDays = 0).isWellFormed)
        assertTrue(entry.copy(rotationDays = EntryDetails.MAX_ROTATION_DAYS).isWellFormed)
        assertFalse(entry.copy(id = " ").isWellFormed)
        assertFalse(entry.copy(title = "").isWellFormed)
        assertFalse(entry.copy(password = "").isWellFormed)
        assertFalse(entry.copy(rotationDays = -1).isWellFormed)
        assertFalse(entry.copy(rotationDays = EntryDetails.MAX_ROTATION_DAYS + 1).isWellFormed)
        assertFalse(entry.copy(history = listOf(PasswordRecord("", 1, 2))).isWellFormed)
    }

    @Test
    fun `texto bem formado nao muda e surrogate solto vira o caractere de substituicao`() {
        val emoji = "\uD83D\uDE00"
        for (intact in listOf("", "Senha#1", "ação", "a${emoji}b", "\uFFFD", emoji + emoji)) assertEquals(intact, intact.wellFormed())

        assertEquals("a\uFFFD", "a\uD83D".wellFormed())
        assertEquals("\uFFFDb", "\uDE00b".wellFormed())
        assertEquals("\uFFFD\uFFFD", "\uDE00\uD83D".wellFormed())
        assertEquals("\uFFFD$emoji", "\uD83D$emoji".wellFormed())
        assertEquals("$emoji\uFFFD", "$emoji\uDE00".wellFormed())
    }

    @Test
    fun `trocar a senha manda a anterior para o topo do historico e reinicia o prazo`() {
        val later = created + DAYS.toMillis(58)
        val muchLater = later + DAYS.toMillis(60)

        val twice = entry.withNewPassword("segunda", later).withNewPassword("terceira", muchLater)

        assertEquals("terceira", twice.password)
        assertEquals(muchLater, twice.passwordSince)
        assertEquals(
            listOf(PasswordRecord("segunda", later, muchLater), PasswordRecord("primeira", created, later)),
            twice.history
        )
        assertEquals(Expiry.Valid(60), twice.expiry(muchLater))
    }

    @Test
    fun `relogio voltando nao cria periodo que termina antes de comecar`() {
        val clockWentBack = created - DAYS.toMillis(3)

        val changed = entry.withNewPassword("segunda", clockWentBack)

        val retired = changed.history.single()
        assertEquals(created, retired.since)
        assertEquals(created, retired.until)
        assertEquals(clockWentBack, changed.passwordSince)
    }

    @Test
    fun `detecta senha repetida seja a atual ou uma antiga`() {
        val later = created + DAYS.toMillis(58)
        val changed = entry.withNewPassword("segunda", later)

        assertEquals(PasswordReuse.Current, changed.reuseOf("segunda"))
        assertEquals(PasswordReuse.Previous(usedUntil = later), changed.reuseOf("primeira"))
        assertNull(changed.reuseOf("Primeira"))
        assertEquals(setOf("primeira", "segunda"), changed.allPasswords)
    }

    @Test
    fun `recusa trocar pela mesma senha ou por senha vazia`() {
        assertFailsWith<IllegalArgumentException> { entry.withNewPassword("primeira", created) }
        assertFailsWith<IllegalArgumentException> { entry.withNewPassword("", created) }
    }

    @Test
    fun `o texto de depuracao nunca revela senhas`() {
        val text = entry.withNewPassword("segunda", created + 1).toString() + VaultContent(entries = listOf(entry))

        assertEquals(false, text.contains("primeira") || text.contains("segunda"))
    }

    @Test
    fun `detalhes exigem nome e validade plausivel`() {
        assertFailsWith<IllegalArgumentException> { EntryDetails(title = "  ") }
        assertFailsWith<IllegalArgumentException> { EntryDetails(title = "x", rotationDays = -1) }
        assertFailsWith<IllegalArgumentException> { EntryDetails(title = "x", rotationDays = 100_000) }
    }
}

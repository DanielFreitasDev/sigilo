package io.github.danielfreitasdev.sigilo.ui

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorController
import io.github.danielfreitasdev.sigilo.ui.vault.ChangePasswordViewModel
import java.time.Duration
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** O gerador no modo "Personalizada" e as sugestões da troca de senha de um item. */
class GeneratorUiTest : ScreenTestBase() {
    /** Senhas sugeridas na tela: a primeira linha de texto de cada linha de sugestão (a que tem "Copiar"). */
    private fun suggestedPasswords(): List<String> {
        val rows = rule.onAllNodes(hasContentDescription("Copiar") and hasClickAction()).fetchSemanticsNodes()
        return rows.mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
    }

    private fun openWordMode(word: String = "Daniel") {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        rule.onNodeWithText("Personalizada").performClick()
        waitFor("Digite uma palavra ou nome para receber sugestões.")
        rule.onNodeWithText("Palavras ou nomes").performTextInput(word)
        // O gerador espera o usuário parar de digitar; adianta o relógio do Android simulado.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        rule.waitUntil(15_000) { suggestedPasswords().size == 4 }
    }

    private fun regenerateTimes(times: Int, check: (List<String>) -> Unit) {
        repeat(times) {
            rule.onNodeWithText("Gerar outras").performClick()
            rule.waitForIdle()
            check(suggestedPasswords())
        }
    }

    @Test
    fun `no modo com palavra o gerador sugere quatro senhas`() {
        openWordMode()

        assertEquals(4, suggestedPasswords().size)
        assertTrue(suggestedPasswords().all { it.length >= 8 }, "sugestões curtas demais: ${suggestedPasswords().map { it.length }}")
    }

    @Test
    fun `com numeros desligado nenhuma sugestao tem digito`() {
        openWordMode()

        rule.onNodeWithText("Números").performClick()
        rule.waitUntil(15_000) { suggestedPasswords().size == 4 && suggestedPasswords().none { p -> p.any(Char::isDigit) } }

        assertTrue(suggestedPasswords().none { p -> p.any(Char::isDigit) })
        regenerateTimes(6) { passwords ->
            assertTrue(passwords.none { p -> p.any(Char::isDigit) }, "dígito com Números desligado")
        }
    }

    @Test
    fun `com numeros desligado e a palavra com digitos os digitos da palavra saem`() {
        openWordMode(word = "Rua123")

        rule.onNodeWithText("Números").performClick()
        rule.waitUntil(15_000) { suggestedPasswords().size == 4 && suggestedPasswords().none { p -> p.any(Char::isDigit) } }

        regenerateTimes(4) { passwords -> assertTrue(passwords.none { p -> p.any(Char::isDigit) }) }
    }

    @Test
    fun `com simbolos desligado nenhuma sugestao tem arroba exclamacao ou cifrao`() {
        openWordMode()

        rule.onNodeWithText("Símbolos").performClick()
        rule.waitUntil(15_000) { suggestedPasswords().size == 4 && suggestedPasswords().none { p -> p.any { it in "@!$" } } }

        assertTrue(suggestedPasswords().none { p -> p.any { it in "@!$" } })
        regenerateTimes(6) { passwords ->
            assertTrue(passwords.none { p -> p.any { it in "@!$" } }, "símbolo com Símbolos desligado")
        }
    }

    @Test
    fun `ligar numeros de novo traz digitos de volta`() {
        openWordMode()
        rule.onNodeWithText("Números").performClick()
        rule.waitUntil(15_000) { suggestedPasswords().none { p -> p.any(Char::isDigit) } }

        rule.onNodeWithText("Números").performClick()

        var rounds = 0
        while (suggestedPasswords().none { p -> p.any(Char::isDigit) } && rounds < 20) {
            rule.onNodeWithText("Gerar outras").performClick()
            rule.waitForIdle()
            rounds++
        }
        assertTrue(suggestedPasswords().any { p -> p.any(Char::isDigit) }, "nenhum dígito em $rounds levas com Números ligado")
    }

    @Test
    fun `gerar outras troca as sugestoes`() {
        openWordMode()
        val before = suggestedPasswords().toSet()

        rule.onNodeWithText("Gerar outras").performClick()

        rule.waitUntil(15_000) { suggestedPasswords().let { now -> now.size == 4 && now.none { it in before } } }
    }

    // --- troca de senha de um item: as sugestões nunca repetem senha já usada ---

    private val spec = RandomPasswordSpec.forDifficulty(Difficulty.MEDIUM)

    /** As primeiras oito senhas que um gerador com esta semente produz, na ordem. */
    private fun knownSequence(): List<String> = PasswordGenerator(Random(7)).let { reference -> List(8) { reference.random(spec) } }

    @Test
    fun `na troca de senha nenhuma sugestao repete a senha atual nem uma do historico`() {
        val sequence = knownSequence()
        // Atual = sequence[0]; histórico = sequence[1] e sequence[2]: justamente as que o gerador sortearia primeiro.
        openVaultWith(EntryDetails("GLPI") to sequence[2])
        runOnMainLooper {
            container.vault.changePassword(entries().single().id, sequence[1])
            container.vault.changePassword(entries().single().id, sequence[0])
        }
        val entry = entries().single()
        assertEquals(setOf(sequence[0], sequence[1], sequence[2]), entry.allPasswords)

        val viewModel = ChangePasswordViewModel(
            container.vault,
            container.strength,
            PasswordGenerator(Random(7)),
            container.notices,
            entry.id
        )

        val suggested = viewModel.suggestions.suggestions.map { it.password }
        assertEquals(4, suggested.size)
        assertTrue(suggested.none { it in entry.allPasswords }, "sugestão repete uma senha já usada")
        // Sem a exclusão o gerador (mesma semente) devolveria as três primeiras: o teste prova que ela agiu.
        assertEquals(sequence.subList(3, 7), suggested)
    }

    @Test
    fun `o controle do teste sem exclusao devolve justamente as senhas ja usadas`() {
        val sequence = knownSequence()
        val scope = CoroutineScope(SupervisorJob())

        val controller = GeneratorController(PasswordGenerator(Random(7)), container.strength, scope)

        assertEquals(sequence.subList(0, 4), controller.suggestions.map { it.password })
        scope.cancel()
    }
}

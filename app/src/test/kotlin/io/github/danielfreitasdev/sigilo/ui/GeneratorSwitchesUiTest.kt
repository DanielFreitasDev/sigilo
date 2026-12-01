package io.github.danielfreitasdev.sigilo.ui

import android.os.Looper
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Pedido do dono: uma senha a partir de uma palavra dele ("cachorro", "Daniel"), com trocadilhos
 * ("a" vira "@", "i" vira "!"), e números, caracteres especiais e maiúsculas só se ele quiser. Aqui
 * tudo é acionado pelos controles da tela, na aba Gerador e na folha de sugestões do cadastro.
 */
class GeneratorSwitchesUiTest : SuggestionsTestBase() {
    private val symbols = PasswordGenerator.SYMBOLS
    private val cachorro = Regex("[cC][aA@4][cC][hH][oO0][rR][rR][oO0]")
    private val marina = Regex("[mM][aA@4][rR][iI!1][nN][aA@4]")

    private fun openGenerator() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        awaitSuggestions(copy)
    }

    private fun typeWord(word: String, action: String) {
        rule.onNodeWithText("Personalizada").performClick()
        waitFor("Digite uma palavra ou nome para receber sugestões.")
        rule.onNodeWithText("Palavras ou nomes").performTextInput(word)
        // O gerador espera o usuário parar de digitar; adianta o relógio do Android simulado.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        awaitSuggestions(action)
    }

    private fun openWordMode(word: String) {
        openGenerator()
        typeWord(word, copy)
    }

    /** Confere [check] na leva atual e em mais [extra] levas pedidas em "Gerar outras". */
    private fun forSeveralBatches(action: String, extra: Int = 5, check: (List<String>) -> Unit) {
        check(suggestedPasswords(action))
        repeat(extra) {
            rule.onNodeWithText("Gerar outras").performScrollTo().performClick()
            rule.waitForIdle()
            check(suggestedPasswords(action))
        }
    }

    private fun toggle(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()

    // --- palavra: "cachorro" e outra palavra neutra ---

    @Test
    fun `a palavra cachorro vira senhas reconheciveis com trocadilhos`() {
        openWordMode("cachorro")

        forSeveralBatches(copy) { passwords ->
            assertEquals(4, passwords.size)
            assertTrue(passwords.all { cachorro.containsMatchIn(it) }, "palavra irreconhecível em $passwords")
            // "a" e "o" têm troca possível: ao menos uma acontece, então a palavra nunca sai por extenso.
            assertTrue(passwords.none { it.contains("cachorro", ignoreCase = true) }, "sem trocadilho em $passwords")
        }
    }

    @Test
    fun `outra palavra neutra tambem vira senhas reconheciveis com trocadilhos`() {
        openWordMode("Marina")

        forSeveralBatches(copy) { passwords ->
            assertEquals(4, passwords.size)
            assertTrue(passwords.all { marina.containsMatchIn(it) }, "palavra irreconhecível em $passwords")
            assertTrue(passwords.none { it.contains("marina", ignoreCase = true) }, "sem trocadilho em $passwords")
        }
    }

    @Test
    fun `trocar a palavra digitada troca as sugestoes`() {
        openWordMode("cachorro")

        rule.onNodeWithText("Palavras ou nomes").performTextReplacement("Marina")
        // A lista só é refeita quando o usuário para de digitar.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

        awaitSuggestions(copy) { list -> list.all { marina.containsMatchIn(it) } }
        assertTrue(suggestedPasswords(copy).none { cachorro.containsMatchIn(it) })
    }

    // --- palavra: maiúsculas, números e especiais ---

    @Test
    fun `no modo palavra desligar maiusculas tira toda maiuscula e ligar traz de volta`() {
        openWordMode("cachorro")
        awaitSuggestions(copy) { list -> list.all { p -> p.any(Char::isUpperCase) } }

        toggle("Maiúsculas")

        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isUpperCase) } }
        forSeveralBatches(copy) { passwords -> assertTrue(passwords.none { p -> p.any(Char::isUpperCase) }, "maiúscula em $passwords") }
        toggle("Maiúsculas")
        awaitSuggestions(copy) { list -> list.all { p -> p.any(Char::isUpperCase) } }
    }

    @Test
    fun `no modo palavra desligar numeros e simbolos deixa so letras`() {
        openWordMode("cachorro")

        toggle("Números")
        toggle("Símbolos")

        awaitSuggestions(copy) { list -> list.all { p -> p.all(Char::isLetter) } }
        forSeveralBatches(copy) { passwords ->
            assertTrue(passwords.all { p -> p.all(Char::isLetter) }, "caractere que não é letra em $passwords")
            // Sem números nem símbolos não há trocadilho: a palavra entra por extenso.
            assertTrue(passwords.all { it.contains("cachorro", ignoreCase = true) }, "palavra alterada em $passwords")
        }
    }

    @Test
    fun `no modo palavra desligar so os numeros mantem os simbolos e vice versa`() {
        openWordMode("cachorro")

        toggle("Números")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isDigit) } }
        forSeveralBatches(copy) { passwords ->
            assertTrue(passwords.none { p -> p.any(Char::isDigit) }, "dígito em $passwords")
            assertTrue(passwords.all { p -> p.any { it in symbols } }, "sem símbolo em $passwords")
        }

        toggle("Números")
        toggle("Símbolos")
        awaitSuggestions(copy) { list -> list.none { p -> p.any { it in symbols } } }
        forSeveralBatches(copy) { passwords ->
            assertTrue(passwords.none { p -> p.any { it in symbols } }, "símbolo em $passwords")
            assertTrue(passwords.all { p -> p.any(Char::isDigit) }, "sem dígito em $passwords")
        }
    }

    // --- modo aleatório: um controle por tipo de caractere ---

    private fun assertToggleRemovesAndRestores(label: String, hasType: (Char) -> Boolean) {
        toggle(label)
        awaitSuggestions(copy) { list -> list.none { p -> p.any(hasType) } }
        forSeveralBatches(copy) { passwords ->
            assertTrue(passwords.none { p -> p.any(hasType) }, "$label desligado, mas há o tipo em $passwords")
        }

        toggle(label)
        // Ligado, o gerador garante ao menos um caractere do tipo em toda senha.
        awaitSuggestions(copy) { list -> list.all { p -> p.any(hasType) } }
    }

    @Test
    fun `no modo aleatorio desligar e ligar maiusculas muda as sugestoes`() {
        openGenerator()

        assertToggleRemovesAndRestores("Maiúsculas", Char::isUpperCase)
    }

    @Test
    fun `no modo aleatorio desligar e ligar minusculas muda as sugestoes`() {
        openGenerator()

        assertToggleRemovesAndRestores("Minúsculas", Char::isLowerCase)
    }

    @Test
    fun `no modo aleatorio desligar e ligar numeros muda as sugestoes`() {
        openGenerator()

        assertToggleRemovesAndRestores("Números", Char::isDigit)
    }

    @Test
    fun `no modo aleatorio desligar e ligar simbolos muda as sugestoes`() {
        openGenerator()

        assertToggleRemovesAndRestores("Símbolos") { it in symbols }
    }

    @Test
    fun `no modo aleatorio ligar sem parecidos tira os caracteres que se confundem`() {
        openGenerator()

        toggle("Sem parecidos (0/O, 1/l)")

        awaitSuggestions(copy) { list -> list.none { p -> p.any { it in "O0oIl1" } } }
        forSeveralBatches(copy) { passwords -> assertTrue(passwords.none { p -> p.any { it in "O0oIl1" } }, "parecido em $passwords") }
    }

    @Test
    fun `no modo aleatorio o ultimo tipo de caractere ligado nao deixa desligar`() {
        openGenerator()
        toggle("Maiúsculas")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isUpperCase) } }
        toggle("Minúsculas")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isLowerCase) } }
        toggle("Números")
        awaitSuggestions(copy) { list -> list.all { p -> p.all { it in symbols } } }

        // Só os símbolos sobraram: desligá-los deixaria a senha sem caracteres, então o controle não age.
        toggle("Símbolos")

        rule.waitForIdle()
        forSeveralBatches(copy) { passwords ->
            assertEquals(4, passwords.size)
            assertTrue(passwords.all { p -> p.isNotEmpty() && p.all { it in symbols } }, "senha fora do único tipo ligado: $passwords")
        }
    }

    // --- folha de sugestões do cadastro ---

    @Test
    fun `na folha do cadastro a palavra cachorro sem numeros nem simbolos grava a senha escolhida`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Dificuldade")
        typeWord("cachorro", use)

        toggle("Números")
        toggle("Símbolos")
        awaitSuggestions(use) { list -> list.all { p -> p.all(Char::isLetter) } }
        val chosen = suggestedPasswords(use)[0]
        assertTrue(chosen.contains("cachorro", ignoreCase = true), "senha sem a palavra: $chosen")
        pickSuggestion(use, 0)
        waitUntilGone("Dificuldade")
        rule.onNodeWithText("Salvar").performClick()

        waitFor("Senha atual")
        assertEquals(chosen, entries().single().password)
    }
}

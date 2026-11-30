package io.github.danielfreitasdev.sigilo.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** O que a senha de um item entrega à árvore de acessibilidade, oculta e revelada. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PasswordTextTest {
    @get:Rule
    val rule = createComposeRule()

    private val secret = "Senha-do-banco#1"

    private fun passwordNode() = rule.onNode(
        SemanticsMatcher("texto de senha") { node ->
            node.config.contains(SemanticsProperties.Text) || node.config.contains(SemanticsProperties.ContentDescription)
        }
    ).fetchSemanticsNode().config

    @Test
    fun `senha oculta nao entrega o texto a ninguem`() {
        rule.setContent { SigiloTheme { PasswordText(secret, revealed = false) } }

        val config = passwordNode()

        assertNull(config.getOrNull(SemanticsProperties.Text))
        assertEquals(listOf("Senha oculta"), config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun `senha revelada e lida pelo leitor de tela e marcada como dado sensivel`() {
        rule.setContent { SigiloTheme { PasswordText(secret, revealed = true) } }

        val config = passwordNode()

        assertEquals(secret, config.getOrNull(SemanticsProperties.Text)?.single()?.text)
        // Com a marca, o Android 14 em diante só mostra este texto a ferramentas de acessibilidade
        // de verdade, e não a qualquer app que tenha conseguido o serviço.
        assertTrue(config.getOrNull(SemanticsProperties.IsSensitiveData) == true)
    }

    @Test
    fun `senha revelada volta a ficar oculta sozinha depois de trinta segundos`() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SigiloTheme {
                var revealed by rememberReveal()
                Column {
                    PasswordText(secret, revealed)
                    Button(onClick = { revealed = !revealed }) { Text("alternar") }
                }
            }
        }
        fun shown() = rule.onAllNodesWithText(secret).fetchSemanticsNodes().isNotEmpty()
        rule.mainClock.advanceTimeByFrame()
        assertFalse(shown())

        rule.onNodeWithText("alternar").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue(shown())
        rule.mainClock.advanceTimeBy(REVEAL_MILLIS - 2_000)
        assertTrue(shown())

        rule.mainClock.advanceTimeBy(2_000)
        assertFalse(shown())
    }

    @Test
    fun `ocultar a mao e revelar de novo recomeca a contagem`() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SigiloTheme {
                var revealed by rememberReveal()
                Column {
                    PasswordText(secret, revealed)
                    Button(onClick = { revealed = !revealed }) { Text("alternar") }
                }
            }
        }
        fun shown() = rule.onAllNodesWithText(secret).fetchSemanticsNodes().isNotEmpty()

        rule.onNodeWithText("alternar").performClick()
        rule.mainClock.advanceTimeBy(20_000)
        rule.onNodeWithText("alternar").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        assertFalse(shown())
        rule.onNodeWithText("alternar").performClick()
        rule.mainClock.advanceTimeBy(20_000)

        // Trinta segundos desde a PRIMEIRA revelação já passaram; desde a segunda, não.
        assertTrue(shown())
    }
}

package io.github.danielfreitasdev.sigilo.ui.components

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import kotlin.test.assertEquals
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
}

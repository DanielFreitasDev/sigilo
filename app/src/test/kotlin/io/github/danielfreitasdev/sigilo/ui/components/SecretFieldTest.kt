package io.github.danielfreitasdev.sigilo.ui.components

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * O campo seguro do Compose mascara só o que é desenhado: para os serviços de acessibilidade ele
 * entrega o texto original. O `SecretField` cobre essa falha, e este teste avisa se uma atualização
 * do Compose a reabrir (veja `docs/learning/gotcha-campo-seguro-acessibilidade.md`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SecretFieldTest {
    @get:Rule
    val rule = createComposeRule()

    private val secret = "cavalo-bateria-grampo-42"

    /** Tudo o que a árvore de acessibilidade carrega, de qualquer nó, em qualquer propriedade de texto. */
    private fun everythingExposed(): String {
        val seen = StringBuilder()
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { seen.append(it.text).append('\n') }
            node.config.getOrNull(SemanticsProperties.InputText)?.let { seen.append(it.text).append('\n') }
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { seen.append(it.text).append('\n') }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { seen.append(it).append('\n') }
            node.config.getOrNull(SemanticsProperties.StateDescription)?.let { seen.append(it).append('\n') }
            node.children.forEach(::visit)
        }
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::visit)
        return seen.toString()
    }

    @Test
    fun `com a senha oculta a arvore de acessibilidade so recebe bolinhas`() {
        val state = TextFieldState()
        rule.setContent { SigiloTheme { SecretField(state, "Senha mestra") } }

        rule.onNodeWithText("Senha mestra").performTextInput(secret)
        rule.waitForIdle()

        val exposed = everythingExposed()
        assertFalse(secret in exposed, exposed)
        assertFalse(secret.take(6) in exposed, exposed)
        assertTrue("•".repeat(secret.length) in exposed, exposed)
        assertEquals(secret, state.text.toString())
    }

    @Test
    fun `revelada pelo dono a senha passa a ser lida e ao ocultar volta a ser bolinhas`() {
        val state = TextFieldState()
        rule.setContent { SigiloTheme { SecretField(state, "Senha mestra") } }
        rule.onNodeWithText("Senha mestra").performTextInput(secret)

        rule.onNodeWithContentDescription("Mostrar").performClick()
        rule.waitForIdle()
        assertTrue(secret in everythingExposed())

        rule.onNodeWithContentDescription("Ocultar").performClick()
        rule.waitForIdle()
        assertFalse(secret in everythingExposed())
    }

    @Test
    fun `revelada pelo dono a senha vai marcada como dado sensivel`() {
        val state = TextFieldState()
        rule.setContent { SigiloTheme { SecretField(state, "Senha mestra") } }
        rule.onNodeWithText("Senha mestra").performTextInput(secret)

        rule.onNodeWithContentDescription("Mostrar").performClick()
        rule.waitForIdle()

        val field = rule.onNodeWithText("Senha mestra").fetchSemanticsNode().config
        assertEquals(true, field.getOrNull(SemanticsProperties.IsSensitiveData))
    }

    @Test
    fun `a senha digitada e revelada volta a ser bolinhas sozinha depois de trinta segundos`() {
        val state = TextFieldState()
        rule.setContent { SigiloTheme { SecretField(state, "Senha mestra") } }
        rule.onNodeWithText("Senha mestra").performTextInput(secret)
        rule.onNodeWithContentDescription("Mostrar").performClick()
        rule.waitForIdle()
        assertTrue(secret in everythingExposed())

        rule.mainClock.advanceTimeBy(REVEAL_MILLIS + 1_000)
        rule.waitForIdle()

        assertFalse(secret in everythingExposed())
        assertEquals(secret, state.text.toString())
    }
}

package io.github.danielfreitasdev.sigilo.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.ui.components.PrivateKeyboard
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.Test

/**
 * O que o app diz ao teclado quando um campo de texto recebe o foco. O teste pergunta à própria
 * janela, do jeito que o Android pergunta, e olha a marca "não aprenda com o que for digitado".
 *
 * Os campos de diálogos ficam de fora daqui: no Robolectric a janela de um diálogo não ganha foco,
 * e sem foco de janela nenhum campo pede o teclado. Eles são conferidos no emulador, com
 * `adb shell dumpsys input_method` (veja `docs/learning/reference-validacao-no-emulador.md`).
 */
class PrivateKeyboardTest : ScreenTestBase() {
    /** As opções que o teclado recebe do campo em foco na janela de [field]. */
    private fun imeOptionsOf(field: SemanticsNodeInteraction): Int {
        field.performClick()
        rule.waitForIdle()
        val view = (field.fetchSemanticsNode().root as ViewRootForTest).view
        val info = EditorInfo()
        assertNotNull(view.onCreateInputConnection(info), "nenhum campo em foco pediu o teclado")
        return info.imeOptions
    }

    private fun learns(options: Int) = options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0

    @Test
    fun `controle - um campo do Compose sozinho deixa o teclado aprender`() {
        // É este o comportamento da plataforma que o app precisa mudar.
        rule.setContent { BasicTextField(rememberTextFieldState(), Modifier.testTag("campo")) }

        assertEquals(true, learns(imeOptionsOf(rule.onNodeWithTag("campo"))))
    }

    @Test
    fun `dentro do app todo campo pede ao teclado que nao aprenda`() {
        rule.setContent { PrivateKeyboard { BasicTextField(rememberTextFieldState(), Modifier.testTag("campo")) } }

        assertEquals(false, learns(imeOptionsOf(rule.onNodeWithTag("campo"))))
    }

    @Test
    fun `a busca da tela inicial nao ensina nomes de itens ao teclado`() {
        openVaultWith(EntryDetails("Banco") to "Senha-do-banco#1")
        launch()
        waitFor("Banco")

        assertEquals(false, learns(imeOptionsOf(rule.onNodeWithText("Buscar", substring = true))))
    }

    @Test
    fun `o cadastro de um item nao ensina nome usuario nem anotacoes ao teclado`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithContentDescription("Nova senha").performClick()
        waitFor("Nome")

        for (label in listOf("Nome", "Usuário ou login", "Anotações")) {
            val field = rule.onNodeWithText(label).performScrollTo()
            assertEquals(false, learns(imeOptionsOf(field)), "campo $label")
        }
    }
}

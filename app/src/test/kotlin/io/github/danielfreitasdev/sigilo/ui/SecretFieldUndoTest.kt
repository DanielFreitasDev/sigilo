package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.ui.components.SecretField
import io.github.danielfreitasdev.sigilo.ui.components.secretChars
import io.github.danielfreitasdev.sigilo.ui.components.wipe
import io.github.danielfreitasdev.sigilo.ui.onboarding.OnboardingStep
import io.github.danielfreitasdev.sigilo.ui.onboarding.OnboardingViewModel
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import io.github.danielfreitasdev.sigilo.ui.unlock.UnlockViewModel
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * Campos de texto do Compose guardam um histórico de "desfazer", e apagar o texto é só mais uma
 * edição nesse histórico. Num campo de senha isso deixava a senha mestra digitada a um Ctrl+Z de
 * distância (teclado físico, por cabo ou Bluetooth), mesmo depois de o app limpá-la.
 *
 * O Robolectric não entrega o atalho ao campo (o Ctrl+Z vira a letra "z"), então estes testes
 * conferem a causa: nenhum campo de senha pode ter o que desfazer. O atalho de verdade é conferido
 * no emulador (veja `docs/learning/gotcha-desfazer-devolve-a-senha.md`).
 */
@OptIn(ExperimentalFoundationApi::class)
class SecretFieldUndoTest : ScreenTestBase() {
    private fun TextFieldState.hasNothingToUndo() = !undoState.canUndo && !undoState.canRedo

    private fun lock() = runBlocking { container.vault.lock() }

    @Test
    fun `o campo de texto do Compose sozinho deixa desfazer a limpeza`() {
        // Controle: é este o comportamento da plataforma que o app precisa neutralizar. Se uma
        // versão futura do Compose mudar isso, este teste avisa que a proteção pode ser revista.
        val state = TextFieldState()
        state.setTextAndPlaceCursorAtEnd(master)
        state.clearText()

        assertTrue(state.undoState.canUndo)
        state.undoState.undo()
        assertEquals(master, state.text.toString())
    }

    @Test
    fun `limpar um campo de senha apaga tambem o historico de desfazer`() {
        val state = TextFieldState()
        state.setTextAndPlaceCursorAtEnd(master)

        state.wipe()

        assertEquals("", state.text.toString())
        assertTrue(state.hasNothingToUndo())
    }

    @Test
    fun `os caracteres digitados saem iguais sem passar por uma String`() {
        val state = TextFieldState()
        state.setTextAndPlaceCursorAtEnd("Sênha-ção#1")

        assertContentEquals("Sênha-ção#1".toCharArray(), state.secretChars())
    }

    @Test
    fun `campo de senha na tela nao guarda o que foi digitado nem o que foi apagado`() {
        val state = TextFieldState()
        rule.setContent { SigiloTheme { SecretField(state, "Senha") } }

        rule.onNodeWithText("Senha").performTextInput(master)
        rule.waitForIdle()
        assertTrue(state.hasNothingToUndo())

        rule.onNodeWithText("Senha").performTextClearance()
        rule.waitForIdle()
        assertEquals("", state.text.toString())
        assertTrue(state.hasNothingToUndo())
    }

    @Test
    fun `depois de abrir o cofre a senha mestra nao fica no campo nem no desfazer`() {
        openVaultWith(EntryDetails("Banco") to "Senha-do-banco#1")
        lock()
        val viewModel =
            UnlockViewModel(container.vault, container.settings, container.biometrics, container.notices, container.monotonicClock)
        viewModel.password.setTextAndPlaceCursorAtEnd(master)

        viewModel.unlockWithPassword()
        awaitUntil(what = "o cofre abrir") { container.vault.state.value is VaultState.Unlocked && !viewModel.busy }

        assertEquals("", viewModel.password.text.toString())
        assertTrue(viewModel.password.hasNothingToUndo())
    }

    @Test
    fun `depois de uma senha errada a tentativa nao fica no campo nem no desfazer`() {
        openVaultWith()
        lock()
        val viewModel =
            UnlockViewModel(container.vault, container.settings, container.biometrics, container.notices, container.monotonicClock)
        viewModel.password.setTextAndPlaceCursorAtEnd("quase-a-senha-certa-41")

        viewModel.unlockWithPassword()
        awaitUntil(what = "a senha ser recusada") { viewModel.error != null && !viewModel.busy }

        assertIs<VaultState.Locked>(container.vault.state.value)
        assertEquals("", viewModel.password.text.toString())
        assertTrue(viewModel.password.hasNothingToUndo())
    }

    @Test
    fun `sair do passo de criar o cofre apaga as senhas digitadas e o desfazer delas`() {
        val viewModel = OnboardingViewModel(container.vault, container.settings, container.biometrics, container.strength)
        viewModel.goTo(OnboardingStep.CREATE)
        viewModel.password.setTextAndPlaceCursorAtEnd(master)
        viewModel.confirmation.setTextAndPlaceCursorAtEnd(master)

        viewModel.goTo(OnboardingStep.WELCOME)

        assertEquals("", viewModel.password.text.toString())
        assertTrue(viewModel.password.hasNothingToUndo())
        assertTrue(viewModel.confirmation.hasNothingToUndo())
    }

    @Test
    fun `pela tela a senha mestra usada para abrir o cofre nao volta ao campo depois de trancar`() {
        openVaultWith(EntryDetails("Banco") to "Senha-do-banco#1")
        lock()
        launch()
        waitFor("Desbloquear")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Desbloquear").performClick()
        waitFor("Banco")

        lock()
        waitFor("Desbloquear")

        // Campo vazio e botão sem efeito: não sobrou nada digitado para reenviar.
        rule.onNodeWithText("Desbloquear").performClick()
        rule.waitForIdle()
        assertIs<VaultState.Locked>(container.vault.state.value)
        assertFalse(isShown("Senha incorreta", substring = true))
    }

    @Test
    fun `voltar da criacao do cofre e entrar de novo comeca com os campos de senha vazios`() {
        launch()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")

        assertFalse(isShown("Excelente"))
    }
}

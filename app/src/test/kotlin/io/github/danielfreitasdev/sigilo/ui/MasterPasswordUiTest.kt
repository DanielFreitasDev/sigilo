package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.UnlockResult
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

/** Troca da senha mestra pela tela dos Ajustes, com o cofre e a criptografia de verdade. */
class MasterPasswordUiTest : ScreenTestBase() {
    private val newMaster = "tartaruga-janela-quartzo-77"

    /** O botão de baixo (o título da tela tem o mesmo texto, mas não é clicável). */
    private val saveButton: SemanticsMatcher = hasText("Trocar senha mestra") and hasClickAction()

    private fun openMasterPasswordScreen() {
        launch()
        waitFor("Seu cofre", substring = true)
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Trocar senha mestra")
        rule.onNodeWithText("Trocar senha mestra").performScrollTo().performClick()
        waitFor("Nova senha mestra")
        waitUntilGone("Gera também uma chave nova para o cofre.")
    }

    private fun fill(current: String, new: String, confirmation: String = new) {
        rule.onNodeWithText("Senha mestra atual").performTextInput(current)
        rule.onNodeWithText("Nova senha mestra").performTextInput(new)
        rule.onNodeWithText("Confirmar senha mestra").performTextInput(confirmation)
        // A nota de força chega depois da digitação, de outra thread.
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }
    }

    private fun unlockWith(password: String): UnlockResult = runOnMainLooper {
        container.vault.lock()
        container.vault.unlock(password.toCharArray())
    }

    @Test
    fun `senha atual errada mostra o aviso e ele some ao corrigir`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openMasterPasswordScreen()
        fill(current = "senha errada", new = newMaster)

        rule.onNode(saveButton).performClick()

        waitFor("Senha mestra atual incorreta.")
        rule.onNodeWithText("Senha mestra atual").performTextReplacement(master)
        waitUntilGone("Senha mestra atual incorreta.")
    }

    @Test
    fun `senha atual errada nao troca a senha mestra`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openMasterPasswordScreen()
        fill(current = "senha errada", new = newMaster)

        rule.onNode(saveButton).performClick()
        waitFor("Senha mestra atual incorreta.")

        assertIs<UnlockResult.WrongPassword>(unlockWith(newMaster))
        assertIs<UnlockResult.Success>(unlockWith(master))
    }

    @Test
    fun `nova senha igual a atual avisa e nao deixa salvar`() {
        openVaultWith()
        openMasterPasswordScreen()

        fill(current = master, new = master)

        waitFor("A nova senha mestra é igual à atual.")
        rule.onNode(saveButton).assertIsNotEnabled()
    }

    @Test
    fun `nova senha fraca nao deixa salvar`() {
        openVaultWith()
        openMasterPasswordScreen()
        rule.onNodeWithText("Senha mestra atual").performTextInput(master)
        rule.onNodeWithText("Nova senha mestra").performTextInput("daniel1234")
        rule.onNodeWithText("Confirmar senha mestra").performTextInput("daniel1234")
        waitFor("Muito fraca")

        rule.onNode(saveButton).assertIsNotEnabled()
    }

    @Test
    fun `nova senha forte mas com menos de quinze caracteres nao deixa salvar`() {
        val strongButShort = "kX9#mQ2\$vL7!pR"
        openVaultWith()
        openMasterPasswordScreen()

        fill(current = master, new = strongButShort)
        waitFor("Excelente")

        rule.onNode(saveButton).assertIsNotEnabled()
    }

    @Test
    fun `confirmacao diferente nao deixa salvar`() {
        openVaultWith()
        openMasterPasswordScreen()

        fill(current = master, new = newMaster, confirmation = "$newMaster-x")

        waitFor("As senhas não conferem.")
        rule.onNode(saveButton).assertIsNotEnabled()
    }

    @Test
    fun `com tudo certo o botao de trocar fica habilitado`() {
        openVaultWith()
        openMasterPasswordScreen()

        fill(current = master, new = newMaster)

        rule.onNode(saveButton).assertIsEnabled()
    }

    @Test
    fun `trocar a senha mestra faz a antiga parar de abrir e a nova abrir`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openMasterPasswordScreen()
        fill(current = master, new = newMaster)

        rule.onNode(saveButton).performClick()

        waitFor("Senha mestra trocada.")
        assertIs<UnlockResult.WrongPassword>(unlockWith(master))
        assertIs<UnlockResult.Success>(unlockWith(newMaster))
        assertEquals("Primeira#1", entries().single().password)
    }

    @Test
    fun `com biometria ativa a troca pede a digital de novo e guarda a chave nova`() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        openVaultWith()
        val oldKey = runOnMainLooper {
            val key = checkNotNull(container.vault.copyOfVaultKey())
            biometrics.enroll(android.app.Activity(), key)
            key
        }
        assertEquals(1, biometrics.prompts)
        openMasterPasswordScreen()
        fill(current = master, new = newMaster)

        rule.onNode(saveButton).performClick()

        waitFor("Senha mestra trocada.")
        assertEquals(2, biometrics.prompts)
        val stored = assertNotNull(biometrics.storedKey)
        val currentKey = checkNotNull(runOnMainLooper { container.vault.copyOfVaultKey() })
        assertContentEquals(currentKey, stored)
        assertTrue(!oldKey.contentEquals(stored), "a chave do cofre devia ter mudado")
        assertTrue(runOnMainLooper { container.settings.current().biometricEnabled })
    }

    @Test
    fun `se a digital for recusada na troca a biometria fica desligada e o aviso diz isso`() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        openVaultWith()
        runOnMainLooper { biometrics.enroll(android.app.Activity(), checkNotNull(container.vault.copyOfVaultKey())) }
        openMasterPasswordScreen()
        fill(current = master, new = newMaster)
        biometrics.fingerAccepted = false

        rule.onNode(saveButton).performClick()

        waitFor("Senha mestra trocada. Reative a biometria nos Ajustes.")
        assertTrue(!runOnMainLooper { container.settings.current().biometricEnabled })
        assertIs<UnlockResult.Success>(unlockWith(newMaster))
    }

    @Test
    fun `sem biometria ativa a troca nao pede a digital`() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        openVaultWith()
        openMasterPasswordScreen()
        fill(current = master, new = newMaster)

        rule.onNode(saveButton).performClick()

        waitFor("Senha mestra trocada.")
        assertEquals(0, biometrics.prompts)
    }
}

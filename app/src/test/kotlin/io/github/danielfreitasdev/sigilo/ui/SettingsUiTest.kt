package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * Ajustes que não são de backup: o tema escolhido é gravado nas preferências, e os ajustes que
 * abrem uma porta para depois (biometria, capturas de tela) só mudam com a senha mestra.
 */
class SettingsUiTest : ScreenTestBase() {
    private fun openSettings() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
    }

    private fun savedTheme(): ThemeMode = runBlocking { container.settings.current().themeMode }

    @Test
    fun `o tema comeca em sistema`() {
        openSettings()

        assertEquals(ThemeMode.SYSTEM, savedTheme())
    }

    @Test
    fun `escolher claro grava o tema claro nas preferencias`() {
        openSettings()

        rule.onNodeWithText("Claro").performClick()

        rule.waitUntil(15_000) { savedTheme() == ThemeMode.LIGHT }
    }

    @Test
    fun `escolher escuro grava o tema escuro nas preferencias`() {
        openSettings()

        rule.onNodeWithText("Escuro").performClick()

        rule.waitUntil(15_000) { savedTheme() == ThemeMode.DARK }
    }

    @Test
    fun `voltar para sistema grava o tema do sistema`() {
        openSettings()
        rule.onNodeWithText("Escuro").performClick()
        rule.waitUntil(15_000) { savedTheme() == ThemeMode.DARK }

        rule.onNodeWithText("Sistema").performClick()

        rule.waitUntil(15_000) { savedTheme() == ThemeMode.SYSTEM }
    }

    // As conferências abaixo esperam com `awaitUntil`: a confirmação da senha roda no ViewModel, que
    // depende do relógio simulado do Android, e o `waitUntil` da regra de teste não o adianta.
    private val settings get() = runBlocking { container.settings.current() }

    private fun confirmWith(password: String) {
        waitFor("Confirme a senha mestra")
        // Depois de uma tentativa, o campo fica desabilitado até a conferência da senha terminar. O
        // contador de tentativas é gravado antes disso, então não serve de sinal para digitar de novo.
        awaitUntil(what = "o campo da senha aceitar texto") {
            rule.onAllNodes(hasText("Senha mestra") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Senha mestra").performTextInput(password)
        rule.onNodeWithText("Confirmar").performClick()
    }

    private fun openSettingsWithBiometricsAvailable() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        openSettings()
    }

    @Test
    fun `o dialogo de confirmacao rola quando o conteudo nao cabe`() {
        // Com a fonte do sistema em 200% e o teclado aberto, o texto e o campo passam da altura que
        // sobra. Sem rolagem, os botões do diálogo ficavam atrás do teclado (visto no emulador).
        runBlocking { container.settings.setBlockScreenshots(true) }
        openVaultWith()
        launch(fontScale = 2f)
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")

        val scrollable = rule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("Senha mestra"))).fetchSemanticsNodes()

        assertTrue(scrollable.isNotEmpty(), "o conteúdo do diálogo não rola")
        rule.onNodeWithText("Senha mestra").performScrollTo().performTextInput(master)
        rule.onNodeWithText("Confirmar").performClick()
        awaitUntil(what = "as capturas serem liberadas") { !settings.blockScreenshots }
    }

    @Test
    fun `ativar a biometria pede a senha mestra antes de pedir a digital`() {
        openSettingsWithBiometricsAvailable()

        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()

        waitFor("Confirme a senha mestra")
        assertTrue(isShown("qualquer digital cadastrada neste aparelho abre o cofre", substring = true))
        assertEquals(0, biometrics.prompts)
        assertFalse(settings.biometricEnabled)
    }

    @Test
    fun `com a senha mestra certa a biometria e ativada e guarda a chave do cofre`() {
        openSettingsWithBiometricsAvailable()
        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()

        confirmWith(master)

        awaitUntil { settings.biometricEnabled }
        assertEquals(1, biometrics.prompts)
        assertContentEquals(runBlocking { container.vault.copyOfVaultKey() }, biometrics.storedKey)
        waitUntilGone("Confirme a senha mestra")
    }

    @Test
    fun `com a senha mestra errada a biometria nao e ativada e o erro aparece`() {
        openSettingsWithBiometricsAvailable()
        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()

        confirmWith("nao-e-a-senha-mestra-00")

        waitFor("Senha mestra incorreta.")
        assertEquals(0, biometrics.prompts)
        assertNull(biometrics.storedKey)
        assertFalse(settings.biometricEnabled)
        assertEquals(1, settings.failedUnlockAttempts)
    }

    @Test
    fun `cancelar a confirmacao deixa a biometria desligada`() {
        openSettingsWithBiometricsAvailable()
        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")

        rule.onNodeWithText("Cancelar").performClick()

        waitUntilGone("Confirme a senha mestra")
        assertEquals(0, biometrics.prompts)
        assertFalse(settings.biometricEnabled)
    }

    @Test
    fun `desativar a biometria nao pede senha e apaga a chave guardada`() {
        openSettingsWithBiometricsAvailable()
        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()
        confirmWith(master)
        awaitUntil { settings.biometricEnabled }
        waitUntilGone("Confirme a senha mestra")

        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()

        awaitUntil { !settings.biometricEnabled }
        assertNull(biometrics.storedKey)
        assertFalse(isShown("Confirme a senha mestra"))
    }

    @Test
    fun `cinco senhas erradas na confirmacao trancam o cofre e impoem a espera`() {
        openSettingsWithBiometricsAvailable()
        rule.onNodeWithText("Desbloqueio por biometria").performScrollTo().performClick()

        repeat(5) { attempt ->
            confirmWith("palpite-errado-numero-$attempt")
            awaitUntil(what = "a tentativa ${attempt + 1} ser contada") { settings.failedUnlockAttempts == attempt + 1 }
        }

        awaitUntil { container.vault.state.value is VaultState.Locked }
        waitFor("Desbloquear")
        assertEquals(30_000, settings.blockRemainingMillis(monotonic.elapsed, monotonic.boot))
        assertEquals(0, biometrics.prompts)
        assertFalse(settings.biometricEnabled)
    }

    @Test
    fun `liberar capturas de tela pede a senha mestra e so libera com a senha certa`() {
        runBlocking { container.settings.setBlockScreenshots(true) }
        openSettings()

        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        assertTrue(settings.blockScreenshots)
        confirmWith("nao-e-a-senha-mestra-00")
        waitFor("Senha mestra incorreta.")
        assertTrue(settings.blockScreenshots)

        confirmWith(master)

        awaitUntil { !settings.blockScreenshots }
        assertEquals(0, settings.failedUnlockAttempts)
    }

    @Test
    fun `voltar a bloquear as capturas de tela nao pede senha`() {
        runBlocking { container.settings.setBlockScreenshots(false) }
        openSettings()

        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()

        awaitUntil { settings.blockScreenshots }
        assertFalse(isShown("Confirme a senha mestra"))
        assertIs<VaultState.Unlocked>(container.vault.state.value)
    }
}

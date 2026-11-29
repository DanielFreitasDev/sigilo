package io.github.danielfreitasdev.sigilo.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Ajustes que não são de backup: o tema escolhido é gravado nas preferências. */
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
}

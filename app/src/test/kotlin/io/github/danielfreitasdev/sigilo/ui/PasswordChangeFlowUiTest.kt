package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.components.REVEAL_MILLIS
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.shadows.ShadowBuild

private const val SAMSUNG_HISTORY_WARNING = "o histórico do teclado Samsung continua guardando o que foi copiado"

/**
 * Pedido do dono (o problema do GLPI): trocar a senha a cada dois meses, sem nunca repetir uma já
 * usada, e para trocar é preciso lembrar a atual. Aqui o app, pela tela, mostra a senha atual na
 * troca, avisa o reuso e ajuda com a validade.
 */
class PasswordChangeFlowUiTest : ScreenTestBase() {
    private fun clipboardText(): String? =
        ApplicationProvider.getApplicationContext<Application>().getSystemService(ClipboardManager::class.java)
            .primaryClip?.getItemAt(0)?.text?.toString()

    private fun openItem(title: String) {
        launch()
        waitFor(title)
        rule.onNodeWithText(title).performClick()
        waitFor("Histórico", substring = true)
    }

    private fun openChangePassword(title: String = "GLPI") {
        openItem(title)
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
    }

    /** Um item "GLPI" com a senha "Segunda#2" e "Primeira#1" já no histórico. */
    private fun vaultWithHistory() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
    }

    // --- a senha atual à mão na troca ---

    @Test
    fun `a troca de senha mostra a senha atual oculta e Mostrar a revela`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        assertTrue(!isShown("Primeira#1"), "a senha atual não pode estar à vista antes de o dono pedir")
        rule.onNodeWithContentDescription("Senha oculta").assertExists()

        // O primeiro "Mostrar" é o da senha atual; o segundo é o do campo da senha nova.
        rule.onAllNodesWithContentDescription("Mostrar")[0].performClick()

        waitFor("Primeira#1")
        rule.onNodeWithContentDescription("Ocultar").performClick()
        waitUntilGone("Primeira#1")
    }

    @Test
    fun `Copiar senha atual poe a senha atual na area de transferencia`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithContentDescription("Copiar senha atual").performClick()

        awaitUntil(what = "a senha atual ir para a área de transferência") { clipboardText() == "Primeira#1" }
        waitFor("Copiado: Senha atual.", substring = true)
        // Copiar a senha atual não troca nada.
        assertEquals("Primeira#1", entries().single().password)
        assertEquals(emptyList(), entries().single().history)
    }

    // --- o histórico de cópias da Samsung, que a limpeza não alcança ---

    @Test
    fun `em aparelho Samsung o aviso de copia diz que o historico do teclado guarda a copia`() {
        ShadowBuild.setManufacturer("samsung")
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithContentDescription("Copiar senha atual").performClick()

        waitFor("Copiado: Senha atual.", substring = true)
        assertTrue(isShown(SAMSUNG_HISTORY_WARNING, substring = true), "prometer só a limpeza seria mentir: a Samsung guarda a cópia")
    }

    @Test
    fun `fora da Samsung o aviso de copia nao fala do historico do teclado`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithContentDescription("Copiar senha atual").performClick()

        waitFor("Copiado: Senha atual.", substring = true)
        assertTrue(!isShown(SAMSUNG_HISTORY_WARNING, substring = true), "o alerta só vale onde o histórico existe")
    }

    @Test
    fun `em aparelho Samsung salvar e copiar a senha nova tambem avisa do historico do teclado`() {
        ShadowBuild.setManufacturer("samsung")
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithText("Nova senha").performTextInput("Segunda#Senha-2")
        rule.onNodeWithText("Salvar e copiar").performClick()

        waitFor("Senha nova salva e copiada", substring = true)
        assertTrue(isShown(SAMSUNG_HISTORY_WARNING, substring = true), "a senha nova também foi para o histórico da Samsung")
    }

    // --- reuso ---

    @Test
    fun `senha nova igual a atual mostra o aviso e nao deixa salvar`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1")

        waitFor("É igual à senha atual.")
        rule.onNodeWithText("Salvar e copiar").assertIsNotEnabled()
        rule.onNodeWithText("Salvar e copiar").performClick()
        rule.waitForIdle()
        assertEquals("Primeira#1", entries().single().password)
        assertEquals(emptyList(), entries().single().history)
        assertTrue(!isShown("Senha já usada"), "igual à atual não é o caso de confirmar: é recusado")
    }

    @Test
    fun `senha nova do historico avisa e Salvar mesmo assim salva e guarda a anterior no historico`() {
        vaultWithHistory()
        openChangePassword()

        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1")
        waitFor("Você já usou essa senha neste item", substring = true)
        rule.onNodeWithText("Salvar e copiar").performClick()
        waitFor("Senha já usada")
        waitFor("Salvar mesmo assim")
        // Nada foi gravado antes de o dono confirmar.
        assertEquals("Segunda#2", entries().single().password)
        rule.onNodeWithText("Salvar mesmo assim").performClick()

        waitFor("Histórico (2 senhas anteriores)")
        val entry = entries().single()
        assertEquals("Primeira#1", entry.password)
        // A mais recente primeiro: a que acabou de sair e, depois, a que já estava no histórico.
        assertEquals(listOf("Segunda#2", "Primeira#1"), entry.history.map { it.password })
        awaitUntil(what = "a senha nova ir para a área de transferência") { clipboardText() == "Primeira#1" }
    }

    @Test
    fun `Cancelar no aviso de senha ja usada nao salva nada`() {
        vaultWithHistory()
        openChangePassword()
        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1")
        waitFor("Você já usou essa senha neste item", substring = true)
        rule.onNodeWithText("Salvar e copiar").performClick()
        waitFor("Senha já usada")

        rule.onNodeWithText("Cancelar").performClick()

        waitUntilGone("Senha já usada")
        rule.waitForIdle()
        assertEquals("Segunda#2", entries().single().password)
        assertEquals(listOf("Primeira#1"), entries().single().history.map { it.password })
    }

    // --- validade ---

    @Test
    fun `item perto do vencimento aparece como vence em breve na lista e no detalhe e a troca reinicia o prazo`() {
        openVaultWith(
            EntryDetails("GLPI", rotationDays = 60) to "Primeira#1",
            EntryDetails("Banco") to "Senha#2"
        )
        clock.advanceDays(55)
        launch()

        // Lista: o item entra em "Precisam de atenção" com a etiqueta âmbar, e o resumo conta uma senha vencendo.
        waitFor("Precisam de atenção")
        waitFor("vence em 5 dias")
        waitFor("vencendo")

        // Detalhe: o cartão de validade repete o prazo e a data limite.
        rule.onNodeWithText("GLPI").performClick()
        waitFor("Vence em 5 dias")
        waitFor("Troca a cada 60 dias", substring = true)

        // Trocar a senha reinicia a contagem dos 60 dias.
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
        rule.onNodeWithText("Nova senha").performTextInput("Segunda#Senha-2")
        rule.onNodeWithText("Salvar e copiar").performClick()
        waitFor("Histórico (1 senha anterior)")
        waitFor("Vence em 60 dias")
        assertEquals(60, entries().first { it.title == "GLPI" }.rotationDays)
    }

    @Test
    fun `com oito dias de folga o item ainda nao aparece como vence em breve`() {
        openVaultWith(EntryDetails("GLPI", rotationDays = 60) to "Primeira#1")
        clock.advanceDays(52)
        launch()

        waitFor("8 dias")
        assertTrue(!isShown("Precisam de atenção"), "8 dias de folga ainda não pedem atenção")
        assertTrue(!isShown("vence em", substring = true))
    }

    @Test
    fun `a sete dias do vencimento o item passa a aparecer como vence em breve`() {
        openVaultWith(EntryDetails("GLPI", rotationDays = 60) to "Primeira#1")
        clock.advanceDays(53)
        launch()

        waitFor("vence em 7 dias")
        waitFor("Precisam de atenção")
    }

    @Test
    fun `a senha copiada na troca e a que ficou gravada mesmo com metade de um emoji`() {
        // Metade de um emoji não tem como ser gravada: o cofre a troca por um caractere de
        // substituição. O que vai para a área de transferência tem de ser o que ficou no cofre, ou o
        // dono colaria no sistema uma senha diferente da guardada.
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()

        rule.onNodeWithText("Nova senha").performTextInput("Outra#2\uD83D")
        rule.onNodeWithText("Salvar e copiar").performClick()

        awaitUntil(what = "a troca ser gravada") { entries().single().password != "Primeira#1" }
        val stored = entries().single().password
        assertEquals("Outra#2\uFFFD", stored)
        awaitUntil(what = "a senha gravada ir para a área de transferência") { clipboardText() == stored }
    }

    @Test
    fun `a senha atual revelada na troca volta a se ocultar sozinha`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        openChangePassword()
        rule.onAllNodesWithContentDescription("Mostrar")[0].performClick()
        waitFor("Primeira#1")

        rule.mainClock.advanceTimeBy(REVEAL_MILLIS + 1_000)

        waitUntilGone("Primeira#1")
        rule.onNodeWithContentDescription("Senha oculta").assertExists()
    }

    @Test
    fun `digitar de novo a senha atual e barrado mesmo com metade de um emoji`() {
        // O cofre guarda a senha com o caractere de substituição no lugar da metade de emoji. O aviso
        // de "igual à atual" tem de comparar o texto como ele seria gravado.
        openVaultWith(EntryDetails("GLPI") to "Primeira#1\uD83D")
        assertEquals("Primeira#1\uFFFD", entries().single().password)
        openChangePassword()

        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1\uD83D")
        rule.waitForIdle()

        rule.onNodeWithText("Salvar e copiar").assertIsNotEnabled()
        assertEquals(0, entries().single().history.size)
    }
}

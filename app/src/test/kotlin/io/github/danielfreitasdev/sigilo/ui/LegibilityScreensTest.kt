package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import java.io.ByteArrayInputStream
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Cada tela principal, renderizada de verdade e medida na imagem (veja [LegibilityTestBase]).
 * As duas classes concretas rodam as mesmas telas no tema escuro e no claro.
 */
abstract class LegibilityScreens(theme: ThemeMode) : LegibilityTestBase(theme) {
    private fun openItems() {
        openVaultWith(
            EntryDetails("Banco", username = "maria@exemplo.com", rotationDays = 30) to "Senha#1",
            EntryDetails("GLPI do trabalho", username = "maria.silva", rotationDays = 40) to "Outra#Senha-2",
            EntryDetails("E-mail pessoal", username = "maria@exemplo.com") to "Mais#Uma-3"
        )
        clock.advanceDays(31)
    }

    private fun openDetail() {
        openVaultWith(
            EntryDetails(
                "GLPI do trabalho",
                username = "maria.silva",
                url = "glpi.empresa.com.br",
                notes = "Troca todo mês",
                rotationDays = 60
            ) to
                "Primeira#1"
        )
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
        launchThemed()
        waitFor("GLPI do trabalho")
        rule.onNodeWithText("GLPI do trabalho").performClick()
        waitFor("Histórico (1 senha anterior)")
    }

    private fun incoming(bytes: ByteArray) {
        val uri = Uri.parse("content://provedor.teste/document/vindo-de-fora.sgl")
        shadowOf(
            ApplicationProvider.getApplicationContext<Application>().contentResolver
        ).registerInputStream(uri, ByteArrayInputStream(bytes))
        container.incomingBackup.value = uri
    }

    @Test
    fun `tela de boas-vindas e legivel`() {
        launchThemed()
        waitFor("Criar meu cofre")

        assertLegible("boas-vindas")
    }

    @Test
    fun `tela de criar o cofre e legivel`() {
        launchThemed()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")
        rule.onNodeWithText("Senha mestra").performTextInput("daniel1234")
        waitFor("Muito fraca")

        assertLegible("criar o cofre")
    }

    @Test
    fun `tela de restaurar um backup e legivel`() {
        launchThemed()
        waitFor("Criar meu cofre")
        incoming(otherDeviceBackup())
        waitFor("Restaurar backup")

        assertLegible("restaurar backup")
    }

    @Test
    fun `tela de desbloqueio e legivel`() {
        openVaultWith()
        runOnMainLooper { container.vault.lock() }
        launchThemed()
        waitFor("Desbloquear")

        assertLegible("desbloqueio")
    }

    @Test
    fun `tela de desbloqueio com erro e legivel`() {
        openVaultWith()
        runOnMainLooper { container.vault.lock() }
        launchThemed()
        waitFor("Desbloquear")
        rule.onNodeWithText("Senha mestra").performTextInput("senha errada")
        rule.onNodeWithText("Desbloquear").performClick()
        waitFor("Senha incorreta.", substring = true)

        assertLegible("desbloqueio com erro")
    }

    @Test
    fun `cofre vazio e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")

        assertLegible("cofre vazio")
    }

    @Test
    fun `cofre com itens e legivel`() {
        openItems()
        launchThemed()
        waitFor("Precisam de atenção")
        waitFor("Você ainda não tem backup", substring = true)

        assertLegible("cofre com itens", minimumTexts = 10)
    }

    @Test
    fun `cofre com o aviso de backup falhando e legivel`() {
        openItems()
        documents.failsWrites = true
        runOnMainLooper {
            container.settings.enableAutoBackup("content://provedor.teste/document/auto.sgl", "auto.sgl", "abc", 1L)
            container.settings.recordAutoBackupFailure()
        }
        launchThemed()
        waitFor("O backup automático não está conseguindo gravar", substring = true)

        assertLegible("cofre com backup falhando", minimumTexts = 10)
    }

    @Test
    fun `detalhe do item e legivel`() {
        openDetail()

        assertLegible("detalhe do item", minimumTexts = 8)
    }

    @Test
    fun `dialogo de confirmacao de apagar e legivel`() {
        openDetail()
        rule.onNodeWithContentDescription("Apagar").performClick()
        waitFor("Apagar “GLPI do trabalho”?")

        assertLegible("diálogo de apagar", minimumTexts = 3)
    }

    @Test
    fun `cadastro de item e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Senha").performTextInput("abc")
        waitFor("Muito fraca")

        assertLegible("cadastro", minimumTexts = 8)
    }

    @Test
    fun `edicao de item e legivel`() {
        openDetail()
        rule.onNodeWithContentDescription("Editar").performClick()
        waitFor("Validade da senha")

        assertLegible("edição", minimumTexts = 6)
    }

    @Test
    fun `folha de sugestoes de senha e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Gerar outras")
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }

        assertLegible("folha de sugestões", minimumTexts = 8)
    }

    @Test
    fun `troca de senha de um item e legivel`() {
        openDetail()
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1")
        waitFor("Você já usou essa senha neste item", substring = true)
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }

        assertLegible("troca de senha", minimumTexts = 8)
    }

    @Test
    fun `gerador aleatorio e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }

        assertLegible("gerador aleatório", minimumTexts = 8)
    }

    @Test
    fun `gerador com palavra e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        rule.onNodeWithText("Personalizada").performClick()
        waitFor("Digite uma palavra ou nome para receber sugestões.")

        assertLegible("gerador com palavra vazio", minimumTexts = 6)
    }

    @Test
    fun `gerador com palavras, alerta de senha fraca e opcoes abertas e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        // Pela ação da semântica: com as opções abertas a página fica comprida, e um toque nas
        // coordenadas de um controle rolado até a vista cairia na barra de navegação.
        for (label in listOf("Memorável", "Fácil", "Mais opções")) {
            rule.onNodeWithText(label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        }
        val alert = "Com estas opções saem senhas que quem conhece o método quebra em menos de um dia. " +
            "Aumente a dificuldade ou a quantidade de palavras."
        waitFor(alert)
        rule.waitUntil(15_000) { anyTextMatches(Regex("^\\d+ bits$")) }

        // Duas alturas da mesma página: as opções de estilo, e depois o alerta e as sugestões com os bits.
        rule.onNodeWithText("Posição dos números e símbolos").performScrollTo()
        assertLegible("gerador com palavras, opções", minimumTexts = 12)
        // Rola até a segunda sugestão: o alerta, que vem antes das sugestões, fica acima da barra do pé.
        rule.onAllNodes(hasText(" bits", substring = true))[1].performScrollTo()
        assertTrue(
            rule.onNodeWithText(alert).fetchSemanticsNode().boundsInRoot.bottom <
                rule.onNodeWithText("Cofre").fetchSemanticsNode().boundsInRoot.top - 200f
        )
        assertLegible("gerador com palavras, alerta", minimumTexts = 8)
    }

    @Test
    fun `ajustes e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")

        assertLegible("ajustes", minimumTexts = 8)
    }

    @Test
    fun `dialogo de confirmar a senha mestra e legivel`() {
        runOnMainLooper { container.settings.setBlockScreenshots(true) }
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
        rule.onNodeWithText("Bloquear capturas de tela").performScrollTo().performClick()
        waitFor("Confirme a senha mestra")
        rule.onNodeWithText("Senha mestra").performTextInput("nao-e-a-senha-mestra-00")
        rule.onNodeWithText("Confirmar").performClick()
        waitFor("Senha mestra incorreta.")

        assertLegible("confirmar a senha mestra", minimumTexts = 4)
    }

    @Test
    fun `troca da senha mestra e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Trocar senha mestra")
        rule.onNodeWithText("Trocar senha mestra").performScrollTo().performClick()
        waitFor("Nova senha mestra")
        rule.onNodeWithText("Senha mestra atual").performTextInput(master)
        rule.onNodeWithText("Nova senha mestra").performTextInput(master)
        waitFor("A nova senha mestra é igual à atual.")

        assertLegible("troca da senha mestra", minimumTexts = 4)
    }

    @Test
    fun `convite de biometria e legivel`() {
        openVaultWith()
        runOnMainLooper { container.settings.setBiometricOfferPending(true) }
        launchThemed()
        waitFor("Abrir com a digital?")

        assertLegible("convite de biometria", minimumTexts = 3)
    }

    // --- estados que antes ficavam de fora da medição ---

    private fun openSettings() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Ajustes").performClick()
        waitFor("Aparência")
    }

    /**
     * As linhas do fim dos Ajustes ficam abaixo da dobra e da navegação flutuante: aciona o clique pela
     * semântica, sem rolar. Rolar deixaria texto esmaecido na borda de cima, que a medição não mede.
     */
    private fun openSettingsRow(title: String) {
        rule.onNodeWithText(title).performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `dialogo de escolha do bloqueio automatico e legivel`() {
        openSettings()
        openSettingsRow("Bloqueio automático")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Bloqueio automático").fetchSemanticsNodes().size == 2 }

        assertLegible("diálogo do bloqueio automático", minimumTexts = 5)
    }

    @Test
    fun `dialogo de escolha da area de transferencia e legivel`() {
        openSettings()
        openSettingsRow("Limpar área de transferência")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Limpar área de transferência").fetchSemanticsNodes().size == 2 }

        assertLegible("diálogo da área de transferência", minimumTexts = 4)
    }

    @Test
    fun `dialogo sobre o Sigilo e legivel`() {
        openSettings()
        openSettingsRow("Sobre o Sigilo")
        waitFor("Cofre de senhas local e offline.", substring = true)

        assertLegible("diálogo sobre", minimumTexts = 3)
    }

    @Test
    fun `aviso em rodape e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")

        container.notices.value = AppNotice.BACKUP_SAVED
        waitFor("Backup salvo. Ele só abre com a senha mestra de hoje.")

        assertLegible("aviso em rodapé", minimumTexts = 4)
    }

    @Test
    fun `aviso de falha em rodape e legivel`() {
        openVaultWith()
        launchThemed()
        waitFor("Seu cofre está vazio")

        container.notices.value = AppNotice.STORAGE_FAILED
        waitFor("Não foi possível gravar no armazenamento do aparelho", substring = true)

        assertLegible("aviso de falha em rodapé", minimumTexts = 4)
    }

    @Test
    fun `detalhe com a senha atual e a do historico reveladas e legivel`() {
        openDetail()

        // Cada clique vira o primeiro "Mostrar" que sobra em "Ocultar": a atual primeiro, depois a do histórico.
        repeat(2) { rule.onAllNodesWithContentDescription("Mostrar")[0].performScrollTo().performClick() }
        waitFor("Primeira#1")
        waitFor("Segunda#2")

        assertLegible("detalhe com senhas reveladas", minimumTexts = 8)
    }
}

class LegibilityDarkTest : LegibilityScreens(ThemeMode.DARK)

class LegibilityLightTest : LegibilityScreens(ThemeMode.LIGHT)

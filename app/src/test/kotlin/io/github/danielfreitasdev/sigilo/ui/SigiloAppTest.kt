package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.content.ClipboardManager
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppContainer
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.security.BiometricAvailability
import io.github.danielfreitasdev.sigilo.testing.FakeBiometrics
import io.github.danielfreitasdev.sigilo.testing.FakeMonotonicClock
import io.github.danielfreitasdev.sigilo.testing.MutableClock
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Percorre o app pela interface, como um usuário, com o cofre e a criptografia de verdade por
 * baixo. Só a biometria é um dublê e o custo do Argon2id é reduzido para os testes serem rápidos.
 */
@RunWith(RobolectricTestRunner::class)
// Application "vazia": o SigiloApp real criaria um segundo AppContainer sobre os mesmos arquivos.
// Tela de celular atual: no padrão do Robolectric (320x470 dp) metade dos botões fica fora da vista.
@Config(application = Application::class, qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
class SigiloAppTest {
    @get:Rule
    val rule = createComposeRule()

    private val clock = MutableClock()
    private val biometrics = FakeBiometrics()
    private val monotonic = FakeMonotonicClock()
    private lateinit var container: AppContainer

    private val master = "cavalo-bateria-grampo-42"

    @Before
    fun setUp() {
        container = AppContainer(
            context = ApplicationProvider.getApplicationContext(),
            kdfParams = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1),
            biometrics = biometrics,
            monotonicClock = monotonic,
            clock = clock
        )
        biometrics.settings = container.settings
        runOnMainLooper { container.vault.initialize() }
    }

    @After
    fun tearDown() = container.close()

    private fun launch() = rule.setContent { SigiloTheme { SigiloRoot(container) } }

    private fun waitFor(text: String, substring: Boolean = false) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitUntilGone(text: String) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    /** Há na tela algum texto que case com [pattern]? Usado para senhas geradas, que mudam a cada vez. */
    private fun anyTextMatches(pattern: Regex): Boolean {
        val matcher = SemanticsMatcher("texto casa com $pattern") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { pattern.containsMatchIn(it.text) } == true
        }
        return rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun entries() = assertIs<VaultState.Unlocked>(container.vault.state.value).entries

    private fun createVaultThroughTheUi() {
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        waitFor("Excelente")
        rule.onNodeWithText("Confirmar senha mestra").performTextInput(master)
        rule.onNodeWithText("Entendi e vou guardar bem minha senha mestra").performScrollTo().performClick()
        rule.onNodeWithText("Criar cofre").performScrollTo().performClick()
        waitFor("Seu cofre está vazio")
    }

    private fun openVaultWith(vararg items: Pair<EntryDetails, String>) = runOnMainLooper {
        container.settings.setUsername("Daniel")
        container.vault.create(master.toCharArray())
        for ((details, password) in items) container.vault.addEntry(details, password)
    }

    @Test
    fun `primeiro acesso cria o cofre cifrado e abre vazio`() {
        launch()

        createVaultThroughTheUi()

        assertEquals(emptyList(), entries())
        assertEquals("Daniel", runOnMainLooper { container.settings.current().username })
        rule.onNodeWithText("Olá, Daniel").assertExists()
    }

    @Test
    fun `senha mestra fraca ou sem confirmar nao cria o cofre`() {
        launch()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")

        rule.onNodeWithText("Senha mestra").performTextInput("daniel1234")
        waitFor("Muito fraca")
        rule.onNodeWithText("Confirmar senha mestra").performTextInput("daniel1234")
        rule.onNodeWithText("Entendi e vou guardar bem minha senha mestra").performScrollTo().performClick()
        rule.onNodeWithText("Criar cofre").assertIsNotEnabled()

        rule.onNodeWithText("Senha mestra").performTextReplacement(master)
        waitFor("As senhas não conferem.")
        rule.onNodeWithText("Criar cofre").assertIsNotEnabled()
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `senha mestra forte mas com menos de quinze caracteres nao cria o cofre`() {
        // Aleatória e com nota máxima, mas curta para uma senha que protege sozinha um arquivo que
        // pode ser atacado fora do aparelho.
        val strongButShort = "kX9#mQ2\$vL7!pR"
        assertEquals(14, strongButShort.length)
        launch()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Usuário").performTextInput("Daniel")
        waitFor("Mínimo de 15 caracteres", substring = true)

        rule.onNodeWithText("Senha mestra").performTextInput(strongButShort)
        waitFor("Excelente")
        rule.onNodeWithText("Confirmar senha mestra").performTextInput(strongButShort)
        rule.onNodeWithText("Entendi e vou guardar bem minha senha mestra").performScrollTo().performClick()
        rule.onNodeWithText("Criar cofre").assertIsNotEnabled()

        // Um caractere a mais e a mesma senha passa.
        rule.onNodeWithText("Senha mestra").performTextReplacement(strongButShort + "4")
        rule.onNodeWithText("Confirmar senha mestra").performTextReplacement(strongButShort + "4")
        waitFor("Excelente")
        rule.onNodeWithText("Criar cofre").performScrollTo().performClick()
        waitFor("Seu cofre está vazio")
    }

    @Test
    fun `cofre criado com senha mestra de dez caracteres continua abrindo`() {
        // A regra antiga aceitava 10 caracteres. A regra nova vale para senhas novas, não para abrir.
        val oldRuleMaster = "Tr3s#Gatos"
        assertEquals(10, oldRuleMaster.length)
        runOnMainLooper {
            container.settings.setUsername("Daniel")
            container.vault.create(oldRuleMaster.toCharArray())
            container.vault.lock()
        }
        launch()
        waitFor("Desbloquear")

        rule.onNodeWithText("Senha mestra").performTextInput(oldRuleMaster)
        rule.onNodeWithText("Desbloquear").performClick()

        waitFor("Seu cofre está vazio")
    }

    @Test
    fun `cadastra um item e ao trocar a senha a anterior vai para o historico`() {
        launch()
        createVaultThroughTheUi()

        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("GLPI do trabalho")
        rule.onNodeWithText("Usuário ou login").performTextInput("maria.silva")
        rule.onNodeWithText("Senha").performTextInput("Primeira#Senha-1")
        rule.onNodeWithText("60 dias").performScrollTo().performClick()
        rule.onNodeWithText("Salvar").performClick()
        waitFor("Vence em 60 dias")

        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")
        rule.onNodeWithText("Nova senha").performTextInput("Segunda#Senha-2")
        rule.onNodeWithText("Salvar e copiar").performClick()
        waitFor("Histórico (1 senha anterior)")

        // A senha nova só vai para a área de transferência depois de salva.
        val clipboard = ApplicationProvider.getApplicationContext<Application>().getSystemService(ClipboardManager::class.java)
        rule.waitUntil(15_000) { clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "Segunda#Senha-2" }

        val entry = entries().single()
        assertEquals("GLPI do trabalho", entry.title)
        assertEquals("maria.silva", entry.username)
        assertEquals(60, entry.rotationDays)
        assertEquals("Segunda#Senha-2", entry.password)
        assertEquals(listOf("Primeira#Senha-1"), entry.history.map { it.password })
    }

    @Test
    fun `avisa quando a nova senha repete uma ja usada e recusa a que e igual a atual`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.changePassword(entries().single().id, "Segunda#2") }
        launch()
        waitFor("GLPI")
        rule.onNodeWithText("GLPI").performClick()
        waitFor("Histórico (1 senha anterior)")
        rule.onNodeWithText("Trocar senha").performScrollTo().performClick()
        waitFor("Salvar e copiar")

        rule.onNodeWithText("Nova senha").performTextInput("Primeira#1")
        waitFor("Você já usou essa senha neste item", substring = true)
        rule.onNodeWithText("Salvar e copiar").performClick()
        waitFor("Senha já usada")
        rule.onNodeWithText("Cancelar").performClick()

        rule.onNodeWithText("Nova senha").performTextReplacement("Segunda#2")
        waitFor("É igual à senha atual.")
        rule.onNodeWithText("Salvar e copiar").assertIsNotEnabled()
        assertEquals("Segunda#2", entries().single().password)
        assertEquals(1, entries().single().history.size)
    }

    @Test
    fun `senha mestra errada mostra erro e a certa abre o cofre`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        runOnMainLooper { container.vault.lock() }
        launch()
        waitFor("Desbloquear")

        rule.onNodeWithText("Senha mestra").performTextInput("senha errada")
        rule.onNodeWithText("Desbloquear").performClick()
        waitFor("Senha incorreta. Restam 3 tentativas antes de uma espera.")
        assertEquals(VaultState.Locked, container.vault.state.value)

        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Desbloquear").performClick()
        waitFor("Seu cofre")

        rule.onNodeWithText("GLPI").assertExists()
        // O contador é zerado logo depois de o cofre abrir; a tela troca antes disso terminar.
        rule.waitUntil(15_000) { runOnMainLooper { container.settings.current().failedUnlockAttempts } == 0 }
    }

    @Test
    fun `o quinto erro seguido bloqueia novas tentativas por um tempo`() {
        openVaultWith()
        runOnMainLooper {
            container.vault.lock()
            repeat(4) { container.settings.recordUnlockAttempt(monotonic.elapsed, monotonic.boot) }
        }
        launch()
        waitFor("Desbloquear")

        rule.onNodeWithText("Senha mestra").performTextInput("mais um palpite")
        rule.onNodeWithText("Desbloquear").performClick()

        waitFor("Muitas tentativas. Tente de novo em 0:30.")
        rule.onNodeWithText("Desbloquear").assertIsNotEnabled()
        assertEquals(VaultState.Locked, container.vault.state.value)
    }

    @Test
    fun `aceita a oferta de biometria e depois abre o cofre com a digital`() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        launch()
        createVaultThroughTheUi()

        waitFor("Abrir com a digital?")
        rule.onNodeWithText("Ativar biometria").performClick()
        rule.waitUntil(15_000) { runOnMainLooper { container.settings.current().biometricEnabled } }
        assertNotNull(biometrics.storedKey)
        waitUntilGone("Abrir com a digital?")

        runOnMainLooper { container.vault.lock() }
        // A tela de desbloqueio chama o leitor sozinha; o dublê "reconhece o dedo".
        waitFor("Seu cofre está vazio")
        assertIs<VaultState.Unlocked>(container.vault.state.value)
        assertEquals(2, biometrics.prompts)
    }

    @Test
    fun `digital recusada mantem o cofre trancado e a senha mestra continua valendo`() {
        biometrics.availability = BiometricAvailability.AVAILABLE
        openVaultWith()
        runOnMainLooper {
            biometrics.enroll(android.app.Activity(), checkNotNull(container.vault.copyOfVaultKey()))
            container.vault.lock()
        }
        biometrics.fingerAccepted = false
        launch()
        waitFor("Usar biometria")

        assertEquals(VaultState.Locked, container.vault.state.value)
        rule.onNodeWithText("Senha mestra").performTextInput(master)
        rule.onNodeWithText("Desbloquear").performClick()
        waitFor("Seu cofre está vazio")
    }

    @Test
    fun `lista destaca o que venceu e a busca filtra por nome`() {
        openVaultWith(
            EntryDetails("Banco", rotationDays = 30) to "Senha#1",
            EntryDetails("E-mail pessoal", username = "maria@exemplo.com") to "Senha#2"
        )
        clock.advanceDays(31)
        launch()

        waitFor("Precisam de atenção")
        rule.onNodeWithText("venceu há 1 dia").assertExists()
        rule.onNodeWithText("Todas as outras").assertExists()

        rule.onNode(hasSetTextAction()).performTextInput("mail")
        waitUntilGone("Banco")
        rule.onNodeWithText("E-mail pessoal").assertExists()

        rule.onNode(hasSetTextAction()).performTextReplacement("xyz")
        waitFor("Nada encontrado para “xyz”.")
    }

    @Test
    fun `gerador sugere senhas com trocadilhos em cima da palavra digitada`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        // Modo aleatório: já chega com sugestões medidas.
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }

        rule.onNodeWithText("Personalizada").performClick()
        waitFor("Digite uma palavra ou nome para receber sugestões.")
        rule.onNodeWithText("Palavras ou nomes").performTextInput("Daniel")
        // O gerador espera o usuário parar de digitar; adianta o relógio do Android simulado.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

        rule.waitUntil(15_000) { anyTextMatches(Regex("[dD][aA@4][nN][iI!1][eE3][lL1]")) }
        assertTrue(anyTextMatches(Regex("[dD][aA@4][nN][iI!1][eE3][lL1]")))
    }

    @Test
    fun `trancar pelo botao esconde o cofre atras da tela de desbloqueio`() {
        openVaultWith(EntryDetails("GLPI") to "Primeira#1")
        launch()
        waitFor("GLPI")

        rule.onNodeWithContentDescription("Trancar cofre").performClick()

        waitFor("Desbloquear")
        waitUntilGone("GLPI")
        assertEquals(VaultState.Locked, container.vault.state.value)
    }
}

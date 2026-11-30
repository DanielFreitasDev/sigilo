package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppContainer
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.vault.VaultRepository
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import io.github.danielfreitasdev.sigilo.core.vault.VaultStorage
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.testing.FakeBiometrics
import io.github.danielfreitasdev.sigilo.testing.FakeDocuments
import io.github.danielfreitasdev.sigilo.testing.FakeMonotonicClock
import io.github.danielfreitasdev.sigilo.testing.MutableClock
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import java.time.Duration
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Base dos testes de tela: o app inteiro por baixo (cofre e criptografia de verdade, Argon2id com
 * custo mínimo), com a biometria e o provedor de documentos do backup trocados por dublês.
 *
 * Application "vazia": o SigiloApp real criaria um segundo AppContainer sobre os mesmos arquivos.
 * Tela de celular atual: no padrão do Robolectric (320x470 dp) metade dos botões fica fora da vista.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
abstract class ScreenTestBase {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    protected val clock = MutableClock()
    protected val biometrics = FakeBiometrics()
    protected val monotonic = FakeMonotonicClock()
    protected val documents = FakeDocuments()
    protected lateinit var container: AppContainer

    protected val master = "cavalo-bateria-grampo-42"
    protected val fastKdf = KdfParams(memoryKiB = KdfParams.MIN_MEMORY_KIB, iterations = 1, parallelism = 1)

    @Before
    fun setUpContainer() {
        container = AppContainer(
            context = ApplicationProvider.getApplicationContext(),
            kdfParams = fastKdf,
            biometrics = biometrics,
            monotonicClock = monotonic,
            clock = clock,
            backupDocuments = documents
        )
        biometrics.settings = container.settings
        runOnMainLooper {
            container.vault.initialize()
            // O `BackupManager` começa a ler as preferências, a partir da thread principal, assim que
            // é criado. Esta leitura espera a inicialização do DataStore acabar antes de o teste
            // começar: nenhum teste parte com ela a meio caminho.
            container.settings.current()
        }
    }

    @After
    fun tearDownContainer() = container.close()

    /** @param fontScale ampliação da fonte do sistema ("Tamanho da fonte" nas configurações do Android). */
    protected fun launch(pickers: BackupPickers? = null, themeMode: ThemeMode = ThemeMode.SYSTEM, fontScale: Float = 1f) = rule.setContent {
        WithFontScale(fontScale) { SigiloTheme(themeMode) { WithPickers(pickers) { SigiloRoot(container) } } }
    }

    @Composable
    private fun WithFontScale(fontScale: Float, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * fontScale), content = content)
    }

    @Composable
    private fun WithPickers(pickers: BackupPickers?, content: @Composable () -> Unit) {
        if (pickers == null) content() else CompositionLocalProvider(LocalBackupPickers provides pickers, content = content)
    }

    protected fun waitFor(text: String, substring: Boolean = false) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitUntilGone(text: String) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    protected fun isShown(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    /**
     * Espera uma condição que depende de trabalho em outra thread E do relógio do Android simulado
     * (como o atraso do backup automático): a cada volta adianta o relógio do Looper.
     */
    protected fun awaitUntil(timeoutMillis: Long = 20_000, what: String = "a condição", condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "tempo esgotado esperando $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            rule.waitForIdle()
            Thread.sleep(10)
        }
    }

    /** Há na tela algum texto que case com [pattern]? Usado para senhas geradas, que mudam a cada vez. */
    protected fun anyTextMatches(pattern: Regex): Boolean = texts().any { pattern.containsMatchIn(it) }

    /** Todo texto na tela (árvore não mesclada), inclusive o das senhas, que a semântica expõe por inteiro. */
    protected fun texts(): List<String> {
        val matcher = SemanticsMatcher("tem texto") { node -> node.config.getOrNull(SemanticsProperties.Text) != null }
        return rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }

    protected fun entries() = assertIs<VaultState.Unlocked>(container.vault.state.value).entries

    protected fun openVaultWith(vararg items: Pair<EntryDetails, String>) = runOnMainLooper {
        container.settings.setUsername("Daniel")
        container.vault.create(master.toCharArray())
        for ((details, password) in items) container.vault.addEntry(details, password)
    }

    /** Arquivo de cofre de outro aparelho, com [master] como senha mestra e o item "Banco". */
    protected fun otherDeviceBackup(): ByteArray = runOnMainLooper {
        val other = VaultRepository(
            storage = VaultStorage(folder.newFolder().toPath()),
            dispatcher = Dispatchers.IO,
            kdfParams = fastKdf
        )
        other.initialize()
        other.create(master.toCharArray())
        other.addEntry(EntryDetails("Banco", username = "maria"), "Senha-do-banco#1")
        checkNotNull(other.storedFile())
    }
}

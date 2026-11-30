package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Um arquivo de backup pode chegar de outro app ("abrir com") a qualquer momento do primeiro
 * acesso, inclusive com o dono no meio de outra coisa. Qualquer app instalado pode mandar um.
 */
class OnboardingIncomingFileTest : ScreenTestBase() {
    private val resolver: ContentResolver get() = ApplicationProvider.getApplicationContext<Application>().contentResolver

    /** Um provedor que nunca termina de mandar bytes: o app para de ler no limite e recusa o arquivo. */
    private class EndlessStream : InputStream() {
        override fun read(): Int = 0
        override fun read(b: ByteArray, off: Int, len: Int): Int = len
    }

    private fun arrives(name: String, content: InputStream) {
        val uri = Uri.parse("content://provedor.teste/document/$name")
        shadowOf(resolver).registerInputStream(uri, content)
        container.incomingBackup.value = uri
    }

    /** Quantos caracteres o campo mostra (em bolinhas, enquanto a senha está oculta). */
    private fun typedLength(label: String): Int =
        rule.onNodeWithText(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty().length

    private fun startCreatingWith(password: String) {
        launch()
        waitFor("Criar meu cofre")
        rule.onNodeWithText("Criar meu cofre").performScrollTo().performClick()
        waitFor("Crie seu acesso")
        rule.onNodeWithText("Usuário").performTextInput("Pessoa")
        rule.onNodeWithText("Senha mestra").performTextInput(password)
    }

    @Test
    fun `arquivo recebido no meio da criacao do cofre nao leva a senha digitada para o campo do backup`() {
        startCreatingWith("senha-nova-inventada-4471")

        arrives("chegou.sgl", ByteArrayInputStream(otherDeviceBackup()))

        waitFor("Senha mestra do backup")
        assertEquals(0, typedLength("Senha mestra do backup"))
        assertEquals(VaultState.Missing, container.vault.state.value)
    }

    @Test
    fun `arquivo ilegivel recebido no meio da criacao do cofre avisa sem sair da tela`() {
        startCreatingWith("senha-nova-inventada-4471")

        arrives("infinito.sgl", EndlessStream())

        waitFor("Não foi possível ler esse arquivo.")
        assertTrue(isShown("Crie seu acesso"))
        assertEquals("senha-nova-inventada-4471".length, typedLength("Senha mestra"))
    }

    @Test
    fun `arquivo ilegivel recebido por cima de um backup ja escolhido avisa e mantem o anterior`() {
        launch()
        waitFor("Criar meu cofre")
        arrives("primeiro.sgl", ByteArrayInputStream(otherDeviceBackup()))
        waitFor("primeiro.sgl", substring = true)

        arrives("segundo.sgl", EndlessStream())

        waitFor("Não foi possível ler esse arquivo.")
        assertTrue(isShown("primeiro.sgl", substring = true))
    }

    @Test
    fun `outro backup recebido por cima do primeiro apaga a senha que estava digitada`() {
        launch()
        waitFor("Criar meu cofre")
        arrives("primeiro.sgl", ByteArrayInputStream(otherDeviceBackup()))
        waitFor("primeiro.sgl", substring = true)
        rule.onNodeWithText("Senha mestra do backup").performTextInput(master)

        arrives("segundo.sgl", ByteArrayInputStream(otherDeviceBackup()))

        waitFor("segundo.sgl", substring = true)
        assertEquals(0, typedLength("Senha mestra do backup"))
    }

    @Test
    fun `arquivo que nao e do Sigilo e recusado e a senha digitada nao fica no campo`() {
        launch()
        waitFor("Criar meu cofre")
        arrives("foto.sgl", ByteArrayInputStream(ByteArray(4_096) { it.toByte() }))
        waitFor("foto.sgl", substring = true)
        rule.onNodeWithText("Usuário").performTextInput("Pessoa")
        rule.onNodeWithText("Senha mestra do backup").performTextInput(master)

        rule.onNodeWithText("Restaurar").performScrollTo().performClick()

        waitFor("não é um backup do Sigilo", substring = true)
        assertEquals(0, typedLength("Senha mestra do backup"))
        assertEquals(VaultState.Missing, container.vault.state.value)
    }
}

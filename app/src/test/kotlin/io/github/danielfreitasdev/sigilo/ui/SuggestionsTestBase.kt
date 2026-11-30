package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider

/**
 * Ajudantes dos testes que escolhem sugestões de senha pela tela: a lista de sugestões, os controles
 * de dificuldade e a área de transferência. As sugestões são sorteadas, então os testes conferem a
 * regra de cada nível, não valores fixos.
 */
abstract class SuggestionsTestBase : ScreenTestBase() {
    /** Rótulo da ação de uma linha de sugestão quando a senha vai para um campo (cadastro e troca). */
    protected val use = "Usar esta senha"

    /** Rótulo da ação de uma linha de sugestão na aba Gerador. */
    protected val copy = "Copiar"

    /** Senhas sugeridas na tela: o texto de cada linha de sugestão (a que tem a ação [action]). */
    protected fun suggestedPasswords(action: String): List<String> {
        val rows = rule.onAllNodes(hasContentDescription(action) and hasClickAction()).fetchSemanticsNodes()
        return rows.mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
    }

    /** A [index]-ésima linha de sugestão (o nó clicável cuja ação tem o rótulo [action]). */
    protected fun suggestionRow(action: String, index: Int) = rule.onAllNodes(hasContentDescription(action) and hasClickAction())[index]

    /**
     * Toca na linha de sugestão pela ação de clique da semântica: no fim da tela a linha pode ficar por
     * baixo do botão de salvar flutuante, e um toque nas coordenadas cairia nele.
     */
    protected fun pickSuggestion(action: String, index: Int) {
        suggestionRow(action, index).performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Espera as quatro sugestões que casam com [predicate] (a lista antiga some quando a nova chega). */
    protected fun awaitSuggestions(action: String, predicate: (List<String>) -> Boolean = { true }) {
        rule.waitUntil(15_000) { suggestedPasswords(action).let { it.size == 4 && predicate(it) } }
    }

    /** Toca num nível de dificuldade do seletor, que pode estar abaixo da dobra. */
    protected fun chooseDifficulty(label: String) {
        rule.onNodeWithText(label).performScrollTo().performClick()
    }

    protected fun clipboardText(): String? =
        ApplicationProvider.getApplicationContext<Application>().getSystemService(ClipboardManager::class.java)
            .primaryClip?.getItemAt(0)?.text?.toString()
}

package io.github.danielfreitasdev.sigilo.ui.components

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Pede ao teclado que não aprenda nada do que é digitado dentro de [content] (o "modo anônimo" do
 * teclado): nada de guardar palavras para sugerir depois nem de mandá-las para a personalização
 * dele.
 *
 * Os campos de senha já são tratados assim pelos teclados. Os outros não: o nome de um item, o
 * usuário, as anotações, a busca e, principalmente, a palavra pessoal do gerador, que vira parte
 * de uma senha. O Compose não tem opção para isso por campo, então a marca é acrescentada aqui,
 * uma vez, para todo campo de texto do app, inclusive os de diálogos.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PrivateKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                PlatformTextInputMethodRequest { outAttributes ->
                    request.createInputConnection(outAttributes).also {
                        outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
                }
            )
        },
        content = content
    )
}

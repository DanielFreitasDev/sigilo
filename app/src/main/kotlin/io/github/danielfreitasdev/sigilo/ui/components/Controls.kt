package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.danielfreitasdev.sigilo.R
import kotlinx.coroutines.delay

/** Limite generoso para qualquer senha; evita que um texto gigante colado por engano trave o medidor de força. */
const val MAX_SECRET_LENGTH = 128

/** Cores dos campos: contorno visível mesmo sem foco (3:1 contra o fundo) e a cor da marca no foco. */
@Composable
private fun fieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedSupportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedSupportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
)

/** Campo de texto comum do app. */
@Composable
fun SigiloField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    placeholder: String? = null,
    supportingText: String? = null,
    inputTransformation: InputTransformation? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null
) {
    OutlinedTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { text -> { Text(text) } },
        supportingText = supportingText?.let { text -> { Text(text) } },
        isError = isError,
        inputTransformation = inputTransformation,
        lineLimits = lineLimits,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors()
    )
}

/** Campo de senha com botão de mostrar/ocultar. O teclado não aprende nem sugere o que é digitado aqui. */
@Composable
fun SecretField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null
) {
    // Como toda senha revelada no app, a digitada volta a se ocultar sozinha (veja [rememberReveal]).
    var visible by rememberReveal()
    // Campo de senha não tem "desfazer". O campo do Compose guarda cada edição para o Ctrl+Z de um
    // teclado físico, e apagar o texto é só mais uma edição: sem isto, a senha que o app acabou de
    // limpar voltava ao campo com um atalho de teclado.
    LaunchedEffect(state) { snapshotFlow { state.text }.collect { state.forgetEdits() } }
    // O campo seguro do Compose mascara só o que é desenhado: na árvore que descreve a tela para
    // outros programas ele deixa o texto original, em duas propriedades. Uma é a que os serviços de
    // acessibilidade leem; a outra é a que o Compose repassa ao preenchimento automático do Android.
    // Enquanto a senha está oculta na tela, as duas levam bolinhas, para ninguém ler por fora a
    // senha que o olho não vê.
    val mask = if (visible) null else AnnotatedString("•".repeat(state.text.length))
    val masked = if (mask == null) {
        // Revelada pelo dono: o leitor de tela lê, mas o texto vai marcado como dado sensível, que o
        // Android 14 em diante só entrega a ferramentas de acessibilidade de verdade.
        Modifier.semantics { isSensitiveData = true }
    } else {
        Modifier.semantics {
            editableText = mask
            inputText = mask
        }
    }
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth().then(masked),
        enabled = enabled,
        label = { Text(label) },
        isError = isError,
        supportingText = supportingText?.let { message -> { Text(message) } },
        inputTransformation = InputTransformation.maxLengthTrim(MAX_SECRET_LENGTH),
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(if (visible) R.string.action_hide else R.string.action_show)
                )
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = imeAction),
        onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors()
    )
}

/**
 * Botão de copiar que confirma o gesto: o ícone vira um "feito" por um instante. Quem copia uma
 * senha quer ter certeza de que copiou sem precisar ler o aviso no rodapé.
 */
@Composable
fun CopyButton(contentDescription: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    var copies by remember { mutableIntStateOf(0) }
    var confirming by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies > 0) {
            confirming = true
            delay(CONFIRMATION_MILLIS)
            confirming = false
        }
    }
    IconButton(
        onClick = {
            onCopy()
            copies++
        },
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = confirming,
            transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
            label = "copiar ou copiado"
        ) { done ->
            Icon(
                imageVector = if (done) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = contentDescription,
                tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val CONFIRMATION_MILLIS = 1_400L

/**
 * Apaga o texto de um campo de senha e também o histórico de "desfazer" dele.
 *
 * Só `clearText()` não basta: a limpeza entra no histórico como uma edição, e desfazê-la devolve a
 * senha ao campo. Todo campo de senha que o app limpa (depois de usar, de errar ou de sair da tela)
 * passa por aqui.
 */
fun TextFieldState.wipe() {
    clearText()
    forgetEdits()
}

/** Os caracteres digitados, sem passar por uma `String` (que não dá para zerar depois de usada). */
fun TextFieldState.secretChars(): CharArray {
    val typed = text
    return CharArray(typed.length) { typed[it] }
}

@OptIn(ExperimentalFoundationApi::class)
private fun TextFieldState.forgetEdits() = undoState.clearHistory()

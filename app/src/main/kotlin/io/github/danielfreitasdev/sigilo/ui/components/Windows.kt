package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties

/**
 * Verdadeiro enquanto o cofre aberto está coberto: o app saiu da frente e ainda não se decidiu se o
 * cofre continua aberto (veja `AutoLocker.concealed`).
 */
val LocalConcealed = compositionLocalOf { false }

/**
 * Diálogo do app. Um diálogo é uma janela própria do Android: a cobertura que as telas do cofre
 * ganham quando o app sai da frente não o alcança, e ele continuaria desenhado e ao alcance dos
 * leitores de tela. Por isso o diálogo deixa de existir enquanto o cofre está coberto, e volta com a
 * cobertura saindo, se quem o abriu ainda o pedir. Todo diálogo do app passa por aqui: o
 * `OwnWindowsTest` barra o do Material usado direto.
 */
@Composable
fun SigiloAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    if (LocalConcealed.current) return
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        properties = properties
    )
}

/**
 * Folha inferior do app. É outra janela própria: vale o mesmo que para o [SigiloAlertDialog]. Sem
 * [sheetState], a folha usa o estado padrão do Material.
 */
@Composable
fun SigiloBottomSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color,
    sheetState: SheetState? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalConcealed.current) return
    if (sheetState == null) {
        ModalBottomSheet(onDismissRequest = onDismissRequest, containerColor = containerColor, content = content)
    } else {
        ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState, containerColor = containerColor, content = content)
    }
}

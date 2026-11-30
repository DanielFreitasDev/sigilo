package io.github.danielfreitasdev.sigilo.ui

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Diálogos, folhas, menus e dicas flutuantes são janelas próprias do Android: a cobertura que o
 * cofre ganha quando o app sai da frente não os alcança. Os do app passam por `SigiloAlertDialog` e
 * `SigiloBottomSheet` (`ui/components/Windows.kt`), que somem enquanto o cofre está coberto. Este
 * teste barra o uso direto dos componentes que abrem janela, para que uma tela nova não reabra o
 * defeito sem ninguém notar. É uma grade de proteção, e não uma prova: pega os jeitos conhecidos de
 * abrir uma janela, pelo nome. Um componente novo que abra janela entra na lista.
 */
class OwnWindowsTest {
    private val sources = generateSequence(File(checkNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
        .resolve("app/src/main/kotlin")

    /** O único arquivo que pode abrir janela direto, pelo caminho inteiro (um homônimo noutra pasta não vale). */
    private val windows = File(sources, "io/github/danielfreitasdev/sigilo/ui/components/Windows.kt")

    private val names =
        "AlertDialog|BasicAlertDialog|ModalBottomSheet|Dialog|Popup|PopupWindow|DropdownMenu|ExposedDropdownMenu|" +
            "ExposedDropdownMenuBox|DatePickerDialog|TimePickerDialog|TooltipBox|BasicTooltipBox|PlainTooltip|RichTooltip|" +
            "BottomSheetDialog|BottomSheetDialogFragment|DialogFragment|ComponentDialog|AppCompatDialog|PopupMenu|ListPopupWindow"

    /**
     * Uso pelo nome simples ou pelo nome completo do pacote: chamada com parênteses, só com a lambda
     * (`Popup { }`) ou por um membro (`AlertDialog.Builder`). `SigiloAlertDialog(`, `ConfirmDialog(`
     * e `DialogProperties` não casam.
     */
    private val use = Regex("""(?<![A-Za-z0-9_])($names)\s*[({.]""")

    /** Import de qualquer desses componentes, de qualquer pacote que não o do app, com ou sem apelido. */
    private val import = Regex("""^import\s+(?!io\.github\.danielfreitasdev\.)[\w.]+\.($names)(\s+as\s+\w+)?\s*$""")

    private val blockComment = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val lineComment = Regex("""//.*""")

    /**
     * As linhas de código, com o número de cada uma. Os comentários são apagados por trecho, e não
     * por linha: o código que vem depois de um comentário de bloco, na mesma linha, continua valendo.
     */
    private fun code(text: String): List<IndexedValue<String>> {
        val withoutBlocks = blockComment.replace(text) { match -> match.value.replace(Regex("[^\n]"), " ") }
        return withoutBlocks.lines().map { lineComment.replace(it, "") }.withIndex().filter { it.value.isNotBlank() }
    }

    private fun offences(text: String): List<String> = code(text).filter { (_, line) ->
        val trimmed = line.trim()
        if (trimmed.startsWith("import ")) import.containsMatchIn(trimmed) else use.containsMatchIn(line)
    }.map { (index, line) -> "${index + 1}: ${line.trim()}" }

    @Test
    fun `so o arquivo dos componentes de janela abre dialogo folha menu ou dica direto`() {
        val files = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.size > 20, "fontes do app não encontradas em $sources")
        assertTrue(windows.isFile, "não achei $windows")

        val offenders = files.filter { it != windows }.flatMap { file -> offences(file.readText()).map { "${file.name}:$it" } }

        assertEquals(emptyList(), offenders, "use SigiloAlertDialog ou SigiloBottomSheet (ui/components/Windows.kt)")
    }

    @Test
    fun `a varredura pega cada jeito de abrir uma janela direto`() {
        val sneaky = listOf(
            "    androidx.compose.material3.AlertDialog(onDismissRequest = {}, confirmButton = {})",
            "import androidx.compose.material3.AlertDialog as Aviso",
            "import androidx.compose.ui.window.Dialog",
            "import android.widget.PopupWindow",
            "    TooltipBox(positionProvider = provider, tooltip = {}, state = state) {}",
            "    BasicTooltipBox(positionProvider = provider, tooltip = {}, state = state) {}",
            "        Popup(alignment = Alignment.TopStart) {}",
            "        Popup { Text(senha) }",
            "    ModalBottomSheet (onDismissRequest = dismiss) {}",
            "    AlertDialog.Builder(context).setMessage(senha).show()",
            "    val janela = PopupWindow(view, 100, 100)",
            "    * 2 + Popup { }.hashCode()",
            "    /* nota */ Popup { Text(senha) }",
            "    androidx.activity.ComponentDialog(context).show()",
            "    val menu = android.widget.PopupMenu(context, anchor)",
            "    val lista = ListPopupWindow(context)",
            "class Folha : BottomSheetDialogFragment() {"
        )
        val fine = listOf(
            "    SigiloAlertDialog(onDismissRequest = {}, confirmButton = {})",
            "internal fun ConfirmDialog(title: String, text: String) {",
            "    ConfirmMasterPasswordDialog(masterPasswordGate) { action ->",
            "import androidx.compose.ui.window.DialogProperties",
            "import io.github.danielfreitasdev.sigilo.ui.components.SigiloBottomSheet",
            "        properties = DialogProperties(decorFitsSystemWindows = false),",
            "// AlertDialog(onDismissRequest = {}) num comentário de linha",
            "/* Popup { } num comentário de bloco de uma linha */",
            "/**",
            " * O `AlertDialog(...)` do Material, citado na documentação.",
            " */"
        )

        assertEquals(sneaky.size, offences(sneaky.joinToString("\n")).size, offences(sneaky.joinToString("\n")).toString())
        assertEquals(emptyList(), offences(fine.joinToString("\n")))
    }

    @Test
    fun `o arquivo dos componentes de janela consulta a cobertura antes de abrir cada janela`() {
        val lines = code(windows.readText()).map { it.value }
        val opened = lines.count { !it.trim().startsWith("import ") && use.containsMatchIn(it) }
        val functions = lines.count { it.startsWith("fun Sigilo") }
        val guards = lines.count { it.trim() == "if (LocalConcealed.current) return" }

        assertTrue(opened >= 2, "o medidor não achou as janelas em Windows.kt")
        assertEquals(functions, guards, "cada componente de janela começa conferindo LocalConcealed")
    }
}

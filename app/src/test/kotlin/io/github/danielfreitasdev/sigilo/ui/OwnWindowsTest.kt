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

    /**
     * O texto só com o código: os comentários e o conteúdo dos textos entre aspas viram espaços, e as
     * quebras de linha ficam onde estão. Percorre caractere a caractere, e não por expressão regular:
     * dentro de aspas, uma barra com asterisco ou duas barras (um tipo de arquivo, um endereço) não
     * são comentário, e uma expressão regular os tomava por um, escondendo o código que vinha depois.
     */
    private fun onlyCode(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0

        fun blankUntil(end: Int) {
            while (i < end) {
                out.append(if (text[i] == '\n') '\n' else ' ')
                i++
            }
        }

        fun endOf(mark: String, from: Int) = text.indexOf(mark, from).let { if (it < 0) text.length else it + mark.length }

        while (i < text.length) {
            when {
                text.startsWith("//", i) -> blankUntil(text.indexOf('\n', i).let { if (it < 0) text.length else it })

                text.startsWith("/*", i) -> blankUntil(endOf("*/", i + 2))

                text.startsWith("\"\"\"", i) -> blankUntil(endOf("\"\"\"", i + 3))

                text[i] == '"' -> {
                    var end = i + 1
                    while (end < text.length && text[end] != '"' && text[end] != '\n') end += if (text[end] == '\\') 2 else 1
                    blankUntil(minOf(end + 1, text.length))
                }

                text[i] == '\'' -> {
                    val close = if (i + 1 < text.length && text[i + 1] == '\\') i + 3 else i + 2
                    if (close < text.length && text[close] == '\'') blankUntil(close + 1) else out.append(text[i++])
                }

                else -> out.append(text[i++])
            }
        }
        return out.toString()
    }

    /** As linhas de código, com o número de cada uma. */
    private fun code(text: String): List<IndexedValue<String>> = onlyCode(text).lines().withIndex().filter { it.value.isNotBlank() }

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
            "class Folha : BottomSheetDialogFragment() {",
            // Texto entre aspas que parece comentário não esconde o código que vem depois.
            "    val tipos = arrayOf(\"*/*\"); Popup { Text(senha) }",
            "    abrir(\"content://provedor/x\"); AlertDialog(onDismissRequest = {}, confirmButton = {})",
            "    val aspas = '\"'; Popup { Text(senha) }"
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
            " */",
            "    val dica = \"Dialog (fechar) e Popup { } dentro de um texto\"",
            "    val tipos = arrayOf(\"*/*\")",
            "    val depois = 1"
        )

        for (line in sneaky) assertEquals(1, offences(line).size, "a varredura deixou passar: $line")
        assertEquals(sneaky.size, offences(sneaky.joinToString("\n")).size, "juntas, as linhas escondem umas às outras")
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

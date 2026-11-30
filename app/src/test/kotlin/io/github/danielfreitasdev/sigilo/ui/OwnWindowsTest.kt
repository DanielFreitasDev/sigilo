package io.github.danielfreitasdev.sigilo.ui

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Diálogos, folhas e menus são janelas próprias do Android: a cobertura que o cofre ganha quando o
 * app sai da frente não os alcança. Os do app passam por `SigiloAlertDialog` e `SigiloBottomSheet`
 * (`ui/components/Windows.kt`), que somem enquanto o cofre está coberto. Este teste barra o uso
 * direto dos componentes do Material e do Compose que abrem janela, para que uma tela nova não
 * reabra o defeito sem ninguém notar.
 */
class OwnWindowsTest {
    private val sources = generateSequence(File(checkNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
        .resolve("app/src/main/kotlin")

    /** O único arquivo que pode abrir janela direto, pelo caminho inteiro (um homônimo noutra pasta não vale). */
    private val windows = File(sources, "io/github/danielfreitasdev/sigilo/ui/components/Windows.kt")

    private val names =
        "AlertDialog|BasicAlertDialog|ModalBottomSheet|Dialog|Popup|DropdownMenu|ExposedDropdownMenu|ExposedDropdownMenuBox|" +
            "DatePickerDialog|TimePickerDialog|TooltipBox|PlainTooltip|RichTooltip"

    /** Chamada pelo nome simples ou pelo nome completo do pacote; `SigiloAlertDialog(` e `ConfirmDialog(` não casam. */
    private val call = Regex("""(?<![A-Za-z0-9_])($names)\s*\(""")

    /** Qualquer import desses componentes, com ou sem apelido (`as`). */
    private val import = Regex("""^import\s+androidx\.compose\.(material3|ui\.window)\.($names)\b""")

    private fun code(file: File): List<IndexedValue<String>> = file.readLines().withIndex().filter { (_, line) ->
        val trimmed = line.trim()
        !trimmed.startsWith("//") && !trimmed.startsWith("*") && !trimmed.startsWith("/*")
    }

    private fun offences(lines: List<String>): List<String> = lines.filter { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("import ")) import.containsMatchIn(trimmed) else call.containsMatchIn(line)
    }

    @Test
    fun `so o arquivo dos componentes de janela abre dialogo folha menu ou dica direto`() {
        val files = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.size > 20, "fontes do app não encontradas em $sources")
        assertTrue(windows.isFile, "não achei $windows")

        val offenders = files.filter { it != windows }.flatMap { file ->
            val lines = code(file)
            val bad = offences(lines.map { it.value }).toSet()
            lines.filter { it.value in bad }.map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertEquals(emptyList(), offenders, "use SigiloAlertDialog ou SigiloBottomSheet (ui/components/Windows.kt)")
    }

    @Test
    fun `a varredura pega o nome completo o apelido de import e as dicas flutuantes`() {
        val sneaky = listOf(
            "    androidx.compose.material3.AlertDialog(onDismissRequest = {}, confirmButton = {})",
            "import androidx.compose.material3.AlertDialog as Aviso",
            "import androidx.compose.ui.window.Dialog",
            "    TooltipBox(positionProvider = provider, tooltip = {}, state = state) {}",
            "        Popup(alignment = Alignment.TopStart) {}",
            "    ModalBottomSheet (onDismissRequest = dismiss) {}"
        )
        val fine = listOf(
            "    SigiloAlertDialog(onDismissRequest = {}, confirmButton = {})",
            "internal fun ConfirmDialog(title: String, text: String) {",
            "    ConfirmMasterPasswordDialog(masterPasswordGate) { action ->",
            "import androidx.compose.ui.window.DialogProperties",
            "import io.github.danielfreitasdev.sigilo.ui.components.SigiloBottomSheet"
        )

        assertEquals(sneaky, offences(sneaky))
        assertEquals(emptyList(), offences(fine))
    }

    @Test
    fun `o arquivo dos componentes de janela consulta a cobertura antes de abrir cada janela`() {
        val lines = code(windows).map { it.value }
        val opened = lines.count { !it.trim().startsWith("import ") && call.containsMatchIn(it) }
        val functions = lines.count { it.startsWith("fun Sigilo") }
        val guards = lines.count { it.trim() == "if (LocalConcealed.current) return" }

        assertTrue(opened >= 2, "o medidor não achou as janelas em Windows.kt")
        assertEquals(functions, guards, "cada componente de janela começa conferindo LocalConcealed")
    }
}

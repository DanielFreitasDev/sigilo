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

    private val opensWindow = Regex(
        """(?<![A-Za-z_.])(AlertDialog|BasicAlertDialog|ModalBottomSheet|Dialog|Popup|DropdownMenu|ExposedDropdownMenu|DatePickerDialog|TimePickerDialog)\s*\("""
    )

    private fun code(file: File): List<IndexedValue<String>> = file.readLines().withIndex().filter { (_, line) ->
        val trimmed = line.trim()
        !trimmed.startsWith("//") && !trimmed.startsWith("*") && !trimmed.startsWith("/*") && !trimmed.startsWith("import ")
    }

    @Test
    fun `so o arquivo dos componentes de janela abre dialogo folha ou menu direto`() {
        val files = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.size > 20, "fontes do app não encontradas em $sources")

        val offenders = files.filter { it.name != "Windows.kt" }.flatMap { file ->
            code(file).filter { (_, line) ->
                opensWindow.containsMatchIn(line)
            }.map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertEquals(emptyList(), offenders, "use SigiloAlertDialog ou SigiloBottomSheet (ui/components/Windows.kt)")
    }

    @Test
    fun `o arquivo dos componentes de janela consulta a cobertura antes de abrir cada janela`() {
        val windows = code(File(sources, "io/github/danielfreitasdev/sigilo/ui/components/Windows.kt")).map { it.value }
        val opened = windows.count { opensWindow.containsMatchIn(it) }
        val functions = windows.count { it.startsWith("fun Sigilo") }
        val guards = windows.count { it.trim() == "if (LocalConcealed.current) return" }

        assertTrue(opened >= 2, "o medidor não achou as janelas em Windows.kt")
        assertEquals(functions, guards, "cada componente de janela começa conferindo LocalConcealed")
    }
}

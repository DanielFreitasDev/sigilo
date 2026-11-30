package io.github.danielfreitasdev.sigilo

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * As licenças MIT, BSD, Apache 2.0 e OFL pedem que o texto delas acompanhe quem recebe o programa.
 * Quem baixa o Sigilo recebe só o APK, então os textos vão dentro dele, em `assets/licenses/`. Até a
 * 1.1.0 eles ficavam só no repositório. Este teste lê os assets do app como o Android os entrega.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ThirdPartyLicensesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Arquivo → trecho que só o texto certo tem. Componente novo de outra licença entra aqui. */
    private val expected = mapOf(
        "Apache-2.0.txt" to "Apache License",
        "MIT-argon2kt.txt" to "Daniel Hugenroth",
        "Argon2-referencia.txt" to "Argon2 reference source code package",
        "MIT-BouncyCastle.txt" to "The Legion of the Bouncy Castle",
        "MIT-zxcvbn4j.txt" to "Nulab Inc",
        "MIT-zxcvbn-ts.txt" to "Dan Wheeler and Dropbox",
        "NOTICE-dicionarios-pt-br.md" to "ODC-BY",
        "BSD-3-Clause-protobuf.txt" to "Google Inc.",
        "OFL-Fraunces.txt" to "SIL OPEN FONT LICENSE",
        "OFL-Manrope.txt" to "SIL OPEN FONT LICENSE",
        "OFL-JetBrainsMono.txt" to "SIL OPEN FONT LICENSE"
    )

    private fun read(name: String): String = context.assets.open("licenses/$name").use { it.readBytes().decodeToString() }

    @Test
    fun `o app leva o texto da licenca de cada componente de terceiros`() {
        for ((file, mark) in expected) {
            val text = read(file)
            assertTrue(text.contains(mark), "$file não parece ser a licença esperada (falta \"$mark\")")
        }
    }

    @Test
    fun `as licencas que exigem o aviso de copyright trazem a permissao por extenso`() {
        for (file in expected.keys.filter { it.startsWith("MIT-") }) {
            assertTrue(read(file).contains("Permission is hereby granted"), "$file está sem o texto da licença MIT")
        }
        assertTrue(read("BSD-3-Clause-protobuf.txt").contains("Redistributions in binary form"), "falta o texto da licença BSD")
    }

    @Test
    fun `cada fonte embutida tem a sua licenca`() {
        // Os nomes dos recursos de fonte (res/font) e o arquivo de licença de cada um.
        val fonts = mapOf("fraunces" to "OFL-Fraunces.txt", "manrope" to "OFL-Manrope.txt", "jetbrains_mono" to "OFL-JetBrainsMono.txt")
        val bundled = R.font::class.java.fields.map { it.name }.toSet()

        assertEquals(fonts.keys, bundled, "fonte nova em res/font precisa do texto da licença em assets/licenses")
        for (file in fonts.values) assertTrue(read(file).isNotBlank())
    }

    @Test
    fun `o indice lista todos os arquivos da pasta`() {
        val index = read("LEIA-ME.md")
        val files = context.assets.list("licenses").orEmpty().toSet() - "LEIA-ME.md"

        assertEquals(expected.keys, files, "arquivo de licença sem conferência neste teste, ou conferência sem arquivo")
        for (file in files) assertTrue(index.contains("`$file`"), "o LEIA-ME.md não cita $file")
    }
}

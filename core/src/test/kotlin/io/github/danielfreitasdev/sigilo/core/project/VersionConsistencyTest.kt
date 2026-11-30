package io.github.danielfreitasdev.sigilo.core.project

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pedido do dono: publicar com SemVer e CHANGELOG. A versão que o app declara tem de ser a mesma que
 * o CHANGELOG anuncia como a mais recente; senão a release sai com um número e as notas com outro.
 */
class VersionConsistencyTest {
    private val root: File = repositoryRoot()
    private val appScript = File(root, "app/build.gradle.kts").readText()
    private val changelog = File(root, "CHANGELOG.md").readText()

    private val semver = Regex("""^\d+\.\d+\.\d+$""")

    private fun versionName(): String =
        checkNotNull(Regex("""versionName\s*=\s*"([^"]+)"""").find(appScript)) { "versionName não encontrado" }.groupValues[1]

    /** Versões do CHANGELOG na ordem em que aparecem; `[Unreleased]` não é uma versão. */
    private fun changelogVersions(): List<String> = Regex("""(?m)^## \[([^\]]+)]""").findAll(changelog).map { it.groupValues[1] }
        .filterNot { it.equals("Unreleased", ignoreCase = true) }.toList()

    @Test
    fun `o versionName do app e a primeira versao listada no CHANGELOG`() {
        val first = changelogVersions().firstOrNull()

        assertNotNull(first, "o CHANGELOG não lista nenhuma versão")
        assertEquals(first, versionName(), "app/build.gradle.kts e CHANGELOG.md anunciam versões diferentes")
    }

    @Test
    fun `o versionName segue o versionamento semantico`() {
        assertTrue(semver.matches(versionName()), "versionName \"${versionName()}\" não é MAJOR.MINOR.PATCH")
    }

    @Test
    fun `o versionCode e um inteiro positivo`() {
        val raw = checkNotNull(Regex("""versionCode\s*=\s*([^\s]+)""").find(appScript)) { "versionCode não encontrado" }.groupValues[1]

        val code = raw.toIntOrNull()

        assertNotNull(code, "versionCode \"$raw\" não é um inteiro literal")
        assertTrue(code > 0, "versionCode $code não é positivo")
    }

    @Test
    fun `as versoes do CHANGELOG seguem SemVer e vem da mais nova para a mais antiga`() {
        val versions = changelogVersions()

        assertTrue(versions.isNotEmpty())
        assertTrue(versions.all { semver.matches(it) }, "versão fora do SemVer no CHANGELOG: $versions")
        val parsed = versions.map { v -> v.split('.').map(String::toInt) }
        for ((newer, older) in parsed.zipWithNext()) {
            assertTrue(compare(newer, older) > 0, "o CHANGELOG deve listar a mais nova primeiro: $newer vem antes de $older")
        }
    }

    @Test
    fun `a versao mais recente do CHANGELOG tem data`() {
        val heading = checkNotNull(Regex("""(?m)^## \[${Regex.escape(versionName())}](.*)$""").find(changelog)) {
            "sem seção da ${versionName()}"
        }

        assertTrue(
            Regex("""- \d{4}-\d{2}-\d{2}""").containsMatchIn(heading.groupValues[1]),
            "a seção da ${versionName()} não tem data (AAAA-MM-DD)"
        )
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val c = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun repositoryRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").isFile) dir = dir.parentFile
        return checkNotNull(dir) { "raiz do repositório não encontrada a partir de ${System.getProperty("user.dir")}" }
    }
}

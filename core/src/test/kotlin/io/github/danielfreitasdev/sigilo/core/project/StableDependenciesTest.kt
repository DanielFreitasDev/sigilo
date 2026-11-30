package io.github.danielfreitasdev.sigilo.core.project

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pedido do dono: só tecnologia estável, nada alfa, beta ou RC (e a versão mais recente estável).
 * O catálogo de versões e os scripts de build são lidos como texto: uma versão instável, um SNAPSHOT
 * ou uma versão "dinâmica" (`1.+`, intervalo, `latest.release`) que entre sem ninguém decidir falha aqui.
 */
class StableDependenciesTest {
    private val root: File = repositoryRoot()

    @Test
    fun `nenhuma versao do catalogo e instavel ou dinamica`() {
        val versions = catalogVersions()

        val unstable = versions.mapNotNull { (where, version) -> unstableReason(version)?.let { "$where = \"$version\" ($it)" } }

        assertTrue(unstable.isEmpty(), "versões que não são estáveis e fixas no catálogo:\n${unstable.joinToString("\n")}")
    }

    @Test
    fun `o leitor do catalogo encontrou as versoes de verdade`() {
        // Sem isto, um catálogo que o leitor deixasse de entender passaria em branco.
        val versions = catalogVersions().map { it.first }

        assertTrue(versions.size >= 20, "o catálogo tem mais de 20 versões; o leitor achou ${versions.size}")
        assertTrue("versions.agp" in versions && "versions.kotlin" in versions && "versions.composeBom" in versions)
    }

    @Test
    fun `nenhuma versao escrita direto nos scripts de build e instavel ou dinamica`() {
        val found = buildScripts().flatMap { script ->
            scriptVersions(script).map { (what, version) -> "${script.name}: $what" to version }
        }

        val unstable = found.mapNotNull { (what, version) -> unstableReason(version)?.let { "$what -> \"$version\" ($it)" } }

        assertTrue(unstable.isEmpty(), "versões que não são estáveis e fixas nos scripts:\n${unstable.joinToString("\n")}")
    }

    @Test
    fun `os scripts de build nao fixam versao de dependencia fora do catalogo`() {
        // A regra do projeto é "versões fixadas em gradle/libs.versions.toml": coordenada com versão no script escapa dela.
        val loose = buildScripts().flatMap { script -> scriptVersions(script).map { (what, _) -> "${script.name}: $what" } }

        assertEquals(emptyList(), loose, "versão fora do catálogo")
    }

    @Test
    fun `a versao do Gradle do wrapper e estavel`() {
        val properties = File(root, "gradle/wrapper/gradle-wrapper.properties").readText()
        val url = checkNotNull(Regex("""distributionUrl=.*/gradle-([^/]+?)-(?:bin|all)\.zip""").find(properties)).groupValues[1]

        assertNull(unstableReason(url), "Gradle $url não é estável: ${unstableReason(url)}")
    }

    // --- controle negativo: o detector precisa pegar de verdade o que diz pegar ---

    @Test
    fun `o detector reconhece versoes instaveis e dinamicas`() {
        val bad = listOf(
            "1.0.0-alpha03", "1.0.0-beta01", "2.0.0-RC1", "2.0.0-rc.2", "1.0.0-M1", "1.0-milestone-3", "1.0.0-SNAPSHOT",
            "1.0.0-dev-123", "1.0.0-preview", "2.5.0-eap-1", "1.+", "+", "[1.0,2.0)", "(1.0,)", "latest.release", "latest.integration",
            "1.0.0-canary", ""
        )

        for (version in bad) assertNotNull(unstableReason(version), "\"$version\" devia ser recusada")
    }

    @Test
    fun `o detector aceita versoes estaveis`() {
        for (version in listOf("1.8.0", "9.5.3", "2026.11.01", "37", "1.87", "2.4.21", "4.13.2", "1.0.0")) {
            assertNull(unstableReason(version), "\"$version\" é estável e foi recusada")
        }
    }

    // --- leitura dos arquivos ---

    private fun catalogVersions(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var section = ""
        File(root, "gradle/libs.versions.toml").readLines().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#") || line.isEmpty()) return@forEach
            Regex("""^\[(.+)]$""").find(line)?.let { section = it.groupValues[1] }
            when (section) {
                "versions" -> Regex("""^([\w.-]+)\s*=\s*"([^"]*)"""").find(line)?.let {
                    result += "versions.${it.groupValues[1]}" to it.groupValues[2]
                }

                // Versão escrita direto numa biblioteca ou plugin (em vez de `version.ref`).
                "libraries", "plugins", "bundles" -> Regex("""version\s*=\s*"([^"]*)"""").find(line)?.let {
                    result += "$section:${line.substringBefore('=').trim()}" to it.groupValues[1]
                }
            }
        }
        return result
    }

    private fun buildScripts(): List<File> = listOf(
        File(root, "build.gradle.kts"),
        File(root, "settings.gradle.kts"),
        File(root, "core/build.gradle.kts"),
        File(root, "app/build.gradle.kts")
    ).onEach { assertTrue(it.isFile, "script de build não encontrado: $it") }

    /** Versões escritas à mão no script: `"grupo:nome:versão"`, `version = "x"` ou `version("x")` de plugin. */
    private fun scriptVersions(script: File): List<Pair<String, String>> {
        val text = script.readText().lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val coordinates = Regex(""""[\w.-]+:[\w.-]+:([^":\s]+)"""").findAll(text).map { "coordenada ${it.value}" to it.groupValues[1] }
        val plugin = Regex("""\bversion\s*(?:=\s*|\()"([^"]*)"""").findAll(text).map { "version ${it.value}" to it.groupValues[1] }
        return (coordinates + plugin).toList()
    }

    private fun repositoryRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").isFile) dir = dir.parentFile
        return checkNotNull(dir) { "raiz do repositório não encontrada a partir de ${System.getProperty("user.dir")}" }
    }

    private companion object {
        /** Só números separados por ponto é estável; qualquer outra coisa é pré-lançamento ou dinâmica. */
        fun unstableReason(version: String): String? {
            val lower = version.lowercase()
            return when {
                version.isBlank() -> "vazia"

                '+' in version || '[' in version || ']' in version || '(' in version || ')' in version || ',' in version ->
                    "versão dinâmica ou intervalo"

                lower.startsWith("latest") || lower == "release" -> "versão dinâmica"

                lower.contains("snapshot") -> "SNAPSHOT"

                Regex("""(^|[-._])(alpha|beta|rc|m\d+|milestone|dev|preview|eap|canary|nightly|pre)([-._\d]|$)""").containsMatchIn(lower) ->
                    "pré-lançamento (alfa, beta, RC, milestone...)"

                !Regex("""^\d+(\.\d+){0,3}$""").matches(version) -> "não é só números separados por ponto"

                else -> null
            }
        }
    }
}

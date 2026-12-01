@file:Suppress("ktlint:standard:max-line-length")

package io.github.danielfreitasdev.sigilo.core.fuzz

import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import io.github.danielfreitasdev.sigilo.core.crypto.PasswordKdf
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.generator.Placement
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.Separator
import io.github.danielfreitasdev.sigilo.core.generator.Substitution
import io.github.danielfreitasdev.sigilo.core.generator.WordPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.WordStrategy
import io.github.danielfreitasdev.sigilo.core.generator.WordTuning
import io.github.danielfreitasdev.sigilo.core.model.EntryDetails
import io.github.danielfreitasdev.sigilo.core.model.VaultEntry
import io.github.danielfreitasdev.sigilo.core.model.wellFormed
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.core.vault.UnlockResult
import io.github.danielfreitasdev.sigilo.core.vault.VaultState
import java.io.ByteArrayOutputStream
import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.text.Normalizer
import java.util.SplittableRandom
import kotlinx.coroutines.runBlocking

/** Alvos do fuzzing. Cada função devolve um [Report]; quem chama decide se falha ou só relata. */
internal object FuzzTargets {
    /** Onde gravar entradas grandes que reproduzem uma falha (opcional; ver `FuzzCampaign`). */
    var failDir: Path? = null

    private fun dump(name: String, bytes: ByteArray): String {
        val dir = failDir ?: return bytes.hex(2048)
        Files.createDirectories(dir)
        val file = dir.resolve("$name-${sha256(bytes).take(16)}.bin")
        Files.write(file, bytes)
        return "${bytes.hex(256)} (arquivo: $file)"
    }

    /** Unidades UTF-16 em hexadecimal: `toByteArray` esconderia os surrogates soltos trocando-os por U+FFFD. */
    fun units(text: String, limit: Int = Int.MAX_VALUE): String =
        text.take(limit).map { "%04x".format(it.code) }.joinToString(" ") + if (text.length > limit) " ...(+${text.length - limit})" else ""

    private fun allocatedBytes(): Long =
        (ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean).getThreadAllocatedBytes(Thread.currentThread().threadId())

    // ---------------------------------------------------------------- 1. VaultFile.parse

    /** Peças de um cabeçalho montado campo a campo, para alcançar cada `if` do parser. */
    private fun structuredHeader(rnd: SplittableRandom, mut: Mutator): ByteArray {
        val ints = intArrayOf(0, 1, 2, -1, 3, 4, 8192, 8191, 262144, 262145, 65536, Int.MAX_VALUE, Int.MIN_VALUE, 10, 11, 8, 9)
        val out = ByteArrayOutputStream()
        out.write(if (rnd.nextInt(10) == 0) mut.randomBytes(4) else "SGLV".toByteArray())
        out.write(intArrayOf(1, 1, 1, 0, 2, 255, 128)[rnd.nextInt(7)])
        out.write(intArrayOf(1, 1, 1, 0, 2, 255)[rnd.nextInt(6)])
        repeat(3) { out.write(java.nio.ByteBuffer.allocate(4).putInt(ints[rnd.nextInt(ints.size)]).array()) }
        val saltSize = intArrayOf(16, 16, 16, 0, 15, 17, 255, 128)[rnd.nextInt(8)]
        out.write(saltSize)
        out.write(mut.randomBytes(rnd.nextInt(40)))
        val wrapped = intArrayOf(60, 60, 0, 59, 61, 0x7FFF, 0xFFFF, 0x8000)[rnd.nextInt(8)]
        out.write(wrapped shr 8)
        out.write(wrapped and 0xFF)
        out.write(mut.randomBytes(rnd.nextInt(100)))
        return out.toByteArray()
    }

    /**
     * Propriedade: `parse` só lança [InvalidVaultFileException]; se devolve, a estrutura é coerente e
     * a alocação é proporcional ao arquivo (nada proporcional a um campo de tamanho do cabeçalho).
     */
    fun parse(seed: Long, budget: Budget, seeds: List<ByteArray>): Report {
        val report = Report("parse")
        val rnd = SplittableRandom(seed)
        val mut = Mutator(rnd)
        var maxNanos = 0L
        var maxAllocRatio = 0.0
        var accepted = 0L
        while (budget.next()) {
            val input = when (rnd.nextInt(4)) {
                0 -> mut.randomBytes(rnd.nextInt(300))
                1 -> structuredHeader(rnd, mut)
                else -> mut.mutate(seeds[rnd.nextInt(seeds.size)], seeds)
            }
            report.executions++
            val before = allocatedBytes()
            val t0 = System.nanoTime()
            try {
                val parsed = VaultFile.parse(input)
                accepted++
                val h = parsed.header
                val rebuilt = h.bytes + parsed.sealedPayload
                check(rebuilt.contentEquals(input)) { "cabeçalho + conteúdo não reconstituem o arquivo" }
                check(h.kdfParams.isWithinSafeBounds) { "parâmetros fora do limite foram aceitos: ${h.kdfParams}" }
                check(h.salt.size == 16 && h.wrappedKey.size == 60) { "tamanhos de sal/chave incoerentes" }
            } catch (_: InvalidVaultFileException) {
                // esperado: a única exceção permitida
            } catch (t: Throwable) {
                report.fail("parse lançou ${t.javaClass.name}: ${t.message} entrada=${dump("parse", input)}")
            }
            val nanos = System.nanoTime() - t0
            val alloc = allocatedBytes() - before
            if (nanos > maxNanos) maxNanos = nanos
            val ratio = alloc.toDouble() / (input.size + 1_024)
            if (ratio > maxAllocRatio) maxAllocRatio = ratio
            if (alloc >
                4L * input.size + 65_536
            ) {
                report.fail("alocou $alloc bytes para entrada de ${input.size} (entrada=${dump("parse-alloc", input)})")
            }
        }
        report.notes +=
            "arquivos aceitos pelo parser: $accepted; maior tempo por chamada: ${maxNanos / 1000} µs; maior alocação/(tamanho+1KiB): %.2f".format(
                maxAllocRatio
            )
        return report
    }

    /** Arquivos de tamanho grande: tempo e memória lineares. */
    fun parseLarge(sizeBytes: Int, seedFile: ByteArray): Report {
        val report = Report("parse-grande")
        val header = seedFile.copyOf(seedFile.size - 100)
        val big = header + ByteArray(sizeBytes)
        report.executions++
        System.gc()
        val before = allocatedBytes()
        val t0 = System.nanoTime()
        try {
            VaultFile.parse(big)
        } catch (t: Throwable) {
            report.fail("parse de ${big.size} bytes lançou ${t.javaClass.name}: ${t.message}")
        }
        val alloc = allocatedBytes() - before
        report.notes +=
            "arquivo de ${big.size} bytes: ${(System.nanoTime() - t0) / 1_000_000} ms, alocou $alloc bytes (%.2fx o arquivo)".format(
                alloc.toDouble() / big.size
            )
        if (alloc > 3L * big.size) report.fail("alocou mais de 3x o tamanho do arquivo: $alloc para ${big.size}")
        return report
    }

    // ---------------------------------------------------------------- 2. adulteração

    /** Um arquivo válido e tudo o que é preciso para abri-lo. */
    class Subject(val name: String, val file: ByteArray, val password: String, val argon2: Argon2idFunction, val expected: List<VaultEntry>)

    /**
     * Propriedade: qualquer arquivo diferente dos válidos conhecidos NUNCA devolve `Success`
     * (nem em `restore`, nem em `unlock`, nem em `unlockWithKey`).
     */
    fun tamper(seed: Long, budget: Budget, subject: Subject, otherValid: List<ByteArray>, knownValid: List<ByteArray>): Report {
        val report = Report("adulteração(${subject.name})")
        val rnd = SplittableRandom(seed)
        val mut = Mutator(rnd)
        RepoHarness(subject.argon2).use { restoreHarness ->
            RepoHarness(subject.argon2).use { unlockHarness ->
                val key = VaultFile.unwrapKey(VaultFile.parse(subject.file).header, subject.password.toCharArray(), subject.argon2)
                while (budget.next()) {
                    val mutant = mut.mutate(subject.file, otherValid)
                    if (knownValid.any { it.contentEquals(mutant) }) continue
                    checkTampered(report, subject, restoreHarness, unlockHarness, key, mutant, deep = budget.used % 8 == 0L)
                }
            }
        }
        return report
    }

    private fun checkTampered(
        report: Report,
        subject: Subject,
        restoreHarness: RepoHarness,
        unlockHarness: RepoHarness,
        key: ByteArray,
        mutant: ByteArray,
        deep: Boolean
    ) {
        report.executions++
        try {
            val restored = restoreHarness.restore(mutant, subject.password)
            if (restored is RestoreResult.Success) {
                report.fail(
                    "restore ACEITOU arquivo alterado (${restored.entryCount} itens): ${dump("tamper-restore", mutant)}"
                )
            }
            if (deep) {
                val (unlocked, repository) = unlockHarness.unlock(mutant, subject.password)
                if (unlocked is UnlockResult.Success) {
                    report.fail(
                        "unlock ACEITOU arquivo alterado; itens=${(repository.state.value as? VaultState.Unlocked)?.entries?.size}: ${dump(
                            "tamper-unlock",
                            mutant
                        )}"
                    )
                }
                val byKey = unlockHarness.unlockWithKey(mutant, key)
                if (byKey is UnlockResult.Success) report.fail("unlockWithKey ACEITOU arquivo alterado: ${dump("tamper-key", mutant)}")
            }
        } catch (t: Throwable) {
            report.fail("exceção ${t.javaClass.name}: ${t.message} entrada=${dump("tamper-throw", mutant)}")
        }
    }

    /** Varredura exaustiva: todo bit, todo truncamento, extensões, e cada posição com os 255 outros valores. */
    fun tamperExhaustive(subject: Subject, knownValid: List<ByteArray>, allByteValues: Boolean): Report {
        val report = Report("exaustivo(${subject.name})")
        RepoHarness(subject.argon2).use { restoreHarness ->
            RepoHarness(subject.argon2).use { unlockHarness ->
                val key = VaultFile.unwrapKey(VaultFile.parse(subject.file).header, subject.password.toCharArray(), subject.argon2)
                var flips = 0
                for (byteIndex in subject.file.indices) {
                    for (bit in 0 until 8) {
                        val mutant = subject.file.copyOf().also { it[byteIndex] = (it[byteIndex].toInt() xor (1 shl bit)).toByte() }
                        checkTampered(report, subject, restoreHarness, unlockHarness, key, mutant, deep = true)
                        flips++
                    }
                    if (allByteValues) {
                        for (v in 0..255) {
                            if (v == subject.file[byteIndex].toInt() and 0xFF) continue
                            val mutant = subject.file.copyOf().also { it[byteIndex] = v.toByte() }
                            checkTampered(report, subject, restoreHarness, unlockHarness, key, mutant, deep = false)
                        }
                    }
                }
                for (length in 0 until subject.file.size) {
                    checkTampered(report, subject, restoreHarness, unlockHarness, key, subject.file.copyOf(length), deep = true)
                }
                val fills = byteArrayOf(0, 0xFF.toByte(), 0x41)
                for (extra in 1..64) {
                    for (fill in fills) {
                        val mutant = subject.file + ByteArray(extra) { fill }
                        if (knownValid.none {
                                it.contentEquals(mutant)
                            }
                        ) {
                            checkTampered(report, subject, restoreHarness, unlockHarness, key, mutant, deep = true)
                        }
                    }
                }
                report.notes +=
                    "inversões de 1 bit: $flips (de ${subject.file.size * 8}); truncamentos: ${subject.file.size}; extensões: ${64 * fills.size}" +
                    if (allByteValues) "; todos os 255 valores alternativos por posição" else ""
            }
        }
        return report
    }

    /** O arquivo original tem de continuar abrindo, com o conteúdo esperado (senão a varredura não prova nada). */
    fun baseline(subject: Subject): Report {
        val report = Report("linha-de-base(${subject.name})")
        report.executions++
        RepoHarness(subject.argon2).use { harness ->
            val (result, repository) = harness.restoreWithEntries(subject.file, subject.password)
            if (result !is RestoreResult.Success) report.fail("arquivo original não restaurou: $result")
            if (entriesOf(repository) != subject.expected) report.fail("conteúdo restaurado difere do esperado")
            val (unlocked, opened) = harness.unlock(subject.file, subject.password)
            if (unlocked !is UnlockResult.Success) report.fail("arquivo original não destrancou: $unlocked")
            if (entriesOf(opened) != subject.expected) report.fail("conteúdo destrancado difere do esperado")
        }
        return report
    }

    // ---------------------------------------------------------------- 3. JSON autêntico e hostil

    private class Buf {
        val out = ByteArrayOutputStream()
        fun t(text: String): Buf = also { out.write(text.toByteArray(StandardCharsets.UTF_8)) }
        fun raw(vararg bytes: Int): Buf = also { bytes.forEach(out::write) }
        fun bytes(): ByteArray = out.toByteArray()
    }

    private class JsonFuzzer(private val rnd: SplittableRandom, private val maxBig: Int, private val maxDepth: Int) {
        private val mut = Mutator(rnd)
        private val baseJson: List<ByteArray> = (0..3).map { encodeContent(sampleContent(rnd, it)) }
        private val numbers = listOf(
            "0", "-0", "1", "-1", "2147483647", "2147483648", "-2147483648", "-2147483649", "9223372036854775807",
            "9223372036854775808", "-9223372036854775808", "-9223372036854775809", "1e3", "1E400", "1.5", "1.0", "0x10", "01",
            "+1", ".5", "5.", "NaN", "Infinity", "-Infinity", "1e-400", "0e0", "1".repeat(400), "-" + "9".repeat(30), "3.4e38"
        )
        private val fields =
            listOf("id", "title", "username", "url", "notes", "password", "passwordSince", "rotationDays", "history", "createdAt", "updatedAt")
        private val rawBadUtf8 =
            listOf(
                intArrayOf(0xFF),
                intArrayOf(0xC0, 0x80),
                intArrayOf(0xED, 0xA0, 0x80),
                intArrayOf(0xE2, 0x82),
                intArrayOf(0xF8, 0x88, 0x80, 0x80, 0x80),
                intArrayOf(0x80),
                intArrayOf(0xEF, 0xBB, 0xBF)
            )

        var kind = ""
            private set

        fun payload(): ByteArray = when (rnd.nextInt(12)) {
            0 -> mut.randomBytes(rnd.nextInt(64)).also { kind = "bytes" }
            1, 2, 3 -> mut.mutate(baseJson[rnd.nextInt(baseJson.size)], baseJson).also { kind = "mutação" }
            4 -> deep().also { kind = "profundo" }
            5 -> big().also { kind = "grande" }
            6 -> tokenSoup().also { kind = "fichas" }
            else -> structured().also { kind = "estruturado" }
        }

        private fun pick(vararg options: String) = options[rnd.nextInt(options.size)]

        private fun stringLiteral(b: Buf, closed: Boolean = true) {
            b.t("\"")
            repeat(rnd.nextInt(5)) {
                when (rnd.nextInt(14)) {
                    0 -> b.t("\\ud800")
                    1 -> b.t("\\udc00")
                    2 -> b.t("\\u0000")
                    3 -> b.t("\\x")
                    4 -> b.t("\\u12")
                    5 -> b.t("\\n\\t\\\"\\\\\\/\\b\\f\\r")
                    6 -> b.raw(*rawBadUtf8[rnd.nextInt(rawBadUtf8.size)])
                    7 -> b.t("\uD83D\uDE00 çã \u202E")
                    8 -> b.raw(0)
                    9 -> b.raw('\n'.code)
                    10 -> b.t("\\ud83d\\ude00")
                    11 -> b.t("\\ud83d")
                    else -> b.t("senha${rnd.nextInt(100)}")
                }
            }
            if (closed) b.t("\"")
        }

        fun value(b: Buf, depth: Int) {
            when (rnd.nextInt(if (depth > 3) 6 else 9)) {
                0 -> b.t("null")

                1 -> b.t(pick("true", "false", "tru", "nul", "True"))

                2, 3 -> b.t(numbers[rnd.nextInt(numbers.size)])

                4, 5 -> stringLiteral(b, closed = rnd.nextInt(30) != 0)

                6 -> {
                    b.t("[")
                    repeat(rnd.nextInt(4)) { i ->
                        if (i > 0) b.t(",")
                        value(b, depth + 1)
                    }
                    b.t(pick("]", "]", "]", "", "}"))
                }

                else -> {
                    b.t("{")
                    repeat(rnd.nextInt(4)) { i ->
                        if (i > 0) b.t(",")
                        stringLiteral(b)
                        b.t(":")
                        value(b, depth + 1)
                    }
                    b.t(pick("}", "}", "}", "", "]"))
                }
            }
        }

        private fun typed(b: Buf, field: String) {
            when (field) {
                "passwordSince", "createdAt", "updatedAt" -> b.t(
                    pick("0", "1", "-1", "9223372036854775807", "-9223372036854775808", "1700000000000", "${rnd.nextLong()}")
                )

                "rotationDays" -> b.t(pick("0", "60", "-1", "2147483647", "-2147483648", "3650", "3651", "${rnd.nextInt()}"))

                "history" -> {
                    b.t("[")
                    repeat(rnd.nextInt(4)) { i ->
                        if (i > 0) b.t(",")
                        b.t("{")
                        listOf("password", "since", "until").forEachIndexed { k, f ->
                            if (rnd.nextInt(12) == 0) return@forEachIndexed
                            if (k > 0) b.t(",")
                            b.t("\"$f\":")
                            if (rnd.nextInt(6) ==
                                0
                            ) {
                                value(b, 2)
                            } else if (f ==
                                "password"
                            ) {
                                stringLiteral(b)
                            } else {
                                b.t(pick("0", "9223372036854775807", "-9223372036854775808", "5"))
                            }
                        }
                        b.t("}")
                    }
                    b.t("]")
                }

                else -> stringLiteral(b)
            }
        }

        private fun entry(b: Buf, ids: MutableList<String>) {
            b.t("{")
            var first = true
            for (field in fields) {
                if (rnd.nextInt(14) == 0) continue
                repeat(if (rnd.nextInt(25) == 0) 2 else 1) {
                    if (!first) b.t(",")
                    first = false
                    b.t("\"").t(if (rnd.nextInt(30) == 0) field.uppercase() else field).t("\":")
                    if (field == "id") {
                        val id = if (ids.isNotEmpty() && rnd.nextInt(10) == 0) ids[rnd.nextInt(ids.size)] else "e${rnd.nextInt(1_000_000)}"
                        ids += id
                        b.t("\"$id\"")
                    } else if (rnd.nextInt(5) == 0) {
                        value(b, 1)
                    } else {
                        typed(b, field)
                    }
                }
            }
            if (rnd.nextInt(10) == 0) {
                b.t(",\"extra").t(rnd.nextInt(5).toString()).t("\":")
                value(b, 1)
            }
            b.t("}")
        }

        private fun structured(): ByteArray {
            val b = Buf()
            if (rnd.nextInt(14) == 0) {
                value(b, 0)
                return b.bytes()
            }
            b.t("{")
            var first = true
            if (rnd.nextInt(6) != 0) {
                first = false
                b.t("\"schemaVersion\":")
                b.t(
                    pick("1", "1", "1", "0", "-1", "2", "2147483647", "2147483648", "99999999999", "\"1\"", "null", "1.0", "1.5", "true", "[]", "{}", "1e0", "-0")
                )
            }
            if (rnd.nextInt(14) != 0) {
                if (!first) b.t(",")
                first = false
                b.t("\"entries\":")
                if (rnd.nextInt(8) == 0) {
                    value(b, 0)
                } else {
                    val ids = mutableListOf<String>()
                    b.t("[")
                    repeat(rnd.nextInt(5)) { i ->
                        if (i > 0) b.t(",")
                        entry(b, ids)
                    }
                    b.t(pick("]", "]", "]", "]", ""))
                }
            }
            if (rnd.nextInt(10) == 0) {
                if (!first) b.t(",")
                b.t("\"schemaVersion\":").t(pick("1", "2", "0", "\"x\""))
            }
            if (rnd.nextInt(8) == 0) {
                if (!first) b.t(",")
                b.t("\"desconhecido\":")
                value(b, 0)
            }
            b.t(pick("}", "}", "}", "}", "", "}}", "}garbage"))
            return b.bytes()
        }

        private fun deep(): ByteArray {
            val depth = 1 + rnd.nextInt(maxDepth)
            val b = Buf()
            val kind = rnd.nextInt(4)
            val closed = rnd.nextInt(3) != 0
            when (kind) {
                0 -> {
                    b.t("[".repeat(depth))
                    if (closed) b.t("]".repeat(depth))
                }

                1 -> {
                    b.t("{\"a\":".repeat(depth)).t("0")
                    if (closed) b.t("}".repeat(depth))
                }

                2 -> {
                    b.t("{\"entries\":[],\"x\":").t("[".repeat(depth))
                    if (closed) b.t("]".repeat(depth))
                    b.t("}")
                }

                else -> {
                    b.t("{\"entries\":[{\"id\":\"a\",\"title\":").t("[".repeat(depth))
                    if (closed) b.t("]".repeat(depth))
                    b.t("}]}")
                }
            }
            return b.bytes()
        }

        private fun big(): ByteArray {
            val size = 1 + rnd.nextInt(maxBig)
            val b = Buf()
            when (rnd.nextInt(4)) {
                0 -> b.t(
                    "{\"entries\":[{\"id\":\"a\",\"title\":\""
                ).t("x".repeat(size)).t("\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}]}")

                1 -> {
                    b.t("{\"entries\":[")
                    repeat(size / 40 + 1) { i ->
                        if (i >
                            0
                        ) {
                            b.t(",")
                        }
                        b.t("{\"id\":\"i$i\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}")
                    }
                    b.t("]}")
                }

                2 -> {
                    b.t(
                        "{\"entries\":[{\"id\":\"a\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1,\"history\":["
                    )
                    repeat(size / 30 + 1) { i ->
                        if (i > 0) b.t(",")
                        b.t("{\"password\":\"p$i\",\"since\":1,\"until\":2}")
                    }
                    b.t("]}]}")
                }

                else -> b.t("{\"entries\":[],\"x\":\"").t("\\u00e9".repeat(size / 6 + 1)).t("\"}")
            }
            return b.bytes()
        }

        private fun tokenSoup(): ByteArray {
            val tokens =
                listOf("{", "}", "[", "]", ",", ":", "\"entries\"", "\"schemaVersion\"", "1", "null", "\"id\"", "\"a\"", "true", "\\", "\"", " ", "\n", "\u0000", "//", "/*", "e", "-")
            val b = Buf()
            repeat(1 + rnd.nextInt(60)) { b.t(tokens[rnd.nextInt(tokens.size)]) }
            return b.bytes()
        }
    }

    private fun hasSurrogates(entries: List<VaultEntry>): Boolean = entries.any { e ->
        (listOf(e.id, e.title, e.username, e.url, e.notes, e.password) + e.history.map { it.password })
            .any { s -> s.any { c -> Character.isSurrogate(c) } && !s.isWellFormedUtf16() }
    }

    private fun String.isWellFormedUtf16(): Boolean {
        var i = 0
        while (i < length) {
            val c = this[i]
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(this[i + 1])) return false
                i += 2
            } else if (Character.isLowSurrogate(c)) {
                return false
            } else {
                i++
            }
        }
        return true
    }

    /** Mexe em tudo o que a interface faz com um item, atrás de exceções (estouro, índice, require). */
    private fun exerciseModel(entries: List<VaultEntry>, rnd: SplittableRandom) {
        for (e in entries) {
            e.toString()
            e.hashCode()
            e.expiresAt
            val nows =
                longArrayOf(
                    0,
                    Long.MIN_VALUE,
                    Long.MAX_VALUE,
                    e.passwordSince,
                    e.createdAt,
                    e.updatedAt,
                    rnd.nextLong(),
                    System.currentTimeMillis()
                )
            for (now in nows) {
                e.expiry(now)
                e.withNewPassword(e.password + "x", now)
            }
            e.reuseOf(e.password)
            e.reuseOf("")
            e.history.take(50).forEach {
                e.reuseOf(it.password)
                it.toString()
            }
            e.allPasswords
            e.copy(title = e.title + "!")
        }
    }

    /**
     * Propriedade: um JSON autêntico (selado com chave conhecida), por pior que seja, só produz
     * `RestoreResult.*`; se aceito, o modelo não lança, e o que foi aceito pode ser regravado e reaberto.
     */
    fun hostileJson(seed: Long, budget: Budget, maxBig: Int, maxDepth: Int): Report {
        val report = Report("json-hostil")
        val rnd = SplittableRandom(seed)
        val fuzzer = JsonFuzzer(rnd, maxBig, maxDepth)
        val argon2 = FuzzArgon2()
        val password = "senha-de-teste-do-fuzz"
        val random = SecureRandom()
        val created = VaultFile.newHeader(password.toCharArray(), FAST_PARAMS, random, argon2)
        val counts = HashMap<String, Long>()
        val slowest = HashMap<String, Long>()
        RepoHarness(argon2).use { harness ->
            while (budget.next()) {
                val payload = fuzzer.payload()
                report.executions++
                val file = VaultFile.seal(created.header, created.vaultKey, payload, random)
                val t0 = System.nanoTime()
                try {
                    val (result, repository) = harness.restoreWithEntries(file, password)
                    counts.merge(result.javaClass.simpleName, 1, Long::plus)
                    if (result is RestoreResult.Success) {
                        val entries = entriesOf(repository) ?: error("Success sem estado Unlocked")
                        if (entries.size != result.entryCount) error("entryCount inconsistente")
                        exerciseModel(entries, rnd)
                        val exported = runBlocking { repository.exportBackup() }
                        val (again, second) = harness.restoreWithEntries(exported, password)
                        if (again !is RestoreResult.Success) {
                            report.fail("conteúdo aceito não reabre depois de regravado ($again): payload=${dump("json-reabrir", payload)}")
                        } else if (!hasSurrogates(entries) && entriesOf(second) != entries) {
                            report.fail("regravar e reabrir mudou o conteúdo: payload=${dump("json-roundtrip", payload)}")
                        }
                    }
                } catch (t: Throwable) {
                    report.fail("exceção ${t.javaClass.name}: ${t.message?.take(200)} payload=${dump("json", payload)}")
                }
                slowest.merge(fuzzer.kind, System.nanoTime() - t0, ::maxOf)
            }
        }
        report.notes += "resultados: $counts"
        report.notes += "maior tempo por tipo de entrada (ms): ${slowest.mapValues { it.value / 1_000_000 }}"
        return report
    }

    // ---------------------------------------------------------------- 4. codificação da senha

    private class SpyArgon2 : Argon2idFunction {
        var last = ByteArray(0)
        override fun hash(password: ByteArray, salt: ByteArray, params: KdfParams, outputBytes: Int): ByteArray {
            last = password.copyOf()
            return ByteArray(outputBytes)
        }
    }

    private fun referenceEncoding(password: CharArray): ByteArray {
        val normalized = if (password.all {
                it.code < 128
            }
        ) {
            String(password)
        } else {
            Normalizer.normalize(String(password), Normalizer.Form.NFKC)
        }
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < normalized.length) {
            val c = normalized[i]
            if (Character.isHighSurrogate(c) && i + 1 < normalized.length && Character.isLowSurrogate(normalized[i + 1])) {
                out.write(normalized.substring(i, i + 2).toByteArray(StandardCharsets.UTF_8))
                i += 2
            } else if (Character.isSurrogate(c)) {
                out.write(byteArrayOf(0xEF.toByte(), 0xBF.toByte(), 0xBD.toByte()))
                i++
            } else {
                out.write(c.toString().toByteArray(StandardCharsets.UTF_8))
                i++
            }
        }
        return out.toByteArray()
    }

    /** Propriedade: `deriveKey` nunca lança, é determinístico, não altera a entrada e codifica como o modelo de referência. */
    fun passwordEncoding(seed: Long, budget: Budget, maxChars: Int): Report {
        val report = Report("senha-utf8")
        val rnd = SplittableRandom(seed)
        val spy = SpyArgon2()
        val salt = ByteArray(16)
        val alphabets = listOf(
            "abcXYZ019 !@#", "ãõçÇéÉ", "\u0301\u0300\u0327", "\uD83D\uDE00\uD83D\uDC4D", "\uD83D", "\uDE00", "\uD800\uDC00\uDBFF\uDFFF", "\uFB01\u2460\u338FÅ\u212B", "\u0000\u0001\uFFFE\uFFFF\uFFFD",
            "\uD55C\uAD6D\uC5B4\u65E5\u672C\u8A9E\u4E2D\u6587", "\u05D0\u05D1\u05D2\u202Eabc", "\u1100\u1161\u11A8", "\uFB01\uFF21Å"
        )
        while (budget.next()) {
            val length = if (rnd.nextInt(50) == 0) rnd.nextInt(maxChars + 1) else rnd.nextInt(40)
            val alphabet = alphabets[rnd.nextInt(alphabets.size)]
            val password = CharArray(length) {
                when (rnd.nextInt(5)) {
                    0 -> rnd.nextInt(0x10000).toChar()
                    1 -> (0xD800 + rnd.nextInt(0x800)).toChar()
                    else -> alphabet[rnd.nextInt(alphabet.length)]
                }
            }
            val copy = password.copyOf()
            report.executions++
            try {
                val key1 = PasswordKdf.deriveKey(password, salt, FAST_PARAMS, spy)
                val bytes1 = spy.last
                val key2 = PasswordKdf.deriveKey(password, salt, FAST_PARAMS, spy)
                if (!bytes1.contentEquals(spy.last) ||
                    !key1.contentEquals(key2)
                ) {
                    report.fail("não determinístico: ${units(String(password), 100)}")
                }
                if (!password.contentEquals(copy)) report.fail("alterou o CharArray de entrada")
                val expected = referenceEncoding(password)
                if (!bytes1.contentEquals(
                        expected
                    )
                ) {
                    report.fail(
                        "codificação difere da referência: entrada(UTF-16BE)=${units(
                            String(password),
                            100
                        )} obtido=${bytes1.hex(100)} esperado=${expected.hex(100)}"
                    )
                }
                if (!String(
                        bytes1,
                        StandardCharsets.UTF_8
                    ).toByteArray(StandardCharsets.UTF_8).contentEquals(bytes1)
                ) {
                    report.fail("saída não é UTF-8 válido")
                }
            } catch (t: Throwable) {
                report.fail("exceção ${t.javaClass.name}: ${t.message} entrada(UTF-16BE)=${units(String(password), 100)}")
            }
        }
        return report
    }

    // ---------------------------------------------------------------- 5. gerador

    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val AMBIGUOUS = "O0oIl1"

    private const val AUTOMATIC_WORD_RUNS = 20_000

    /** O que vale para toda senha com palavras: só ASCII visível, tipo desligado ausente e tipo ligado presente. */
    private fun checkWordPassword(report: Report, password: String, spec: WordPasswordSpec, label: String) {
        val symbols = PasswordGenerator.SYMBOLS
        if (password.any { it.code > 126 || it.code < 33 }) report.fail("caractere não imprimível/ASCII em '$password'")
        if (password.any { !it.isLetterOrDigit() && it !in symbols }) report.fail("símbolo fora da lista em '$password'")
        if (!spec.digits && password.any { it in DIGITS }) report.fail("dígito com números desligados: '$password' $label")
        if (!spec.symbols && password.any { it in symbols }) report.fail("símbolo com símbolos desligados: '$password' $label")
        if (!spec.uppercase && password.any { it in UPPER }) report.fail("maiúscula com maiúsculas desligadas: '$password' $label")
        if (!spec.lowercase && password.any { it in LOWER }) report.fail("minúscula com minúsculas desligadas: '$password' $label")
        if (spec.digits && password.none { it in DIGITS }) report.fail("sem dígito com números ligados: '$password' $label")
        if (spec.symbols && password.none { it in symbols }) report.fail("sem símbolo com símbolos ligados: '$password' $label")
        if (spec.uppercase && password.none { it in UPPER }) report.fail("sem maiúscula com maiúsculas ligadas: '$password' $label")
        if (spec.lowercase && password.none { it in LOWER }) report.fail("sem minúscula com minúsculas ligadas: '$password' $label")
    }

    /** Propriedade: respeita as opções e o tamanho; só lança `IllegalArgumentException` fora do contrato. */
    fun generator(seed: Long, budget: Budget, hugeWord: Int): Report {
        val report = Report("gerador")
        val rnd = SplittableRandom(seed)
        val generator = PasswordGenerator(java.util.Random(seed))
        val symbols = PasswordGenerator.SYMBOLS
        // Todas as combinações do gerador aleatório, em todos os tamanhos válidos.
        for (mask in 0 until 32) {
            val spec0 =
                RandomPasswordSpec(
                    length = 8,
                    uppercase = mask and 1 != 0,
                    lowercase = mask and 2 != 0,
                    digits = mask and 4 != 0,
                    symbols =
                        mask and 8 != 0,
                    avoidAmbiguous = mask and 16 != 0
                )
            for (length in listOf(-1, 0, 1, 7, 8, 9, 20, 63, 64, 65, 1000, Int.MAX_VALUE)) {
                val spec = spec0.copy(length = length)
                report.executions++
                val valid = spec.enabledClasses > 0 && length in spec.enabledClasses..RandomPasswordSpec.MAX_LENGTH
                try {
                    repeat(if (valid) 20 else 1) {
                        val password = generator.random(spec)
                        if (!valid) report.fail("aceitou especificação inválida $spec")
                        if (password.length != length) report.fail("tamanho ${password.length} != $length para $spec")
                        val allowed = buildString {
                            if (spec.uppercase) append(UPPER)
                            if (spec.lowercase) append(LOWER)
                            if (spec.digits) append(DIGITS)
                            if (spec.symbols) append(symbols)
                        }.filter { !spec.avoidAmbiguous || it !in AMBIGUOUS }
                        if (password.any { it !in allowed }) report.fail("caractere fora das opções em '$password' para $spec")
                        if (spec.uppercase && password.none { it in UPPER }) report.fail("sem maiúscula em '$password' para $spec")
                        if (spec.lowercase && password.none { it in LOWER }) report.fail("sem minúscula em '$password' para $spec")
                        if (spec.digits && password.none { it in DIGITS }) report.fail("sem dígito em '$password' para $spec")
                        if (spec.symbols && password.none { it in symbols }) report.fail("sem símbolo em '$password' para $spec")
                    }
                } catch (_: IllegalArgumentException) {
                    if (valid) report.fail("recusou especificação válida $spec")
                } catch (t: Throwable) {
                    report.fail("exceção fora do contrato ${t.javaClass.name} para $spec")
                }
            }
        }
        val alphabets =
            listOf("abc", "ÁÉÍ çã", "123", "!!!@@@", "\uD83D\uDE00", "\uD83D", "\u0301", "meu cachorro", "Rua 123", "O0oIl1", "\u03B1\u03B2\u03B3", "\u0000\n\t ", "ß", "\uFB01", "\u0130", "DANIEL", "x")
        val words =
            mutableListOf(
                "", " ", "!!!", "\uD83D\uDE00\uD83D\uDE00", "123", "0", "ç", "a", "ab", "Daniel",
                "x".repeat(
                    hugeWord
                ),
                "9".repeat(hugeWord), "ab ".repeat(hugeWord / 3 + 1), "\u0301".repeat(hugeWord), "\uD83D".repeat(hugeWord)
            )
        while (budget.next()) {
            val word = if (words.isNotEmpty() && rnd.nextInt(64) == 0) {
                words[rnd.nextInt(words.size)]
            } else {
                val a = alphabets[rnd.nextInt(alphabets.size)]
                buildString {
                    repeat(rnd.nextInt(40)) {
                        append(
                            if (rnd.nextInt(6) ==
                                0
                            ) {
                                rnd.nextInt(0x10000).toChar()
                            } else {
                                a[rnd.nextInt(a.length)]
                            }
                        )
                    }
                }
            }
            val difficulty = Difficulty.entries[rnd.nextInt(4)]
            val tuning = WordTuning(uppercase = rnd.nextBoolean(), digits = rnd.nextBoolean(), symbols = rnd.nextBoolean())
            val spec = WordPasswordSpec.preset(WordStrategy.CUSTOM, difficulty, tuning, word)
            report.executions++
            try {
                val password = generator.words(spec)?.value
                val base = PasswordGenerator.customWords(word, keepDigits = spec.digits)
                if (password == null) {
                    if (base.isNotEmpty()) report.fail("devolveu null com palavra aproveitável: ${units(word, 40)} $spec")
                    continue
                }
                if (base.isEmpty()) report.fail("gerou senha sem palavra aproveitável: $spec")
                val filler = when (difficulty) {
                    Difficulty.EASY -> 5
                    Difficulty.MEDIUM -> 8
                    Difficulty.HARD -> 11
                    Difficulty.EXTREME -> 19
                }
                val expected = base.sumOf { it.length } + filler
                if (base.sumOf { it.length } > PasswordGenerator.MAX_WORD_LENGTH || password.length != expected) {
                    report.fail("tamanho ${password.length} diferente de $expected (palavras + reforço): '$password' $spec")
                }
                checkWordPassword(report, password, spec, "$difficulty")
            } catch (t: Throwable) {
                report.fail("exceção ${t.javaClass.name}: ${t.message?.take(100)} para $spec palavra(UTF-16BE)=${units(word, 40)}")
            }
        }
        // Os modos em que o app escolhe as palavras: toda combinação de opções, em todos os níveis.
        val automatic = WordStrategy.entries.filter { it != WordStrategy.CUSTOM }
        repeat(AUTOMATIC_WORD_RUNS) {
            val strategy = automatic[rnd.nextInt(automatic.size)]
            val lowercase = rnd.nextBoolean()
            val counts = strategy.wordCounts!!
            val tuning = WordTuning(
                // Sem maiúsculas nem minúsculas não há palavra: uma das duas fica sempre ligada.
                uppercase = !lowercase || rnd.nextBoolean(),
                lowercase = lowercase,
                digits = rnd.nextBoolean(),
                symbols = rnd.nextBoolean(),
                wordCount = if (rnd.nextBoolean()) counts.first + rnd.nextInt(counts.last - counts.first + 1) else null,
                separator = Separator.entries[rnd.nextInt(Separator.entries.size)],
                placement = Placement.entries[rnd.nextInt(Placement.entries.size)],
                substitution = Substitution.entries[rnd.nextInt(Substitution.entries.size)]
            )
            val spec = WordPasswordSpec.preset(strategy, Difficulty.entries[rnd.nextInt(4)], tuning)
            report.executions++
            try {
                val generated = generator.words(spec)
                if (generated == null) {
                    report.fail("modo automático devolveu null: $strategy $spec")
                } else {
                    if (!(generated.entropyBits > 0.0) ||
                        generated.entropyBits.isInfinite()
                    ) {
                        report.fail("entropia ${generated.entropyBits}: $strategy $spec")
                    }
                    checkWordPassword(report, generated.value, spec, "$strategy")
                }
            } catch (t: Throwable) {
                report.fail("exceção ${t.javaClass.name}: ${t.message?.take(100)} para $strategy $spec")
            }
        }
        // `suggestions`: contagens fora do comum não podem travar nem lançar.
        for (count in listOf(Int.MIN_VALUE, -1, 0, 1, 5, 20)) {
            report.executions++
            try {
                val found = generator.suggestions(count) { generator.random(RandomPasswordSpec(16)) }
                if (count <= 0 && found.isNotEmpty()) report.fail("suggestions($count) devolveu ${found.size}")
                if (found.size > maxOf(count, 0)) report.fail("suggestions($count) devolveu ${found.size} a mais")
            } catch (t: Throwable) {
                report.fail("suggestions($count) lançou ${t.javaClass.name}")
            }
        }
        return report
    }

    // ---------------------------------------------------------------- 7. senha com surrogate solto no item

    /**
     * Propriedade (caminho real: `create` + `addEntry` + `unlock`): o texto de um item, depois de
     * gravado e reaberto, é o mesmo que o repositório devolveu ao gravar. O que está na tela nunca
     * difere do que está em disco. Texto que tem forma em UTF-8
     * volta idêntico ao digitado; surrogate solto (que não tem) volta trocado por U+FFFD, já na
     * resposta do `addEntry`.
     */
    fun entryTextRoundTrip(seed: Long, budget: Budget): Report {
        val report = Report("item-ida-e-volta")
        val rnd = SplittableRandom(seed)
        val argon2 = FuzzArgon2()
        val pieces = listOf("a", "Z", "9", "#", " ", "ç", "\uD83D\uDE00", "\uD83D", "\uDE00", "\u0000", "\u202E", "\uFFFD", "\uFFFF", "\n")
        RepoHarness(argon2).use { harness ->
            while (budget.next()) {
                val password = buildString { repeat(1 + rnd.nextInt(12)) { append(pieces[rnd.nextInt(pieces.size)]) } }
                report.executions++
                try {
                    val repository = harness.newRepository()
                    Files.deleteIfExists(harness.dir.resolve("vault.sgl"))
                    Files.deleteIfExists(harness.dir.resolve("vault.bak"))
                    val shown = runBlocking {
                        repository.create("mestra".toCharArray())
                        repository.addEntry(EntryDetails(title = "item"), password).password
                    }
                    val (result, reopened) = harness.unlock(Files.readAllBytes(harness.dir.resolve("vault.sgl")), "mestra")
                    val stored = entriesOf(reopened)?.singleOrNull()?.password
                    if (result !is UnlockResult.Success || stored != shown) {
                        report.fail(
                            "o disco difere da tela: entrada(UTF-16BE)=${units(password)} tela=${units(shown)} disco=${stored?.let {
                                units(it)
                            }}"
                        )
                    }
                    if (shown !=
                        password.wellFormed()
                    ) {
                        report.fail("texto alterado além dos surrogates soltos: entrada=${units(password)} tela=${units(shown)}")
                    }
                } catch (t: Throwable) {
                    report.fail("exceção ${t.javaClass.name}: ${t.message}")
                }
            }
        }
        return report
    }
}

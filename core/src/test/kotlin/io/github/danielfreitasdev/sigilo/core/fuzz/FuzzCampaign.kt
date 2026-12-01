@file:Suppress("ktlint:standard:max-line-length")

package io.github.danielfreitasdev.sigilo.core.fuzz

import io.github.danielfreitasdev.sigilo.core.crypto.Argon2idFunction
import io.github.danielfreitasdev.sigilo.core.crypto.PasswordKdf
import io.github.danielfreitasdev.sigilo.core.strength.StrengthEstimator
import java.nio.file.Path
import java.util.SplittableRandom
import kotlin.system.exitProcess

/**
 * Campanha longa, fora da suíte: `java -cp <classpath de teste> io.github.danielfreitasdev.sigilo.core.fuzz.FuzzCampaignKt
 * <alvo> <segundos> <semente> [pastaDeFalhas]`.
 * Alvos: parse, parse-large, tamper, exhaustive, json, kdf, generator, roundtrip, strength.
 */
fun main(args: Array<String>) {
    val target = args[0]
    val seconds = args.getOrElse(1) { "60" }.toLong()
    val seed = args.getOrElse(2) { "1" }.toLong()
    args.getOrNull(3)?.let { FuzzTargets.failDir = Path.of(it) }
    val budget = Budget(Long.MAX_VALUE, seconds * 1000)
    val started = System.nanoTime()
    val reports = when (target) {
        "parse" -> listOf(FuzzTargets.parse(seed, budget, FuzzSubjects().parserSeeds))

        "parse-large" -> listOf(FuzzTargets.parseLarge(256 * 1024 * 1024, FuzzSubjects().fixtureBytes))

        "exhaustive" -> FuzzSubjects().let { s ->
            listOf(
                FuzzTargets.tamperExhaustive(s.fixture, s.knownValid, allByteValues = true),
                FuzzTargets.tamperExhaustive(s.own, s.knownValid, allByteValues = true)
            )
        }

        "tamper" -> FuzzSubjects().let { s ->
            listOf(
                FuzzTargets.tamper(seed, Budget(Long.MAX_VALUE, seconds * 500), s.own, s.donors, s.knownValid),
                FuzzTargets.tamper(seed + 1, Budget(Long.MAX_VALUE, seconds * 500), s.fixture, s.donors, s.knownValid)
            )
        }

        "json" -> listOf(FuzzTargets.hostileJson(seed, budget, maxBig = 4_000_000, maxDepth = 400_000))

        "jsonfast" -> listOf(FuzzTargets.hostileJson(seed, budget, maxBig = 20_000, maxDepth = 3_000))

        "kdf" -> listOf(FuzzTargets.passwordEncoding(seed, budget, maxChars = 200_000))

        "generator" -> listOf(FuzzTargets.generator(seed, budget, hugeWord = 2_000_000))

        "roundtrip" -> listOf(FuzzTargets.entryTextRoundTrip(seed, budget))

        "strength" -> listOf(strengthReport(seed))

        "bigprobe" -> listOf(bigProbe())

        "wordprobe" -> listOf(wordProbe())

        "real" -> {
            // Amostra com o Argon2id REAL (Bouncy Castle, parâmetros mínimos): nenhum dublê no caminho.
            val real = io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
            val a = sealNew("senha-real-A", sampleContent(SplittableRandom(seed), 3), real)
            val b = sealNew("senha-real-A", sampleContent(SplittableRandom(seed + 1), 2), real)
            val subject = FuzzTargets.Subject("argon2-real", a.file, a.password, real, a.content.entries)
            listOf(FuzzTargets.baseline(subject), FuzzTargets.tamper(seed, budget, subject, listOf(b.file), listOf(a.file, b.file)))
        }

        "leet" -> listOf(leetProbe(seed))

        "memprobe" -> listOf(memProbe(seed.toInt()))

        else -> error("alvo desconhecido: $target")
    }
    val elapsed = (System.nanoTime() - started) / 1_000_000_000.0
    reports.forEach { println("[%.1fs seed=%d] %s".format(elapsed, seed, it.summary())) }
    exitProcess(if (reports.any { it.failures.isNotEmpty() }) 1 else 0)
}

/** Tempo de uma chamada em ms; passando de [limitMs] a chamada é abandonada (thread daemon) e devolve -[limitMs]. */
private fun timed(estimator: StrengthEstimator, text: String, related: List<String> = emptyList(), limitMs: Long = 20_000): Double {
    val box = java.util.concurrent.atomic.AtomicLong(-1)
    val worker = Thread {
        val t0 = System.nanoTime()
        estimator.estimate(text, related)
        box.set(System.nanoTime() - t0)
    }
    worker.isDaemon = true
    worker.start()
    worker.join(limitMs)
    return if (box.get() < 0) -limitMs.toDouble() else box.get() / 1e6
}

private fun strengthReport(seed: Long): Report {
    val report = Report("força")
    val estimator = StrengthEstimator()
    repeat(5) { timed(estimator, "Aquecimento#$it-cachorro") }
    val rnd = SplittableRandom(seed)
    val patterns = linkedMapOf<String, (Int) -> String>(
        "aleatória ASCII" to { n -> String(CharArray(n) { (33 + rnd.nextInt(94)).toChar() }) },
        "só 'a'" to { n -> "a".repeat(n) },
        "'ab' repetido" to { n -> "ab".repeat(n / 2 + 1).take(n) },
        "dígitos em sequência" to { n -> "1234567890".repeat(n / 10 + 1).take(n) },
        "alfabeto" to { n -> "abcdefghijklmnopqrstuvwxyz".repeat(n / 26 + 1).take(n) },
        "teclado qwerty" to { n -> "qwertyuiopasdfghjklzxcvbnm".repeat(n / 26 + 1).take(n) },
        "palavras comuns" to { n -> "passwordcachorrodragonsunshine".repeat(n / 30 + 1).take(n) },
        "datas" to { n -> "12/05/1990".repeat(n / 10 + 1).take(n) },
        "acentuada" to { n -> "ção".repeat(n / 3 + 1).take(n) },
        "marcas combinantes" to { n -> "\u0301".repeat(n) },
        "emoji" to { n -> "\uD83D\uDE00".repeat(n / 2 + 1).take(n) },
        "leet de palavra" to { n -> "p@ssw0rdC4ch0rr0".repeat(n / 16 + 1).take(n) }
    )
    val sizes = listOf(10, 50, 100, 101, 1_000, 10_000, 100_000, 1_000_000)
    for ((name, make) in patterns) {
        val row = sizes.joinToString(" ") { n ->
            val text = make(n)
            val ms = (0 until if (n <= 1000) 5 else 2).minOf { timed(estimator, text) }
            report.executions++
            if (ms < 0) "%d:>%.0fms".format(n, -ms) else "%d:%.1fms".format(n, ms)
        }
        report.notes += "$name -> $row"
    }
    // Pior caso dentro do corte de 100 caracteres: busca aleatória + escalada por mutação.
    val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789!@#\$%&*çãé"
    fun randomText() = String(CharArray(100) { alphabet[rnd.nextInt(alphabet.length)] })
    var worst = 0.0
    var worstText = ""
    var current = randomText()
    var slowCall = false
    repeat(300) {
        if (slowCall) return@repeat
        val candidate = if (it % 7 == 0) {
            randomText()
        } else {
            current.toCharArray().also { c ->
                repeat(1 + rnd.nextInt(3)) { c[rnd.nextInt(100)] = alphabet[rnd.nextInt(alphabet.length)] }
            }.concatToString()
        }
        val ms = timed(estimator, candidate, limitMs = 5_000)
        report.executions++
        if (ms > 3_000 || ms < 0) slowCall = true
        if (ms > worst) {
            worst = ms
            worstText = candidate
            current = candidate
        }
    }
    report.notes +=
        "pior tempo achado com 100 caracteres (até 300 tentativas, parando na primeira acima de 3 s): %.1f ms; texto %s".format(
            worst,
            worstText
        )
    for (count in listOf(10, 100, 1_000, 10_000)) {
        val related = (1..count).map { "relacionada$it" + "x".repeat(30) }
        report.notes += "palavras relacionadas: $count -> %.1f ms".format(timed(estimator, "Senha#Forte-12345", related))
    }
    report.notes +=
        "uma palavra relacionada de 1 MB -> %.1f ms".format(timed(estimator, "Senha#Forte-12345", listOf("x".repeat(1_000_000))))
    report.notes +=
        "relacionada de 1 MB só de letras e espaços -> %.1f ms".format(
            timed(estimator, "Senha#Forte-12345", listOf("palavra nome ".repeat(80_000)))
        )
    return report
}

/** Mede o custo de abrir um conteúdo autêntico e grande, por forma de inflar o arquivo. */
private fun bigProbe(): Report {
    val report = Report("conteúdo-grande")
    val argon2 = FuzzArgon2()
    val random = java.security.SecureRandom()
    val created = io.github.danielfreitasdev.sigilo.core.crypto.VaultFile.newHeader("p".toCharArray(), FAST_PARAMS, random, argon2)
    val entry = "{\"id\":\"i%d\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}"
    val shapes = linkedMapOf<String, (Int) -> String>(
        "um título enorme" to
            { n ->
                "{\"entries\":[{\"id\":\"a\",\"title\":\"" + "x".repeat(n) +
                    "\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}]}"
            },
        "muitos itens" to { n -> "{\"entries\":[" + (0 until n / 100).joinToString(",") { entry.format(it) } + "]}" },
        "histórico enorme" to { n ->
            "{\"entries\":[{\"id\":\"a\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1,\"history\":[" +
                (0 until n / 40).joinToString(",") { "{\"password\":\"p$it\",\"since\":1,\"until\":2}" } + "]}]}"
        },
        "chave desconhecida enorme" to { n -> "{\"entries\":[],\"x\":\"" + "\\u00e9".repeat(n / 6) + "\"}" },
        "aninhamento" to { n -> "{\"entries\":[],\"x\":" + "[".repeat(n / 2) + "]".repeat(n / 2) + "}" }
    )
    RepoHarness(argon2).use { harness ->
        for ((name, make) in shapes) {
            for (n in listOf(100_000, 400_000, 1_600_000)) {
                val payload = make(n).toByteArray()
                val file = io.github.danielfreitasdev.sigilo.core.crypto.VaultFile.seal(created.header, created.vaultKey, payload, random)
                val t0 = System.nanoTime()
                val (result, repository) = harness.restoreWithEntries(file, "p")
                val restoreMs = (System.nanoTime() - t0) / 1_000_000
                var exportMs = -1L
                if (result is io.github.danielfreitasdev.sigilo.core.vault.RestoreResult.Success) {
                    val t1 = System.nanoTime()
                    kotlinx.coroutines.runBlocking { repository.exportBackup() }
                    exportMs = (System.nanoTime() - t1) / 1_000_000
                }
                report.executions++
                report.notes +=
                    "$name, ${payload.size} bytes de JSON -> restore ${result.javaClass.simpleName} em $restoreMs ms; exportar $exportMs ms"
            }
        }
    }
    return report
}

/** Tempo de `words` e do derivador da senha mestra para entradas enormes (a interface limita o campo; o núcleo não). */
private fun wordProbe(): Report {
    val report = Report("palavra-enorme")
    val generator = io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator(java.util.Random(1))
    val shapes = linkedMapOf<String, (Int) -> String>(
        "só letras" to { n -> "x".repeat(n) },
        "só dígitos" to { n -> "9".repeat(n) },
        "palavras separadas" to { n -> "ab ".repeat(n / 3) },
        "marcas combinantes" to { n -> "\u0301".repeat(n) },
        "surrogate solto" to { n -> 0xD83D.toChar().toString().repeat(n) },
        "letras acentuadas" to { n -> "ção".repeat(n / 3) },
        "símbolos" to { n -> "!@#".repeat(n / 3) }
    )
    val spy = Argon2idFunction { pw, _, _, out -> ByteArray(out).also { it[0] = pw.size.toByte() } }
    for ((name, make) in shapes) {
        for (n in listOf(10_000, 100_000, 1_000_000, 10_000_000)) {
            val word = make(n)
            val spec = io.github.danielfreitasdev.sigilo.core.generator.WordPasswordSpec.preset(
                io.github.danielfreitasdev.sigilo.core.generator.WordStrategy.CUSTOM,
                io.github.danielfreitasdev.sigilo.core.generator.Difficulty.EXTREME,
                customText = word
            )
            val t0 = System.nanoTime()
            val result = generator.words(spec)?.value
            val ms = (System.nanoTime() - t0) / 1_000_000
            val t1 = System.nanoTime()
            PasswordKdf.deriveKey(word.toCharArray(), ByteArray(16), FAST_PARAMS, spy)
            val kdfMs = (System.nanoTime() - t1) / 1_000_000
            report.executions++
            report.notes += "$name, $n caracteres -> words ${result?.length} chars em $ms ms; PasswordKdf.deriveKey $kdfMs ms"
        }
    }
    return report
}

/**
 * Arquivo de 16 MiB (o limite de leitura do app ao restaurar) com conteúdo autêntico de forma
 * `shape`; rode com `-Xmx` pequeno para achar a memória que a restauração pede.
 */
private fun memProbe(shape: Int): Report {
    val report = Report("memória-16MiB")
    val total = 16 * 1024 * 1024 - 400
    val entry = "{\"id\":\"i%d\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}"
    val (name, json) = when (shape) {
        0 -> "itens mínimos" to run {
            val b = StringBuilder("{\"entries\":[")
            var i = 0
            while (b.length < total - 200) {
                if (i > 0) b.append(',')
                b.append(entry.format(i++))
            }
            b.append("]}").toString()
        }

        1 -> "números numa chave desconhecida" to ("{\"entries\":[],\"x\":[" + "0,".repeat(total / 2 - 20) + "0]}")

        2 -> "arrays vazios numa chave desconhecida" to ("{\"entries\":[],\"x\":[" + "[],".repeat(total / 3 - 20) + "[]]}")

        3 -> "objetos vazios numa chave desconhecida" to ("{\"entries\":[],\"x\":[" + "{},".repeat(total / 3 - 20) + "{}]}")

        4 ->
            "título de 16 MiB" to
                (
                    "{\"entries\":[{\"id\":\"a\",\"title\":\"" + "x".repeat(total - 200) +
                        "\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1}]}"
                    )

        else -> "histórico de 16 MiB" to run {
            val b =
                StringBuilder(
                    "{\"entries\":[{\"id\":\"a\",\"title\":\"t\",\"password\":\"p\",\"passwordSince\":1,\"createdAt\":1,\"updatedAt\":1,\"history\":["
                )
            var i = 0
            while (b.length < total - 200) {
                if (i > 0) b.append(',')
                b.append("{\"password\":\"\",\"since\":1,\"until\":2}")
                i++
            }
            b.append("]}]}").toString()
        }
    }
    val argon2 = FuzzArgon2()
    val random = java.security.SecureRandom()
    val created = io.github.danielfreitasdev.sigilo.core.crypto.VaultFile.newHeader("p".toCharArray(), FAST_PARAMS, random, argon2)
    val file = io.github.danielfreitasdev.sigilo.core.crypto.VaultFile.seal(created.header, created.vaultKey, json.toByteArray(), random)
    val maxHeapMiB = Runtime.getRuntime().maxMemory() / 1024 / 1024
    RepoHarness(argon2).use { harness ->
        val t0 = System.nanoTime()
        report.executions++
        try {
            val (result, _) = harness.restoreWithEntries(file, "p")
            report.notes +=
                "$name: arquivo ${file.size} bytes, heap máx $maxHeapMiB MiB -> ${result.javaClass.simpleName} em ${(System.nanoTime() - t0) / 1_000_000} ms"
        } catch (t: Throwable) {
            report.fail(
                "$name: arquivo ${file.size} bytes, heap máx $maxHeapMiB MiB -> ${t.javaClass.name} após ${(System.nanoTime() - t0) / 1_000_000} ms"
            )
        }
    }
    return report
}

/** O zxcvbn tenta todas as combinações de trocadilhos ("l33t") presentes na senha: mede onde isso explode. */
private fun leetProbe(seed: Long): Report {
    val report = Report("leet")
    val estimator = StrengthEstimator()
    repeat(5) { timed(estimator, "Aquecimento#$it-cachorro") }
    val generator = io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator(java.util.Random(seed))
    for (length in listOf(16, 32, 64)) {
        val times = (0 until 400).map {
            timed(estimator, generator.random(io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec(length = length))).also {
                report.executions++
            }
        }.sorted()
        report.notes +=
            "senhas do próprio gerador (todas as classes), $length caracteres, 400 amostras: mediana %.2f ms, p99 %.1f ms, máximo %.1f ms".format(
                times[200],
                times[396],
                times.last()
            )
    }
    val leetChars = "4@(\\{[<8369!1|7\$5+0%2"
    val rnd = SplittableRandom(seed)
    for (distinct in listOf(6, 9, 12, 15, 18, 21)) {
        val pool = leetChars.take(distinct)
        for (length in listOf(20, 40, 60, 80, 100)) {
            val text = String(CharArray(length) { pool[if (it < distinct) it else rnd.nextInt(distinct)] })
            val ms = timed(estimator, text)
            report.executions++
            report.notes +=
                "$distinct símbolos de trocadilho distintos, $length caracteres -> " +
                if (ms < 0) "mais de ${-ms.toLong()} ms (abandonada)" else "%.1f ms".format(ms)
            if (ms < 0 || ms > 5_000) break
        }
    }
    return report
}

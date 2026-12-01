package io.github.danielfreitasdev.sigilo.ui

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.Lexicon
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.generator.Placement
import io.github.danielfreitasdev.sigilo.core.generator.Separator
import io.github.danielfreitasdev.sigilo.core.generator.Substitution
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.data.ThemeMode
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorController
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorMode
import io.github.danielfreitasdev.sigilo.ui.generator.GeneratorPanel
import io.github.danielfreitasdev.sigilo.ui.generator.SuggestionAction
import io.github.danielfreitasdev.sigilo.ui.theme.SigiloTheme
import java.time.Duration
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Pedido do dono: um gerador com vários modos (aleatória, memorável, natural, personalizada, híbrida
 * e frase-senha), em que cada opção escolhida na tela é respeitada e uma senha fraca é avisada.
 * Aqui tudo é acionado pelos controles da aba Gerador e da folha de sugestões do cadastro.
 */
class GeneratorModesUiTest : SuggestionsTestBase() {
    private val symbols = PasswordGenerator.SYMBOLS
    private val bits = Regex("^\\d+ bits?$")
    private val weakWords = "Com estas opções saem senhas que quem conhece o método quebra em menos de um dia. " +
        "Aumente a dificuldade ou a quantidade de palavras."
    private val weakCustom = "Com estas opções saem senhas que quem conhece as suas palavras quebra em menos de um dia. " +
        "Aumente a dificuldade ou o reforço aleatório."

    private fun openGenerator() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Gerador").performClick()
        waitFor("Sugestões")
        awaitSuggestions(copy)
    }

    /**
     * Toca num controle pela ação de clique da semântica: com as opções abertas a página fica comprida,
     * o controle rolado até a vista pode parar por baixo da barra de navegação flutuante, e um toque
     * nas coordenadas cairia nela (e trocaria de aba).
     */
    private fun tap(label: String) {
        rule.onNodeWithText(label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun openMode(mode: String, shape: (List<String>) -> Boolean = { true }) {
        openGenerator()
        tap(mode)
        awaitSuggestions(copy, shape)
    }

    private fun typeWords(text: String) {
        rule.onNodeWithText("Palavras ou nomes").performScrollTo().performTextInput(text)
        // O gerador espera o usuário parar de digitar; adianta o relógio do Android simulado.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    }

    /** Move o controle deslizante cujo rótulo começa com [label] para [value]. */
    private fun slide(label: String, value: Int) {
        rule.onNode(hasContentDescription(label, substring = true)).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(value.toFloat()) }
    }

    /** Confere [check] na leva atual e em mais [extra] levas pedidas em "Gerar outras". */
    private fun forSeveralBatches(extra: Int = 4, check: (List<String>) -> Unit) {
        check(suggestedPasswords(copy))
        repeat(extra) {
            tap("Gerar outras")
            rule.waitForIdle()
            check(suggestedPasswords(copy))
        }
    }

    private fun allMatch(shape: Regex): (List<String>) -> Boolean = { list -> list.all(shape::matches) }

    // ---------------------------------------------------------------- o formato de cada modo

    @Test
    fun `memoravel sugere palavras curtas do lexico com um numero no fim`() {
        val shape = Regex("(?:[A-Z][a-z]{2,5}){3}[0-9]{2}")
        val short = Lexicon.portuguese.value.shortWords.toSet()

        openMode("Memorável", allMatch(shape))

        forSeveralBatches { passwords ->
            assertEquals(4, passwords.size)
            assertTrue(passwords.all(shape::matches), "$passwords")
            assertTrue(passwords.all { p -> Regex("[A-Z][a-z]+").findAll(p).all { it.value.lowercase() in short } }, "$passwords")
        }
    }

    @Test
    fun `natural sugere uma frase com simbolo e numero no fim`() {
        val shape = Regex("(?:[A-Z][a-z]+){3,5}[${Regex.escape(symbols)}][0-9]{2}")

        openMode("Natural", allMatch(shape))

        forSeveralBatches { passwords -> assertTrue(passwords.size == 4 && passwords.all(shape::matches), "$passwords") }
    }

    @Test
    fun `frase-senha sugere quatro palavras minusculas do lexico ligadas por hifen`() {
        val words = Lexicon.portuguese.value.words.toSet()

        openMode("Frase-senha") { list -> list.all { it.split('-').size == 4 } }

        forSeveralBatches { passwords ->
            assertTrue(
                passwords.size == 4 && passwords.all { p ->
                    p.split('-').let { it.size == 4 && it.all(words::contains) }
                },
                "$passwords"
            )
        }
    }

    @Test
    fun `hibrida sugere palavras com ponto entre elas, numeros e um simbolo`() {
        openMode("Híbrida") { list -> list.all { '.' in it } }

        forSeveralBatches { passwords ->
            assertTrue(
                passwords.all { p ->
                    '.' in p && p.count(Char::isDigit) >= 3 && p.any(Char::isUpperCase) && p.any(Char::isLowerCase)
                },
                "$passwords"
            )
        }
    }

    @Test
    fun `personalizada aceita varias palavras e as mantem na ordem`() {
        openGenerator()
        tap("Personalizada")
        waitFor("Digite uma palavra ou nome para receber sugestões.")
        typeWords("café com canela")
        val phrase = Regex("^[cC][aA@4][fF][eE3][cC][oO0][mM][cC][aA@4][nN][eE3][lL1][aA@4]")

        awaitSuggestions(copy) { list -> list.all { phrase.containsMatchIn(it) } }

        forSeveralBatches { passwords ->
            assertTrue(passwords.all { phrase.containsMatchIn(it) }, "frase irreconhecível em $passwords")
            // Três palavras, três iniciais maiúsculas: "CafeComCanela", com alguma troca de letra.
            assertTrue(passwords.all { p -> p.take(13).let { it[0] == 'C' && it[4] == 'C' && it[7] == 'C' } }, "$passwords")
        }
    }

    // ---------------------------------------------------------------- força e alerta

    @Test
    fun `nos modos com palavras a estimativa em bits aparece e no aleatorio nao`() {
        openGenerator()
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }
        assertFalse(anyTextMatches(bits), "o modo aleatório não mostra bits")

        tap("Natural")

        rule.waitUntil(15_000) { texts().count { bits.matches(it) } == 4 }
    }

    @Test
    fun `poucas palavras curtas vem com alerta de senha fraca e muitas nao`() {
        // No nível Fácil o Memorável são duas palavras curtas e dois dígitos: 28 bits, menos de um dia.
        openMode("Memorável")
        tap("Fácil")
        awaitSuggestions(copy)

        waitFor(weakWords)
        rule.waitUntil(15_000) { texts().count { it == "Fraca" } == 4 }

        tap("Extrema")
        waitUntilGone(weakWords)
        rule.waitUntil(15_000) { texts().count { it == "Excelente" } == 4 }
    }

    @Test
    fun `senha personalizada fraca avisa que quem conhece as palavras a quebra`() {
        openGenerator()
        tap("Personalizada")
        typeWords("caramelo")
        awaitSuggestions(copy)

        tap("Fácil")

        waitFor(weakCustom)
        rule.waitUntil(15_000) { texts().count { it == "Fraca" } == 4 }
        tap("Extrema")
        waitUntilGone(weakCustom)
        rule.waitUntil(15_000) { texts().count { it == "Excelente" } == 4 }
    }

    @Test
    fun `no modo aleatorio nao ha alerta mesmo com uma senha curta so de numeros`() {
        openGenerator()
        tap("Maiúsculas")
        tap("Minúsculas")
        tap("Símbolos")
        awaitSuggestions(copy) { list -> list.all { p -> p.all(Char::isDigit) } }
        slide("Tamanho", 8)

        awaitSuggestions(copy) { list -> list.all { it.length == 8 } }
        rule.waitUntil(15_000) { anyTextMatches(Regex("para quebrar$")) }
        // A nota já diz o que é: o alerta é para a senha que parece forte e não é.
        assertFalse(isShown(weakWords) || isShown(weakCustom))
    }

    @Test
    fun `sem reforco e sem trocas a palavra sai sozinha, com nota minima e alerta`() {
        openGenerator()
        tap("Personalizada")
        typeWords("caramelo")
        awaitSuggestions(copy)
        tap("Mais opções")
        tap("Nenhuma")

        slide("Reforço aleatório", 0)

        // Sem nada sorteado só existe uma senha possível: a própria palavra.
        rule.waitUntil(15_000) { suggestedPasswords(copy) == listOf("Caramelo") }
        waitFor("Muito fraca")
        waitFor("menos de 1 segundo para quebrar")
        waitFor(weakCustom)
    }

    @Test
    fun `a nota da senha personalizada supoe que o atacante conhece as palavras`() {
        openGenerator()
        tap("Personalizada")
        // Uma palavra que não está em dicionário nenhum: desconhecida, valeria sozinha dez bilhões de
        // tentativas, e toda sugestão sairia "Excelente". Conhecida, sobra só o reforço de oito caracteres.
        typeWords("zyxomarqwk")
        awaitSuggestions(copy)

        rule.waitUntil(15_000) { texts().count { Regex("para quebrar$").containsMatchIn(it) } == 4 }

        assertEquals(0, texts().count { it == "Excelente" }, "${texts()}")
    }

    @Test
    fun `o alerta de senha fraca nao some enquanto a leva nova e medida`() {
        // Medidor numa thread só, que o teste consegue segurar: assim dá para olhar o estado no
        // intervalo entre a leva nova aparecer e a medição dela chegar.
        val executor = Executors.newSingleThreadExecutor()
        val service = StrengthService(CoroutineScope(SupervisorJob()), executor.asCoroutineDispatcher())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = GeneratorController(PasswordGenerator(Random(3)), service, scope)

        fun measured() = controller.suggestions.size == 4 && controller.suggestions.all { it.strength != null }
        fun awaitMeasured() = awaitUntil(what = "a medição das sugestões") { measured() }

        fun hold(): CountDownLatch = CountDownLatch(1).also { latch -> executor.execute { latch.await() } }

        try {
            controller.selectMode(GeneratorMode.MEMORABLE)
            controller.selectDifficulty(Difficulty.EASY)
            awaitMeasured()
            assertTrue(controller.weak, "duas palavras curtas e dois dígitos são uma senha fraca")

            val held = hold()
            controller.regenerate()
            assertFalse(measured(), "a leva nova ainda não foi medida")
            assertTrue(controller.weak, "o alerta sumiu enquanto a leva nova era medida")
            held.countDown()
            awaitMeasured()
            assertTrue(controller.weak)

            // Com senhas fortes, o alerta sai quando a medição chega, e não antes.
            val heldAgain = hold()
            controller.selectDifficulty(Difficulty.EXTREME)
            assertTrue(controller.weak)
            heldAgain.countDown()
            awaitMeasured()
            assertFalse(controller.weak)

            // No modo aleatório não há alerta: sai na hora, sem esperar medição nenhuma.
            controller.selectMode(GeneratorMode.MEMORABLE)
            controller.selectDifficulty(Difficulty.EASY)
            awaitMeasured()
            assertTrue(controller.weak)
            val heldLast = hold()
            controller.selectMode(GeneratorMode.RANDOM)
            assertFalse(controller.weak)
            heldLast.countDown()

            // Trocar entre dois modos com palavras também apaga o alerta na hora: o do modo anterior
            // não vale para as sugestões novas, e cada modo tem o seu texto.
            controller.selectMode(GeneratorMode.MEMORABLE)
            awaitMeasured()
            assertTrue(controller.weak)
            val heldSwitch = hold()
            controller.selectMode(GeneratorMode.NATURAL)
            assertFalse(controller.weak, "o alerta do Memorável continuou enquanto o Natural era medido")
            heldSwitch.countDown()
            awaitMeasured()
            assertTrue(controller.weak, "uma frase de duas palavras no nível Fácil é fraca")
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }
    }

    @Test
    fun `quando toda senha possivel ja foi usada a tela diz isso em vez de pedir uma palavra`() {
        val scope = CoroutineScope(SupervisorJob())
        fun custom(exclude: Set<String>) =
            GeneratorController(container.generator, container.strength, scope, exclude = { exclude }).apply {
                selectMode(GeneratorMode.CUSTOM)
                word.setTextAndPlaceCursorAtEnd("caramelo")
                selectSubstitution(Substitution.NONE)
                setFiller(0)
            }
        // Sem reforço e sem trocas só existe uma senha possível, a própria palavra.
        assertEquals(listOf("Caramelo"), custom(emptySet()).suggestions.map { it.password })

        // Na troca de senha de um item que já usou "Caramelo", ela não pode ser sugerida de novo.
        val controller = custom(setOf("Caramelo"))
        assertEquals(emptyList(), controller.suggestions)
        assertFalse(controller.needsWord)
        rule.setContent { SigiloTheme(ThemeMode.SYSTEM) { GeneratorPanel(controller, SuggestionAction.USE, onPick = {}) } }

        waitFor(
            "Estas opções não dão nenhuma senha que você ainda não tenha usado neste item. Mude as opções ou aumente a dificuldade."
        )
        assertFalse(isShown("Digite uma palavra ou nome para receber sugestões."))
        scope.cancel()
    }

    // ---------------------------------------------------------------- tipos de caractere

    private fun assertWordToggles(mode: String) {
        openMode(mode)

        tap("Símbolos")
        awaitSuggestions(copy) { list -> list.none { p -> p.any { it in symbols } } }
        forSeveralBatches(2) { passwords -> assertTrue(passwords.none { p -> p.any { it in symbols } }, "símbolo em $passwords") }
        tap("Símbolos")
        awaitSuggestions(copy) { list -> list.all { p -> p.any { it in symbols } } }

        tap("Números")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isDigit) } }
        forSeveralBatches(2) { passwords -> assertTrue(passwords.none { p -> p.any(Char::isDigit) }, "dígito em $passwords") }
        tap("Números")
        awaitSuggestions(copy) { list -> list.all { p -> p.any(Char::isDigit) } }

        tap("Maiúsculas")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isUpperCase) } }
        forSeveralBatches(2) { passwords -> assertTrue(passwords.none { p -> p.any(Char::isUpperCase) }, "maiúscula em $passwords") }
        // Só as minúsculas sobraram entre as letras: desligá-las deixaria as palavras sem letras, então o controle não age.
        tap("Minúsculas")
        rule.waitForIdle()
        forSeveralBatches(2) { passwords ->
            assertTrue(passwords.all { p -> p.any(Char::isLowerCase) && p.none(Char::isUpperCase) }, "$passwords")
        }

        tap("Maiúsculas")
        awaitSuggestions(copy) { list -> list.all { p -> p.any(Char::isUpperCase) } }
        tap("Minúsculas")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isLowerCase) } }
        forSeveralBatches(2) { passwords ->
            assertTrue(passwords.all { p -> p.any(Char::isUpperCase) && p.none(Char::isLowerCase) }, "$passwords")
        }
    }

    @Test
    fun `no modo natural cada tipo de caractere desligado some e ligado aparece`() = assertWordToggles("Natural")

    @Test
    fun `no modo hibrido cada tipo de caractere desligado some e ligado aparece`() = assertWordToggles("Híbrida")

    @Test
    fun `no modo memoravel os simbolos comecam desligados e podem ser ligados`() {
        openMode("Memorável") { list -> list.none { p -> p.any { it in symbols } } }

        tap("Símbolos")

        awaitSuggestions(copy) { list -> list.all { p -> p.count { it in symbols } == 1 } }
    }

    @Test
    fun `trocar a dificuldade mantem os tipos desligados nos modos com palavras`() {
        openMode("Natural")
        tap("Símbolos")
        tap("Números")
        awaitSuggestions(copy) { list -> list.all { p -> p.all(Char::isLetter) } }

        tap("Extrema")

        awaitSuggestions(copy) { list -> list.all { p -> p.all(Char::isLetter) } }
        forSeveralBatches(2) { passwords -> assertTrue(passwords.all { p -> p.all(Char::isLetter) }, "$passwords") }
    }

    @Test
    fun `cada modo guarda as proprias opcoes`() {
        openMode("Natural")
        tap("Números")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isDigit) } }

        tap("Memorável")
        awaitSuggestions(copy) { list -> list.all { p -> p.any(Char::isDigit) } }

        tap("Natural")
        awaitSuggestions(copy) { list -> list.none { p -> p.any(Char::isDigit) } }
    }

    // ---------------------------------------------------------------- quantidade e estilo

    @Test
    fun `a quantidade de palavras escolhida no controle deslizante e respeitada`() {
        openMode("Frase-senha") { list -> list.all { it.split('-').size == 4 } }

        slide("Quantidade", 7)

        awaitSuggestions(copy) { list -> list.all { it.split('-').size == 7 } }
        waitFor("Quantidade: 7 palavras")
        // Trocar a dificuldade repõe a quantidade do nível.
        tap("Fácil")
        awaitSuggestions(copy) { list -> list.all { it.split('-').size == 3 } }
        waitFor("Quantidade: 3 palavras")
    }

    @Test
    fun `depois de trocar de modo o controle deslizante segue o intervalo do modo novo`() {
        openMode("Memorável")
        slide("Quantidade", 6)
        awaitSuggestions(copy) { list -> list.all { p -> p.count(Char::isUpperCase) == 6 } }

        tap("Frase-senha")
        awaitSuggestions(copy) { list -> list.all { it.split('-').size == 4 } }
        // Nove palavras só cabem no intervalo da frase-senha (3 a 10); o do Memorável vai até 6.
        slide("Quantidade", 9)

        awaitSuggestions(copy) { list -> list.all { it.split('-').size == 9 } }
        waitFor("Quantidade: 9 palavras")
    }

    @Test
    fun `o separador escolhido aparece entre as palavras`() {
        openMode("Memorável")
        tap("Mais opções")
        // No Memorável os símbolos começam desligados, e todo separador é um símbolo: nada a escolher.
        assertFalse(isShown("Separador entre as palavras"))
        tap("Símbolos")
        waitFor("Separador entre as palavras")

        val word = "[A-Z][a-z]+"
        tap("Sublinhado (_)")
        awaitSuggestions(copy) { list -> list.all { Regex("${word}_${word}_$word.*").matches(it) } }

        tap("Ponto (.)")
        awaitSuggestions(copy) { list -> list.all { Regex("$word\\.$word\\.$word.*").matches(it) } }

        tap("Sorteado")
        // Um símbolo só, repetido nas duas junções.
        val sorted = Regex("$word([${Regex.escape(symbols)}])$word\\1$word.*")
        awaitSuggestions(copy) { list -> list.all(sorted::matches) }
        forSeveralBatches(2) { passwords -> assertTrue(passwords.all(sorted::matches), "$passwords") }
    }

    @Test
    fun `a posicao escolhida para os numeros e respeitada`() {
        openMode("Memorável")
        tap("Mais opções")

        tap("No início")
        awaitSuggestions(copy) { list -> list.all { Regex("[0-9]{2}(?:[A-Z][a-z]+){3}").matches(it) } }

        tap("Em volta")
        awaitSuggestions(copy) { list -> list.all { Regex("[0-9](?:[A-Z][a-z]+){3}[0-9]").matches(it) } }

        tap("No meio")
        awaitSuggestions(copy) { list -> list.all { Regex("(?:[A-Z][a-z]+){1,2}[0-9]{2}(?:[A-Z][a-z]+){1,2}").matches(it) } }

        tap("No fim")
        awaitSuggestions(copy) { list -> list.all { Regex("(?:[A-Z][a-z]+){3}[0-9]{2}").matches(it) } }
    }

    @Test
    fun `as trocas de letras podem ser ligadas num modo que nao as tem e desligadas no personalizado`() {
        val leet = "@!$0123456789"
        openMode("Frase-senha") { list -> list.all { p -> p.all { it in 'a'..'z' || it == '-' } } }
        tap("Mais opções")

        tap("Muitas")
        awaitSuggestions(copy) { list -> list.all { p -> p.any { it in leet } } }

        tap("Personalizada")
        typeWords("caramelo")
        awaitSuggestions(copy) { list -> list.none { it.startsWith("Caramelo") } }
        tap("Nenhuma")
        awaitSuggestions(copy) { list -> list.all { it.startsWith("Caramelo") } }
    }

    // ---------------------------------------------------------------- folha de sugestões do cadastro

    @Test
    fun `na folha do cadastro uma frase natural escolhida e a senha gravada`() {
        openVaultWith()
        launch()
        waitFor("Seu cofre está vazio")
        rule.onNodeWithText("Cadastrar senha").performClick()
        waitFor("Validade da senha")
        rule.onNodeWithText("Nome").performTextInput("Sistema")
        rule.onNodeWithText("Sugerir uma senha").performScrollTo().performClick()
        waitFor("Dificuldade")
        tap("Natural")
        val shape = Regex("(?:[A-Z][a-z]+){3,5}[${Regex.escape(symbols)}][0-9]{2}")
        awaitSuggestions(use, allMatch(shape))
        val chosen = suggestedPasswords(use)[2]

        pickSuggestion(use, 2)
        waitUntilGone("Dificuldade")
        rule.onNodeWithText("Salvar").performClick()

        waitFor("Senha atual")
        assertEquals(chosen, entries().single().password)
    }

    // ---------------------------------------------------------------- leitores de tela

    @Test
    fun `fichas de escolha unica sao botoes de opcao e as de ligar e desligar sao caixas de selecao`() {
        openMode("Natural")
        tap("Mais opções")
        waitFor("Separador entre as palavras")
        fun roleOf(label: String) = rule.onNodeWithText(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)

        // Os modos, o separador, a posição e as trocas: só uma opção de cada grupo fica marcada.
        for (label in listOf("Aleatória", "Natural", "Nenhum", "Sorteado", "No fim", "Variada", "Nenhuma", "Muitas")) {
            assertEquals(Role.RadioButton, roleOf(label), label)
        }
        for (label in listOf("Maiúsculas", "Minúsculas", "Números", "Símbolos")) assertEquals(Role.Checkbox, roleOf(label), label)
    }

    @Test
    fun `o alerta de senha fraca e anunciado pelo leitor de tela quando aparece`() {
        openMode("Memorável")
        tap("Fácil")
        waitFor(weakWords)

        val alert = rule.onNodeWithText(weakWords).fetchSemanticsNode()

        assertTrue(
            generateSequence(alert) {
                it.parent
            }.any { it.config.getOrNull(SemanticsProperties.LiveRegion) != null },
            "o alerta não é região viva"
        )
    }

    // ---------------------------------------------------------------- textos da tela

    @Test
    fun `cada lista de opcoes da tela tem um texto para cada valor do codigo`() {
        // Os rótulos são lidos pela posição: um valor novo sem rótulo derrubaria a tela.
        val resources = ApplicationProvider.getApplicationContext<Application>().resources

        assertEquals(GeneratorMode.entries.size, resources.getStringArray(R.array.generator_mode_names).size)
        assertEquals(GeneratorMode.entries.size, resources.getStringArray(R.array.generator_mode_descriptions).size)
        assertEquals(Separator.entries.size, resources.getStringArray(R.array.generator_separator_labels).size)
        assertEquals(Placement.entries.size, resources.getStringArray(R.array.generator_placement_labels).size)
        assertEquals(Substitution.entries.size, resources.getStringArray(R.array.generator_substitution_labels).size)
    }
}

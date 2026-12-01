package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.danielfreitasdev.sigilo.core.generator.Decoration
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.GeneratedPassword
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.generator.Placement
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.Separator
import io.github.danielfreitasdev.sigilo.core.generator.Substitution
import io.github.danielfreitasdev.sigilo.core.generator.WordPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.WordSource
import io.github.danielfreitasdev.sigilo.core.generator.WordStrategy
import io.github.danielfreitasdev.sigilo.core.generator.WordTuning
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.strength.StrengthLevel
import io.github.danielfreitasdev.sigilo.data.StrengthService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * As maneiras de gerar uma senha, na ordem em que aparecem na tela.
 *
 * @property strategy a receita com palavras do modo; `null` no modo de caracteres aleatórios.
 */
enum class GeneratorMode(val strategy: WordStrategy?) {
    RANDOM(null),
    MEMORABLE(WordStrategy.MEMORABLE),
    NATURAL(WordStrategy.NATURAL),
    CUSTOM(WordStrategy.CUSTOM),
    HYBRID(WordStrategy.HYBRID),
    PASSPHRASE(WordStrategy.PASSPHRASE)
}

/**
 * @property entropyBits a entropia da receita, nos modos com palavras. É o teto da nota: a tela só
 * mostra a estimativa em bits para as sugestões que a têm.
 */
data class Suggestion(val password: String, val strength: PasswordStrength?, val entropyBits: Double? = null) {
    // Nunca deixar uma senha escapar para log ou relatório de erro por um toString acidental.
    override fun toString(): String = "Suggestion(strength=${strength?.level})"
}

/**
 * Estado do painel de sugestões de senha, usado em três lugares: ao cadastrar um item, ao trocar
 * uma senha e na aba Gerador.
 *
 * @param exclude senhas que nunca devem ser sugeridas (a atual e as do histórico do item).
 */
class GeneratorController(
    private val generator: PasswordGenerator,
    private val strength: StrengthService,
    private val scope: CoroutineScope,
    private val exclude: () -> Set<String> = { emptySet() }
) {
    var mode by mutableStateOf(GeneratorMode.RANDOM)
        private set
    var difficulty by mutableStateOf(Difficulty.MEDIUM)
        private set
    var randomSpec by mutableStateOf(RandomPasswordSpec.forDifficulty(Difficulty.MEDIUM))
        private set

    /** As palavras do usuário, no modo personalizado. */
    val word = TextFieldState()

    /** O que o usuário mudou em cada modo com palavras, por cima da receita do nível. Cada modo guarda o seu. */
    private var tunings by mutableStateOf(emptyMap<GeneratorMode, WordTuning>())

    /** As opções de estilo (separador, posição e trocas) ficam recolhidas até serem pedidas. */
    var showStyle by mutableStateOf(false)
        private set
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set

    /** Sobe a cada nova leva de sugestões; a tela usa para animar a troca. */
    var round by mutableIntStateOf(0)
        private set

    private var measuring: Job? = null

    /** A receita do modo atual, quando ele é feito de palavras: o nível, com as escolhas do usuário por cima. */
    val wordSpec: WordPasswordSpec?
        get() = mode.strategy?.let { WordPasswordSpec.preset(it, difficulty, tuning, word.text.toString()) }

    private val tuning: WordTuning get() = tunings[mode] ?: WordTuning()

    /**
     * Alguma sugestão da última leva medida resiste menos de um dia: vale um alerta. Só nos modos com
     * palavras, em que uma senha pode parecer complicada e ser fraca. O valor só muda quando a medição
     * de uma leva termina; enquanto a leva nova é medida, o alerta fica como estava, em vez de sumir e
     * voltar a cada "Gerar outras".
     */
    var weak by mutableStateOf(false)
        private set

    /** No modo personalizado, ainda não há palavra aproveitável: é isso que falta para haver sugestões. */
    val needsWord: Boolean
        get() = wordSpec?.let { spec ->
            (spec.source as? WordSource.Custom)?.let { PasswordGenerator.customWords(it.text, keepDigits = spec.digits).isEmpty() }
        }
            ?: false

    init {
        regenerate()
        scope.launch {
            // Espera o usuário parar de digitar antes de sugerir, para a lista não piscar a cada letra.
            snapshotFlow { word.text.toString() }.drop(1).collectLatest {
                delay(TYPING_PAUSE_MILLIS)
                if (mode == GeneratorMode.CUSTOM) regenerate()
            }
        }
    }

    fun selectMode(selected: GeneratorMode) {
        mode = selected
        // O alerta do modo anterior não vale para este, e cada modo tem o seu texto.
        weak = false
        regenerate()
    }

    /**
     * Trocar a dificuldade repõe as quantidades daquele nível (tamanho, número de palavras, reforço).
     * No modo aleatório repõe também os tipos de caractere; nos modos com palavras, os tipos e o
     * estilo escolhidos continuam valendo.
     */
    fun selectDifficulty(selected: Difficulty) {
        difficulty = selected
        randomSpec = RandomPasswordSpec.forDifficulty(selected)
        tunings = tunings.mapValues { (_, chosen) -> chosen.forNewDifficulty() }
        regenerate()
    }

    fun setLength(length: Int) = updateRandom(randomSpec.copy(length = length))

    fun toggleUppercase() = updateRandom(randomSpec.copy(uppercase = !randomSpec.uppercase))

    fun toggleLowercase() = updateRandom(randomSpec.copy(lowercase = !randomSpec.lowercase))

    fun toggleDigits() = updateRandom(randomSpec.copy(digits = !randomSpec.digits))

    fun toggleSymbols() = updateRandom(randomSpec.copy(symbols = !randomSpec.symbols))

    fun toggleAvoidAmbiguous() = updateRandom(randomSpec.copy(avoidAmbiguous = !randomSpec.avoidAmbiguous))

    /** Ignora a mudança que deixaria as palavras sem letras maiúsculas nem minúsculas. */
    fun toggleWordUppercase() = wordSpec?.let { if (it.lowercase || !it.uppercase) tune { copy(uppercase = !it.uppercase) } }

    fun toggleWordLowercase() = wordSpec?.let { if (it.uppercase || !it.lowercase) tune { copy(lowercase = !it.lowercase) } }

    fun toggleWordDigits() = wordSpec?.let { tune { copy(digits = !it.digits) } }

    fun toggleWordSymbols() = wordSpec?.let { tune { copy(symbols = !it.symbols) } }

    fun setWordCount(count: Int) = tune { copy(wordCount = count) }

    /** Quantos caracteres sorteados reforçam as palavras do usuário. */
    fun setFiller(length: Int) = tune { copy(filler = length) }

    fun selectSeparator(selected: Separator) = tune { copy(separator = selected) }

    fun selectPlacement(selected: Placement) = tune { copy(placement = selected) }

    fun selectSubstitution(selected: Substitution) = tune { copy(substitution = selected) }

    fun toggleStyle() {
        showStyle = !showStyle
    }

    fun regenerate() {
        val typedWord = word.text.toString()
        val spec = wordSpec
        val generated = if (spec == null) {
            generator.suggestions(SUGGESTION_COUNT, exclude()) { generator.random(randomSpec) }.map { Suggestion(it, null) }
        } else {
            generator.generated(SUGGESTION_COUNT, exclude()) { generator.words(spec) }.map { it.toSuggestion() }
        }
        suggestions = generated
        round++
        // Sem senha com palavras para medir não há do que avisar.
        if (spec == null || generated.isEmpty()) weak = false
        measuring?.cancel()
        measuring = scope.launch {
            // No modo personalizado, as palavras entram como "pista conhecida": a nota mostra o que
            // sobra de proteção para quem já sabe em que palavras a senha se baseia.
            val related = if (spec?.source is WordSource.Custom) listOf(typedWord) else emptyList()
            val measured = generated.map { it.copy(strength = strength.estimate(it.password, related, it.entropyBits)) }
            suggestions = measured
            weak = spec != null && measured.any { suggestion -> suggestion.strength?.let { it.level <= StrengthLevel.WEAK } ?: false }
        }
    }

    private fun GeneratedPassword.toSuggestion() = Suggestion(value, null, entropyBits)

    /** Ignora a mudança que deixaria a senha sem nenhum tipo de caractere. */
    private fun updateRandom(spec: RandomPasswordSpec) {
        if (spec.enabledClasses == 0) return
        randomSpec = spec
        regenerate()
    }

    private fun tune(change: WordTuning.() -> WordTuning) {
        if (mode.strategy == null) return
        tunings = tunings + (mode to tuning.change())
        regenerate()
    }

    companion object {
        private const val SUGGESTION_COUNT = 4
        private const val TYPING_PAUSE_MILLIS = 300L

        /** Até quantos caracteres sorteados o reforço das palavras do usuário pode ter. */
        val FILLER_RANGE: IntRange = Decoration.FILLER_RANGE
    }
}

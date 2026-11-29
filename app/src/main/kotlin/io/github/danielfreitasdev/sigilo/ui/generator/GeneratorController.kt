package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.danielfreitasdev.sigilo.core.generator.Difficulty
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.core.generator.RandomPasswordSpec
import io.github.danielfreitasdev.sigilo.core.generator.WordPasswordSpec
import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.data.StrengthService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

enum class GeneratorMode { RANDOM, WORD }

data class Suggestion(val password: String, val strength: PasswordStrength?) {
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
    val word = TextFieldState()
    var wordUppercase by mutableStateOf(true)
        private set
    var wordDigits by mutableStateOf(true)
        private set
    var wordSymbols by mutableStateOf(true)
        private set
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set

    /** Sobe a cada nova leva de sugestões; a tela usa para animar a troca. */
    var round by mutableIntStateOf(0)
        private set

    private var measuring: Job? = null

    init {
        regenerate()
        scope.launch {
            // Espera o usuário parar de digitar antes de sugerir, para a lista não piscar a cada letra.
            snapshotFlow { word.text.toString() }.drop(1).collectLatest {
                delay(TYPING_PAUSE_MILLIS)
                if (mode == GeneratorMode.WORD) regenerate()
            }
        }
    }

    fun selectMode(selected: GeneratorMode) {
        mode = selected
        regenerate()
    }

    /** Trocar a dificuldade repõe o tamanho e os tipos de caractere daquele nível. */
    fun selectDifficulty(selected: Difficulty) {
        difficulty = selected
        randomSpec = RandomPasswordSpec.forDifficulty(selected)
        regenerate()
    }

    fun setLength(length: Int) = updateRandom(randomSpec.copy(length = length))

    fun toggleUppercase() = updateRandom(randomSpec.copy(uppercase = !randomSpec.uppercase))

    fun toggleLowercase() = updateRandom(randomSpec.copy(lowercase = !randomSpec.lowercase))

    fun toggleDigits() = updateRandom(randomSpec.copy(digits = !randomSpec.digits))

    fun toggleSymbols() = updateRandom(randomSpec.copy(symbols = !randomSpec.symbols))

    fun toggleAvoidAmbiguous() = updateRandom(randomSpec.copy(avoidAmbiguous = !randomSpec.avoidAmbiguous))

    fun toggleWordUppercase() {
        wordUppercase = !wordUppercase
        regenerate()
    }

    fun toggleWordDigits() {
        wordDigits = !wordDigits
        regenerate()
    }

    fun toggleWordSymbols() {
        wordSymbols = !wordSymbols
        regenerate()
    }

    fun regenerate() {
        val typedWord = word.text.toString()
        val passwords = when (mode) {
            GeneratorMode.RANDOM -> generator.suggestions(SUGGESTION_COUNT, exclude()) { generator.random(randomSpec) }

            GeneratorMode.WORD -> generator.suggestions(SUGGESTION_COUNT, exclude()) {
                generator.fromWord(WordPasswordSpec(typedWord, difficulty, wordUppercase, wordDigits, wordSymbols))
            }
        }
        suggestions = passwords.map { Suggestion(it, null) }
        round++
        measuring?.cancel()
        measuring = scope.launch {
            // No modo palavra, a palavra entra como "pista conhecida": a nota mostra o que sobra
            // de proteção para quem já sabe em que palavra a senha se baseia.
            val related = if (mode == GeneratorMode.WORD) listOf(typedWord) else emptyList()
            suggestions = passwords.map { Suggestion(it, strength.estimate(it, related)) }
        }
    }

    /** Ignora a mudança que deixaria a senha sem nenhum tipo de caractere. */
    private fun updateRandom(spec: RandomPasswordSpec) {
        if (spec.enabledClasses == 0) return
        randomSpec = spec
        regenerate()
    }

    private companion object {
        const val SUGGESTION_COUNT = 4
        const val TYPING_PAUSE_MILLIS = 300L
    }
}

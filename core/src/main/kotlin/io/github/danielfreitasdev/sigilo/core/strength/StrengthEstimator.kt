package io.github.danielfreitasdev.sigilo.core.strength

import com.nulabinc.zxcvbn.StandardDictionaries
import com.nulabinc.zxcvbn.StandardKeyboards
import com.nulabinc.zxcvbn.Zxcvbn
import com.nulabinc.zxcvbn.ZxcvbnBuilder
import com.nulabinc.zxcvbn.io.ClasspathResource
import com.nulabinc.zxcvbn.matchers.Dictionary
import com.nulabinc.zxcvbn.matchers.DictionaryLoader
import io.github.danielfreitasdev.sigilo.core.generator.Lexicon
import java.text.Normalizer
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * Cenários de ataque do zxcvbn, do mais lento ao mais rápido. O valor é o tempo médio, em
 * segundos, para o atacante acertar a senha.
 */
data class CrackSeconds(
    /** Tentando pelo site, com limite de tentativas (100 por hora). */
    val onlineThrottled: Double,
    /** Tentando pelo site, sem limite (10 por segundo). */
    val onlineUnthrottled: Double,
    /** Com o banco de senhas roubado e bem protegido (10 mil tentativas por segundo). */
    val offlineSlowHash: Double,
    /** Com o banco de senhas roubado e mal protegido (10 bilhões de tentativas por segundo). */
    val offlineFastHash: Double
)

/**
 * Nota da senha, tirada do tempo que ela resistiria a um ataque offline contra um sistema que
 * guarda senhas direito (10 mil tentativas por segundo). É o mesmo tempo que a tela mostra ao lado
 * da nota, então as duas informações nunca se contradizem.
 *
 * A escala interna do zxcvbn chamaria de nota máxima uma senha que cai em 11 dias; estes cortes
 * são mais exigentes.
 */
enum class StrengthLevel {
    /** Cai em menos de um minuto. */
    VERY_WEAK,

    /** Resiste menos de um dia. */
    WEAK,

    /** Resiste menos de um ano. */
    FAIR,

    /** Resiste menos de cem anos. */
    STRONG,

    /** Cem anos ou mais. */
    EXCELLENT
    ;

    companion object {
        private const val MINUTE = 60.0
        private const val DAY = 86_400.0
        private const val YEAR = 365.25 * DAY

        fun of(offlineSlowHashSeconds: Double): StrengthLevel = when {
            offlineSlowHashSeconds < MINUTE -> VERY_WEAK
            offlineSlowHashSeconds < DAY -> WEAK
            offlineSlowHashSeconds < YEAR -> FAIR
            offlineSlowHashSeconds < 100 * YEAR -> STRONG
            else -> EXCELLENT
        }
    }
}

/**
 * @property guessesLog10 ordem de grandeza do número de tentativas necessárias.
 * @property warning o principal ponto fraco encontrado, em português, se houver.
 */
data class PasswordStrength(
    val level: StrengthLevel,
    val guessesLog10: Double,
    val crackSeconds: CrackSeconds,
    val warning: String?,
    val suggestion: String?
) {
    /**
     * A mesma estimativa em bits: o tamanho, em potência de 2, do espaço que o atacante percorre
     * (ele acerta, em média, na metade). Cada bit a mais dobra o trabalho dele.
     */
    val bits: Double get() = guessesLog10 * LOG2_OF_10 + 1

    companion object {
        val EMPTY = PasswordStrength(StrengthLevel.VERY_WEAK, 0.0, CrackSeconds(0.0, 0.0, 0.0, 0.0), null, null)
        private const val LOG2_OF_10 = 3.321928094887362
    }
}

/**
 * Mede a força de uma senha com o zxcvbn (Dropbox), que estima quantas tentativas um atacante
 * esperto precisaria: ele reconhece palavras de dicionário, nomes, datas, sequências de teclado e
 * trocadilhos como "@" no lugar de "a". Contar só tamanho e tipos de caractere daria nota alta
 * para "P@ssw0rd!", que cai em segundos.
 *
 * Além dos dicionários em inglês da biblioteca, carrega listas em português do Brasil (palavras
 * comuns, nomes e sobrenomes), senão "cachorro" pareceria uma sequência aleatória de letras, e a
 * lista de palavras do próprio gerador do Sigilo: quem ataca uma senha feita aqui conhece essa lista.
 *
 * Montar a instância lê cerca de 1,5 MB de dicionários; crie uma só e reutilize.
 */
class StrengthEstimator {
    private val zxcvbn: Zxcvbn

    init {
        val portuguese = PT_BR_DICTIONARIES.map { DictionaryLoader(it, ClasspathResource("/dictionaries/$it.txt")).load() }
        zxcvbn = ZxcvbnBuilder()
            .dictionaries(StandardDictionaries.loadAllDictionaries())
            .dictionaries(portuguese)
            .dictionary(generatorWords(portuguese.first()))
            .keyboards(StandardKeyboards.loadAllKeyboards())
            .build()
    }

    /**
     * As palavras do gerador, em todas as formas que as frases usam, das mais comuns no português
     * para as mais raras: o zxcvbn conta a posição na lista como o número de tentativas até chegar à
     * palavra, e um atacante começa pelas comuns. Sem isto, uma forma que não está nos outros
     * dicionários ("tucano", "malhada", "cochila") seria medida como letras aleatórias.
     */
    private fun generatorWords(commonWords: Dictionary): Dictionary {
        val commonness = commonWords.rankedDictionary
        return Dictionary(GENERATOR_DICTIONARY, Lexicon.portuguese.value.forms.sortedBy { commonness[it] ?: Int.MAX_VALUE })
    }

    /**
     * @param relatedWords palavras ligadas ao usuário ou ao item (nome, usuário, nome do sistema).
     * São tratadas como as primeiras que um atacante tentaria, então usá-las na senha derruba a nota.
     * @param entropyBits para uma senha sugerida pelo gerador, a entropia da receita (veja
     * `GeneratedPassword`). Serve de teto: quem conhece a receita não precisa de mais tentativas do
     * que ela tem de combinações, por mais que a senha pareça complicada. O medidor continua
     * podendo achar um caminho mais curto.
     */
    fun estimate(password: String, relatedWords: List<String> = emptyList(), entropyBits: Double? = null): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.EMPTY
        val measured = stripAccents(password).take(MAX_MEASURED_LENGTH)
        val inputs = relatedWords.flatMap { stripAccents(it).lowercase().split(NON_ALPHANUMERIC) }.filter {
            it.length >=
                3
        }
        val strength = zxcvbn.measure(measured, inputs)
        val measuredTimes = strength.crackTimeSeconds
        var guessesLog10 = strength.guessesLog10
        var times = CrackSeconds(
            onlineThrottled = measuredTimes.onlineThrottling100perHour,
            onlineUnthrottled = measuredTimes.onlineNoThrottling10perSecond,
            offlineSlowHash = measuredTimes.offlineSlowHashing1e4perSecond,
            offlineFastHash = measuredTimes.offlineFastHashing1e10PerSecond
        )
        // Em média o atacante acerta na metade das combinações da receita, e nunca em menos de uma.
        val recipeGuesses = entropyBits?.let { maxOf(1.0, 2.0.pow(it - 1)) }
        if (recipeGuesses != null && recipeGuesses < strength.guesses) {
            guessesLog10 = log10(recipeGuesses)
            times = CrackSeconds(
                onlineThrottled = recipeGuesses / ONLINE_THROTTLED_PER_SECOND,
                onlineUnthrottled = recipeGuesses / ONLINE_UNTHROTTLED_PER_SECOND,
                offlineSlowHash = recipeGuesses / OFFLINE_SLOW_HASH_PER_SECOND,
                offlineFastHash = recipeGuesses / OFFLINE_FAST_HASH_PER_SECOND
            )
        }
        return PasswordStrength(
            level = StrengthLevel.of(times.offlineSlowHash),
            guessesLog10 = guessesLog10,
            crackSeconds = times,
            warning = strength.feedback.getWarning(PT_BR).takeIf { it.isNotBlank() },
            suggestion = strength.feedback.getSuggestions(PT_BR).firstOrNull { it.isNotBlank() }
        )
    }

    private fun stripAccents(text: String): String = COMBINING_MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")

    private companion object {
        /** O custo do zxcvbn cresce rápido com o tamanho; acima disto a senha já é nota máxima. */
        const val MAX_MEASURED_LENGTH = 100
        val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
        val PT_BR_DICTIONARIES =
            listOf("pt_br_common_words", "pt_br_first_names", "pt_br_last_names", "pt_br_wikipedia")
        const val GENERATOR_DICTIONARY = "sigilo_gerador"

        // Os mesmos ritmos de ataque do zxcvbn, para quando o teto da receita é que vale.
        const val ONLINE_THROTTLED_PER_SECOND = 100.0 / 3600.0
        const val ONLINE_UNTHROTTLED_PER_SECOND = 10.0
        const val OFFLINE_SLOW_HASH_PER_SECOND = 1e4
        const val OFFLINE_FAST_HASH_PER_SECOND = 1e10
        val COMBINING_MARKS = Regex("\\p{Mn}+")
        val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
    }
}

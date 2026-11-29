package io.github.danielfreitasdev.sigilo.core.strength

import com.nulabinc.zxcvbn.StandardDictionaries
import com.nulabinc.zxcvbn.StandardKeyboards
import com.nulabinc.zxcvbn.Zxcvbn
import com.nulabinc.zxcvbn.ZxcvbnBuilder
import com.nulabinc.zxcvbn.io.ClasspathResource
import com.nulabinc.zxcvbn.matchers.DictionaryLoader
import java.text.Normalizer
import java.util.Locale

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
    companion object {
        val EMPTY = PasswordStrength(StrengthLevel.VERY_WEAK, 0.0, CrackSeconds(0.0, 0.0, 0.0, 0.0), null, null)
    }
}

/**
 * Mede a força de uma senha com o zxcvbn (Dropbox), que estima quantas tentativas um atacante
 * esperto precisaria: ele reconhece palavras de dicionário, nomes, datas, sequências de teclado e
 * trocadilhos como "@" no lugar de "a". Contar só tamanho e tipos de caractere daria nota alta
 * para "P@ssw0rd!", que cai em segundos.
 *
 * Além dos dicionários em inglês da biblioteca, carrega listas em português do Brasil (palavras
 * comuns, nomes e sobrenomes), senão "cachorro" pareceria uma sequência aleatória de letras.
 *
 * Montar a instância lê cerca de 1,5 MB de dicionários; crie uma só e reutilize.
 */
class StrengthEstimator {
    private val zxcvbn: Zxcvbn = ZxcvbnBuilder()
        .dictionaries(StandardDictionaries.loadAllDictionaries())
        .dictionaries(
            PT_BR_DICTIONARIES.map {
                DictionaryLoader(it, ClasspathResource("/dictionaries/$it.txt")).load()
            }
        )
        .keyboards(StandardKeyboards.loadAllKeyboards())
        .build()

    /**
     * @param relatedWords palavras ligadas ao usuário ou ao item (nome, usuário, nome do sistema).
     * São tratadas como as primeiras que um atacante tentaria, então usá-las na senha derruba a nota.
     */
    fun estimate(password: String, relatedWords: List<String> = emptyList()): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.EMPTY
        val measured = stripAccents(password).take(MAX_MEASURED_LENGTH)
        val inputs = relatedWords.flatMap { stripAccents(it).lowercase().split(NON_ALPHANUMERIC) }.filter {
            it.length >=
                3
        }
        val strength = zxcvbn.measure(measured, inputs)
        val times = strength.crackTimeSeconds
        return PasswordStrength(
            level = StrengthLevel.of(times.offlineSlowHashing1e4perSecond),
            guessesLog10 = strength.guessesLog10,
            crackSeconds = CrackSeconds(
                onlineThrottled = times.onlineThrottling100perHour,
                onlineUnthrottled = times.onlineNoThrottling10perSecond,
                offlineSlowHash = times.offlineSlowHashing1e4perSecond,
                offlineFastHash = times.offlineFastHashing1e10PerSecond
            ),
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
        val COMBINING_MARKS = Regex("\\p{Mn}+")
        val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
    }
}

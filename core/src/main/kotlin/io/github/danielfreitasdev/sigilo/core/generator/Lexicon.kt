package io.github.danielfreitasdev.sigilo.core.generator

import java.text.Normalizer

enum class Gender { MASCULINE, FEMININE }

/** Categoria de um substantivo: decide em que frases ele entra e que adjetivos combinam com ele. */
enum class NounKind(internal val label: String) {
    ANIMAL("animal"),
    PERSON("pessoa"),
    FOOD("comida"),

    /** Preparo que leva um ingrediente no nome: "suco de manga", "torta de limão". */
    DISH("preparo"),
    PRODUCE("fruta"),
    SPICE("tempero"),
    PLANT("planta"),
    NATURE("natureza"),
    OBJECT("objeto"),
    PLACE("lugar"),
    MATERIAL("material"),
    TIME("tempo"),
    ABSTRACT("abstrato")
}

/** Classe de um adjetivo: sabor combina com comida, temperamento com bicho e gente, e assim por diante. */
enum class AdjectiveKind(internal val label: String) {
    COLOR("cor"),
    SIZE("tamanho"),
    TASTE("sabor"),
    TEMPERATURE("temperatura"),
    WEATHER("clima"),
    TEMPER("temperamento"),
    ASPECT("aspecto")
}

data class Noun(val text: String, val gender: Gender, val kind: NounKind)

data class Adjective(val masculine: String, val feminine: String, val kind: AdjectiveKind) {
    fun agreeingWith(gender: Gender): String = if (gender == Gender.FEMININE) feminine else masculine
}

/** @property third terceira pessoa do singular do presente: "corre", "dorme". */
data class Verb(val infinitive: String, val third: String)

/**
 * As palavras de onde o gerador tira frases-senha e frases com sentido, todas em minúsculas e sem
 * acento (a senha sai em ASCII, que é o que todo sistema aceita).
 *
 * Duas garantias sustentam a conta de entropia do gerador, e a leitura falha se uma delas quebrar:
 * nenhuma palavra-base se repete, e nenhuma forma usada numa frase com sentido pertence a duas
 * classes (um substantivo que também fosse adjetivo deixaria duas receitas diferentes chegarem à
 * mesma senha, e o número de combinações contado seria maior que o real).
 */
class Lexicon private constructor(
    val nouns: List<Noun>,
    val adjectives: List<Adjective>,
    val verbs: List<Verb>,
    /** Todas as palavras-base, sem repetição: é delas que saem as frases-senha. */
    val words: List<String>
) {
    /** As palavras de até [SHORT_WORD_LETTERS] letras, mais fáceis de lembrar e de digitar. */
    val shortWords: List<String> = words.filter { it.length <= SHORT_WORD_LETTERS }

    /**
     * Tudo o que pode aparecer numa senha do gerador: as palavras-base e também os femininos dos
     * adjetivos ("malhada") e as terceiras pessoas dos verbos ("cochila"), que só as frases usam.
     */
    val forms: List<String> = (words + adjectives.map { it.feminine } + verbs.map { it.third }).distinct()

    private val nounsByKind = nouns.groupBy { it.kind }
    private val adjectivesByKind = adjectives.groupBy { it.kind }
    private val nounPools = HashMap<Set<NounKind>, List<Noun>>()
    private val adjectivePools = HashMap<Set<AdjectiveKind>, List<Adjective>>()

    internal fun nounsOf(kinds: Set<NounKind>): List<Noun> = synchronized(nounPools) {
        nounPools.getOrPut(kinds) { NounKind.entries.filter { it in kinds }.flatMap { nounsByKind[it].orEmpty() } }
    }

    internal fun adjectivesOf(kinds: Set<AdjectiveKind>): List<Adjective> = synchronized(adjectivePools) {
        adjectivePools.getOrPut(kinds) { AdjectiveKind.entries.filter { it in kinds }.flatMap { adjectivesByKind[it].orEmpty() } }
    }

    companion object {
        const val SHORT_WORD_LETTERS = 6

        /** Palavras de ligação das frases com sentido; nenhuma palavra do léxico pode coincidir com elas. */
        internal val CONNECTORS = setOf("com", "de", "no", "na")

        private val FILES = listOf("pt_br_substantivos", "pt_br_adjetivos", "pt_br_verbos", "pt_br_palavras")
        private const val MIN_LETTERS = 3
        private const val MAX_LETTERS = 12
        private const val MAX_ERRORS_SHOWN = 10
        private val COMBINING_MARKS = Regex("\\p{Mn}+")
        private val WHITESPACE = Regex("\\s+")

        /** O léxico em português que vai dentro do app. Lido uma vez só, na primeira vez em que é pedido. */
        val portuguese: Lazy<Lexicon> = lazy {
            parse(
                FILES.flatMap { name ->
                    val stream = checkNotNull(Lexicon::class.java.getResourceAsStream("/lexicon/$name.txt")) { "léxico ausente: $name" }
                    stream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
                }
            )
        }

        /**
         * Lê o formato dos arquivos de `resources/lexicon`: um cabeçalho `@ categoria [m|f]` vale para
         * as palavras das linhas seguintes, separadas por espaço. Adjetivo irregular traz o feminino
         * depois da barra (`bom/boa`); verbo traz a terceira pessoa (`correr/corre`).
         *
         * @throws IllegalArgumentException com as primeiras linhas erradas, se houver.
         */
        fun parse(lines: List<String>): Lexicon = Parser().apply { lines.forEachIndexed(::line) }.build()

        internal fun stripAccents(text: String): String = COMBINING_MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
    }

    private class Parser {
        private val nouns = ArrayList<Noun>()
        private val adjectives = ArrayList<Adjective>()
        private val verbs = ArrayList<Verb>()
        private val bases = LinkedHashSet<String>()

        /** Forma usada em frase com sentido -> classe a que pertence. */
        private val phraseForms = HashMap<String, String>()
        private val errors = ArrayList<String>()
        private var section: Section? = null

        private sealed interface Section {
            data class Nouns(val kind: NounKind, val gender: Gender) : Section
            data class Adjectives(val kind: AdjectiveKind) : Section
            data object Verbs : Section
            data object Others : Section
        }

        fun line(index: Int, raw: String) {
            val text = raw.trim()
            if (text.isEmpty() || text.startsWith("#")) return
            val where = "linha ${index + 1}"
            if (text.startsWith("@")) {
                section = header(text.removePrefix("@").trim().split(WHITESPACE)) ?: run {
                    errors += "$where: cabeçalho desconhecido \"$text\""
                    null
                }
                return
            }
            val current = section ?: run {
                errors += "$where: palavras antes de um cabeçalho válido"
                return
            }
            for (token in text.split(WHITESPACE)) entry(current, token, where)
        }

        private fun header(parts: List<String>): Section? {
            val label = parts.firstOrNull() ?: return null
            NounKind.entries.firstOrNull { it.label == label }?.let { kind ->
                val gender = when (parts.getOrNull(1)) {
                    "m" -> Gender.MASCULINE
                    "f" -> Gender.FEMININE
                    else -> return null
                }
                return Section.Nouns(kind, gender)
            }
            AdjectiveKind.entries.firstOrNull { it.label == label }?.let { return Section.Adjectives(it) }
            return when (label) {
                "verbo" -> Section.Verbs
                "palavra" -> Section.Others
                else -> null
            }
        }

        private fun entry(section: Section, token: String, where: String) {
            val parts = token.split('/').map { stripAccents(it) }
            val base = parts[0]
            if (parts.size > 2 || parts.any { !it.all { letter -> letter in 'a'..'z' } }) {
                errors += "$where: \"$token\" tem caractere que não é letra minúscula"
                return
            }
            if (base.length !in MIN_LETTERS..MAX_LETTERS) {
                errors += "$where: \"$token\" tem ${base.length} letras (o aceito é de $MIN_LETTERS a $MAX_LETTERS)"
                return
            }
            if (base in CONNECTORS || !bases.add(base)) {
                errors += "$where: \"$token\" está repetida"
                return
            }
            if (parts.size == 2 && (section is Section.Nouns || section == Section.Others)) {
                errors += "$where: \"$token\" não deveria ter barra"
                return
            }
            when (section) {
                is Section.Nouns -> if (claim(base, "substantivo", where)) nouns += Noun(base, section.gender, section.kind)

                is Section.Adjectives -> {
                    val feminine = parts.getOrNull(1) ?: if (base.endsWith('o')) base.dropLast(1) + "a" else base
                    val formsAreFree = listOf(base, feminine).distinct().map { claim(it, "adjetivo", where) }.all { it }
                    if (formsAreFree) adjectives += Adjective(base, feminine, section.kind)
                }

                Section.Verbs -> {
                    val third = parts.getOrNull(1)
                    if (third == null || third.length < 2) {
                        errors += "$where: o verbo \"$token\" precisa da terceira pessoa (correr/corre)"
                    } else if (claim(third, "verbo", where)) {
                        verbs += Verb(base, third)
                    }
                }

                Section.Others -> Unit
            }
        }

        /** Reserva [form] para uma classe; falha se outra palavra, de qualquer classe, já a usa numa frase. */
        private fun claim(form: String, owner: String, where: String): Boolean {
            val taken = if (form in CONNECTORS) "palavra de ligação" else phraseForms.putIfAbsent(form, owner)
            if (taken != null) errors += "$where: a forma \"$form\" ($owner) já é usada como $taken"
            return taken == null
        }

        fun build(): Lexicon {
            require(errors.isEmpty()) {
                "léxico inválido (${errors.size} erros): " + errors.take(MAX_ERRORS_SHOWN).joinToString("; ")
            }
            return Lexicon(nouns, adjectives, verbs, bases.toList())
        }
    }
}

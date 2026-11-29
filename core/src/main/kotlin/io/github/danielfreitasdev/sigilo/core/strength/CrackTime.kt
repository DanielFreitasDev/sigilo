package io.github.danielfreitasdev.sigilo.core.strength

enum class CrackTimeUnit {
    INSTANT,
    SECONDS,
    MINUTES,
    HOURS,
    DAYS,
    MONTHS,
    YEARS,
    CENTURIES,
    THOUSAND_YEARS,
    MILLION_YEARS,
    BILLION_YEARS,

    /** Mais que a idade do universo (cerca de 13,8 bilhões de anos). */
    ETERNITY
}

/**
 * Tempo estimado de quebra numa escala legível ("3 horas", "12 mil anos"). O texto é montado pela
 * interface; aqui fica só a unidade e a quantidade.
 */
data class CrackTime(val unit: CrackTimeUnit, val amount: Int) {
    companion object {
        private const val MINUTE = 60.0
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR
        private const val MONTH = 30.44 * DAY
        private const val YEAR = 365.25 * DAY
        private const val AGE_OF_UNIVERSE_YEARS = 13.8e9

        fun fromSeconds(seconds: Double): CrackTime {
            val years = seconds / YEAR
            return when {
                seconds < 1 -> CrackTime(CrackTimeUnit.INSTANT, 0)
                seconds < MINUTE -> CrackTime(CrackTimeUnit.SECONDS, seconds.toInt())
                seconds < HOUR -> CrackTime(CrackTimeUnit.MINUTES, (seconds / MINUTE).toInt())
                seconds < DAY -> CrackTime(CrackTimeUnit.HOURS, (seconds / HOUR).toInt())
                seconds < MONTH -> CrackTime(CrackTimeUnit.DAYS, (seconds / DAY).toInt())
                seconds < YEAR -> CrackTime(CrackTimeUnit.MONTHS, (seconds / MONTH).toInt())
                years < 100 -> CrackTime(CrackTimeUnit.YEARS, years.toInt())
                years < 1_000 -> CrackTime(CrackTimeUnit.CENTURIES, (years / 100).toInt())
                years < 1e6 -> CrackTime(CrackTimeUnit.THOUSAND_YEARS, (years / 1_000).toInt())
                years < 1e9 -> CrackTime(CrackTimeUnit.MILLION_YEARS, (years / 1e6).toInt())
                years < AGE_OF_UNIVERSE_YEARS -> CrackTime(CrackTimeUnit.BILLION_YEARS, (years / 1e9).toInt())
                else -> CrackTime(CrackTimeUnit.ETERNITY, 0)
            }
        }
    }
}

package io.github.danielfreitasdev.sigilo.core.security

/**
 * Freio contra tentativa e erro da senha mestra na tela de desbloqueio: depois de alguns erros
 * seguidos, cada novo erro impõe uma espera maior.
 *
 * O Argon2id já torna cada tentativa cara; a espera fecha a porta para quem estiver com o
 * aparelho desbloqueado na mão tentando senhas óbvias uma atrás da outra.
 */
object LockoutPolicy {
    /** Erros seguidos tolerados sem espera (dedo escorregando é normal). */
    const val FREE_ATTEMPTS = 4

    private val WAIT_SECONDS = longArrayOf(30, 60, 300, 900, 1800)

    /** Espera, em milissegundos, imposta depois de [failedAttempts] erros seguidos. */
    fun waitMillisAfter(failedAttempts: Int): Long {
        if (failedAttempts <= FREE_ATTEMPTS) return 0
        val step = (failedAttempts - FREE_ATTEMPTS - 1).coerceAtMost(WAIT_SECONDS.lastIndex)
        return WAIT_SECONDS[step] * 1000
    }
}

package io.github.danielfreitasdev.sigilo.core.crypto

/**
 * Custo do Argon2id, a função que transforma a senha mestra em chave.
 *
 * Quanto mais memória e iterações, mais caro fica para um atacante testar senhas em massa.
 * Os valores ficam gravados no cabeçalho do cofre, então podem ser aumentados no futuro sem
 * quebrar cofres antigos.
 */
data class KdfParams(val memoryKiB: Int, val iterations: Int, val parallelism: Int) {

    /**
     * O cabeçalho de um arquivo é lido ANTES de qualquer autenticação. Sem estes limites, um
     * arquivo de backup malicioso poderia pedir gigabytes de memória ou horas de processamento.
     */
    val isWithinSafeBounds: Boolean
        get() = memoryKiB in MIN_MEMORY_KIB..MAX_MEMORY_KIB &&
            iterations in 1..MAX_ITERATIONS &&
            parallelism in 1..MAX_PARALLELISM

    companion object {
        const val MIN_MEMORY_KIB = 8 * 1024
        const val MAX_MEMORY_KIB = 256 * 1024
        const val MAX_ITERATIONS = 10
        const val MAX_PARALLELISM = 8

        /**
         * 64 MiB, 3 iterações e 4 faixas paralelas: a segunda configuração recomendada pela
         * RFC 9106, bem acima do mínimo da OWASP (19 MiB, 2 iterações). As 4 faixas deixam o
         * celular usar 4 núcleos, o que mantém o desbloqueio rápido sem aliviar para o atacante.
         */
        val DEFAULT = KdfParams(memoryKiB = 64 * 1024, iterations = 3, parallelism = 4)
    }
}

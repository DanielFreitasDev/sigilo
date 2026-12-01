package io.github.danielfreitasdev.sigilo.data

import io.github.danielfreitasdev.sigilo.core.strength.PasswordStrength
import io.github.danielfreitasdev.sigilo.core.strength.StrengthEstimator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * Mede senhas fora da thread da interface. Os dicionários (cerca de 1,5 MB) começam a carregar na
 * abertura do app, para o medidor já estar pronto quando a primeira tela precisar. A lista de
 * palavras do gerador é lida junto, porque o medidor também a consulta: quando o gerador a pede
 * pela primeira vez, ela já está na memória.
 */
class StrengthService(scope: CoroutineScope, private val dispatcher: CoroutineDispatcher) {
    private val estimator: Deferred<StrengthEstimator> = scope.async(dispatcher) { StrengthEstimator() }

    /** @param entropyBits para uma senha sugerida pelo gerador, a entropia da receita, que serve de teto à nota. */
    suspend fun estimate(password: String, relatedWords: List<String> = emptyList(), entropyBits: Double? = null): PasswordStrength =
        withContext(dispatcher) { estimator.await().estimate(password, relatedWords, entropyBits) }
}

package io.github.danielfreitasdev.sigilo.testing

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

/**
 * Roda [block] até o fim a partir de um teste, no lugar do `runBlocking`, sem parar o Looper
 * principal.
 *
 * No Robolectric o teste roda na própria thread principal, e o Looper dela só anda quando o teste
 * manda. Um `runBlocking` ali estaciona a thread: o que o app agendou para a thread principal (o
 * escopo do `AppContainer`, os ViewModels) fica parado junto. Se o [block] depender de uma dessas
 * corrotinas, os dois esperam um pelo outro para sempre. Foi assim que a suíte ficou sete horas
 * parada numa gravação das preferências, logo no começo de um teste: o `BackupManager` lê as
 * preferências a partir do escopo do app assim que é criado, e a inicialização do DataStore estava
 * a meio caminho, com a thread principal estacionada e nenhuma outra thread com trabalho a fazer. A
 * ordem exata dos eventos é rara e não foi reproduzida de propósito.
 *
 * Aqui o [block] roda na thread principal, como antes, mas cada retomada dele passa pelo Looper, que
 * este ajudante faz andar enquanto espera. O relógio simulado do Android não é adiantado.
 *
 * @param timeoutMillis tempo real. Estourar é falha do teste, com mensagem, e não uma suíte parada.
 */
fun <T> runOnMainLooper(timeoutMillis: Long = 60_000, block: suspend CoroutineScope.() -> T): T {
    check(Looper.myLooper() == Looper.getMainLooper()) { "runOnMainLooper é para a thread principal do teste" }
    val scope = CoroutineScope(Dispatchers.Main.immediate)
    val result = scope.async(block = block)
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (!result.isCompleted) {
        if (System.currentTimeMillis() > deadline) {
            result.cancel()
            error("a operação do teste não terminou em $timeoutMillis ms")
        }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(1)
    }
    // Já terminou: devolve o valor na hora, ou relança a falha do bloco.
    return runBlocking { result.await() }
}

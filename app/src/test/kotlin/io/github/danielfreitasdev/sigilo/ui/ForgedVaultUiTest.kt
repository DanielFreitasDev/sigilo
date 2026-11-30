package io.github.danielfreitasdev.sigilo.ui

import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.VaultFile
import io.github.danielfreitasdev.sigilo.core.vault.RestoreResult
import io.github.danielfreitasdev.sigilo.testing.runOnMainLooper
import java.security.SecureRandom
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Um backup pode ter sido montado por outra pessoa, que informa a senha junto. O que passa pela
 * conferência da restauração não pode deixar o app inutilizável depois de gravado.
 */
class ForgedVaultUiTest : ScreenTestBase() {
    /** Um arquivo de cofre que abre com [master] e traz exatamente [json] como conteúdo. */
    private fun forgedBackup(json: String): ByteArray {
        val random = SecureRandom()
        val created = VaultFile.newHeader(master.toCharArray(), fastKdf, random, BouncyCastleArgon2id)
        return VaultFile.seal(created.header, created.vaultKey, json.toByteArray(), random)
    }

    private fun entry(id: String, title: String, since: Long, rotationDays: Int) =
        """{"id":"$id","title":"$title","password":"Senha#1","passwordSince":$since,"rotationDays":$rotationDays,"createdAt":1,"updatedAt":1}"""

    @Test
    fun `itens com identificador igual ao de uma parte fixa da lista nao derrubam a tela inicial`() {
        // "respiro", "vazio" e os demais são as chaves das partes fixas da lista. Antes da correção,
        // um item com um desses identificadores fazia a tela cair a cada abertura do cofre.
        val now = clock.millis()
        val fixedKeys = listOf("cabecalho", "vazio", "nada", "titulo-atencao", "titulo-outras", "respiro")
        val vencidos = fixedKeys.take(3).mapIndexed { i, id -> entry(id, "Vencido $i", since = now - 100L * 86_400_000, rotationDays = 30) }
        val emDia = fixedKeys.drop(3).mapIndexed { i, id -> entry(id, "Em dia $i", since = now, rotationDays = 0) }
        val backup = forgedBackup("""{"schemaVersion":1,"entries":[${(vencidos + emDia).joinToString(",")}]}""")
        runOnMainLooper {
            container.settings.setUsername("Daniel")
            assertEquals(RestoreResult.Success(entryCount = 6), container.vault.restore(backup, master.toCharArray()))
        }

        launch()

        waitFor("Vencido 0")
        waitFor("Em dia 2")
        assertTrue(isShown("Precisam de atenção"))
        assertTrue(isShown("Todas as outras"))
    }

    @Test
    fun `com um so grupo na lista o item de identificador respiro tambem aparece`() {
        val backup =
            forgedBackup("""{"schemaVersion":1,"entries":[${entry("respiro", "Banco", since = clock.millis(), rotationDays = 0)}]}""")
        runOnMainLooper {
            container.settings.setUsername("Daniel")
            assertEquals(RestoreResult.Success(entryCount = 1), container.vault.restore(backup, master.toCharArray()))
        }

        launch()

        waitFor("Banco")
    }
}

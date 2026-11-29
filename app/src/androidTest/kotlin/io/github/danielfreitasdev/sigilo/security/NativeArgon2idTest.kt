package io.github.danielfreitasdev.sigilo.security

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.danielfreitasdev.sigilo.core.crypto.BouncyCastleArgon2id
import io.github.danielfreitasdev.sigilo.core.crypto.KdfParams
import kotlin.system.measureTimeMillis
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Roda num Android de verdade: é o único lugar onde a biblioteca nativa existe. */
@RunWith(AndroidJUnit4::class)
class NativeArgon2idTest {
    private val native = NativeArgon2id()

    @Test
    fun a_biblioteca_nativa_carrega_neste_aparelho() {
        assertTrue(native.isNative)
    }

    @Test
    fun reproduz_o_vetor_de_teste_da_implementacao_de_referencia() {
        val expected = "09316115d5cf24ed5a15a31a3ba326e5cf32edc24702987c02b6566f61913cf7"

        val hash = native.hash("password".toByteArray(), "somesalt".toByteArray(), KdfParams(65536, 2, 1), 32)

        assertContentEquals(expected.hexToByteArray(), hash)
    }

    @Test
    fun da_o_mesmo_resultado_que_a_versao_em_java_com_os_parametros_do_cofre() {
        val password = "frase mestra com acentuação e 123 #!".toByteArray(Charsets.UTF_8)
        val salt = ByteArray(16) { (it * 7 + 3).toByte() }
        lateinit var fromNative: ByteArray
        lateinit var fromJava: ByteArray

        val nativeMillis = measureTimeMillis { fromNative = native.hash(password, salt, KdfParams.DEFAULT, 32) }
        val javaMillis =
            measureTimeMillis { fromJava = BouncyCastleArgon2id.hash(password, salt, KdfParams.DEFAULT, 32) }

        Log.i("SigiloBench", "Argon2id ${KdfParams.DEFAULT}: nativo=${nativeMillis}ms java=${javaMillis}ms")
        assertContentEquals(fromJava, fromNative)
    }

    @Test
    fun da_o_mesmo_resultado_que_a_versao_em_java_em_varias_configuracoes() {
        val password = "outra senha".toByteArray()
        for (params in listOf(
            KdfParams(8192, 1, 1),
            KdfParams(16384, 2, 2),
            KdfParams(32768, 3, 4),
            KdfParams(8192, 4, 8)
        )) {
            for (size in listOf(16, 32, 64)) {
                val salt = ByteArray(16) { (it + size).toByte() }
                assertContentEquals(
                    BouncyCastleArgon2id.hash(password, salt, params, size),
                    native.hash(password, salt, params, size),
                    "$params/$size"
                )
            }
        }
    }
}

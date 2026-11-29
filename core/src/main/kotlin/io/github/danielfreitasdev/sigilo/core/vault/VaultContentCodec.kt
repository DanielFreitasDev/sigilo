package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.crypto.UnsupportedVaultVersionException
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Converte o conteúdo do cofre de e para os bytes que ficam cifrados dentro do arquivo (JSON). */
internal object VaultContentCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Os bytes em claro do conteúdo. Quem chama os zera depois de cifrar. */
    fun encode(content: VaultContent): ByteArray = json.encodeToString(VaultContent.serializer(), content).toByteArray(Charsets.UTF_8)

    /**
     * Lê o conteúdo já decifrado (portanto autêntico) e zera os bytes recebidos. Confere a versão
     * antes de decodificar: os campos desconhecidos são ignorados, então uma versão mais nova
     * perderia em silêncio, na próxima gravação, tudo o que só ela conhece.
     *
     * @throws UnsupportedVaultVersionException se o conteúdo for de uma versão mais nova.
     * @throws InvalidVaultFileException se não for um conteúdo que o Sigilo grava.
     */
    fun decode(payload: ByteArray): VaultContent {
        val content = try {
            val text = payload.toString(Charsets.UTF_8)
            payload.fill(0)
            val tree = json.parseToJsonElement(text) as? JsonObject
                ?: throw InvalidVaultFileException("conteúdo ilegível: não é um objeto")
            val version = when (val field = tree["schemaVersion"]) {
                null -> VaultContent.SCHEMA_VERSION
                is JsonPrimitive -> field.intOrNull ?: throw InvalidVaultFileException("versão do conteúdo inválida")
                else -> throw InvalidVaultFileException("versão do conteúdo inválida")
            }
            if (version > VaultContent.SCHEMA_VERSION) {
                throw UnsupportedVaultVersionException("versão do conteúdo mais nova: $version")
            }
            json.decodeFromJsonElement(VaultContent.serializer(), tree)
        } catch (e: IllegalArgumentException) {
            // Inclui a SerializationException: JSON malformado ou campo com tipo inesperado. Só o nome
            // da classe sobe: a mensagem original pode trazer trechos do conteúdo decifrado.
            throw InvalidVaultFileException("conteúdo ilegível: ${e.javaClass.simpleName}")
        }
        // Dois itens com o mesmo id só existem em arquivo fabricado, e editar um alteraria os dois.
        if (content.entries.distinctBy { it.id }.size != content.entries.size) {
            throw InvalidVaultFileException("itens com identificador repetido")
        }
        return content
    }
}

package io.github.danielfreitasdev.sigilo.core.vault

import io.github.danielfreitasdev.sigilo.core.crypto.InvalidVaultFileException
import io.github.danielfreitasdev.sigilo.core.crypto.UnsupportedVaultVersionException
import io.github.danielfreitasdev.sigilo.core.model.VaultContent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** De onde veio o conteúdo: do cofre deste aparelho ou de um arquivo de fora (restauração). */
internal enum class ContentOrigin { LOCAL, IMPORTED }

/** Converte o conteúdo do cofre de e para os bytes que ficam cifrados dentro do arquivo (JSON). */
internal object VaultContentCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Só a versão do conteúdo, para conferi-la antes de ler o resto. */
    @Serializable
    private class VersionProbe(val schemaVersion: Int = VaultContent.SCHEMA_VERSION)

    /** Os bytes em claro do conteúdo. Privado de propósito: fora daqui só existe [withEncoded], que os zera. */
    private fun encode(content: VaultContent): ByteArray =
        json.encodeToString(VaultContent.serializer(), content).toByteArray(Charsets.UTF_8)

    /** Entrega os bytes em claro do conteúdo a [use] (cifrar, por exemplo) e os zera em seguida, haja o que houver. */
    fun <T> withEncoded(content: VaultContent, use: (ByteArray) -> T): T {
        val plain = encode(content)
        try {
            return use(plain)
        } finally {
            plain.fill(0)
        }
    }

    /**
     * Lê o conteúdo já decifrado (portanto autêntico) e zera os bytes recebidos. Confere a versão
     * antes de decodificar: os campos desconhecidos são ignorados, então uma versão mais nova
     * perderia em silêncio, na próxima gravação, tudo o que só ela conhece.
     *
     * "Autêntico" só quer dizer que quem gravou sabia a senha. Um arquivo de fora pode ter sido
     * fabricado por outra pessoa, que informa a senha junto: dele se exige o que o app sempre
     * garantiu ao gravar (`VaultEntry.isWellFormed`). O cofre deste aparelho nunca é recusado por
     * isso: deixar o dono sem acesso seria pior que qualquer valor estranho, e as telas e os cálculos
     * aguentam esses valores.
     *
     * @throws UnsupportedVaultVersionException se o conteúdo for de uma versão mais nova.
     * @throws InvalidVaultFileException se não for um conteúdo que o Sigilo grava.
     */
    fun decode(payload: ByteArray, origin: ContentOrigin): VaultContent {
        val content = try {
            val text = payload.toString(Charsets.UTF_8)
            payload.fill(0)
            // Duas leituras do texto, direto para os tipos do cofre, sem montar antes a árvore
            // genérica do JSON: o que o cofre não conhece é pulado sem ocupar memória. Com a árvore,
            // um arquivo de fora cheio de lixo (16 MiB de listas vazias, por exemplo) esgotava a
            // memória antes mesmo de a versão ser conferida.
            val version = json.decodeFromString(VersionProbe.serializer(), text).schemaVersion
            if (version > VaultContent.SCHEMA_VERSION) {
                throw UnsupportedVaultVersionException("versão do conteúdo mais nova: $version")
            }
            json.decodeFromString(VaultContent.serializer(), text)
        } catch (e: IllegalArgumentException) {
            // Inclui a SerializationException: JSON malformado ou campo com tipo inesperado. Só o nome
            // da classe sobe: a mensagem original pode trazer trechos do conteúdo decifrado.
            throw InvalidVaultFileException("conteúdo ilegível: ${e.javaClass.simpleName}")
        }
        // Dois itens com o mesmo id só existem em arquivo fabricado, e editar um alteraria os dois.
        if (content.entries.distinctBy { it.id }.size != content.entries.size) {
            throw InvalidVaultFileException("itens com identificador repetido")
        }
        if (origin == ContentOrigin.IMPORTED && (content.schemaVersion < 1 || content.entries.any { !it.isWellFormed })) {
            throw InvalidVaultFileException("conteúdo fora do que o Sigilo grava")
        }
        return content
    }
}

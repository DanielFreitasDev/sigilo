package io.github.danielfreitasdev.sigilo.core.model

import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable

/** Tudo o que fica cifrado dentro do cofre. */
@Serializable
data class VaultContent(val schemaVersion: Int = SCHEMA_VERSION, val entries: List<VaultEntry> = emptyList()) {
    override fun toString(): String = "VaultContent(entries=${entries.size})"

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/** Uma senha que já foi a atual de um item, com o período em que valeu (epoch em milissegundos). */
@Serializable
data class PasswordRecord(val password: String, val since: Long, val until: Long) {
    // Nunca deixar uma senha escapar para log ou relatório de erro por um toString acidental.
    override fun toString(): String = "PasswordRecord(since=$since, until=$until)"
}

/**
 * Um item do cofre: de onde é a senha, a senha atual e todas as anteriores.
 *
 * @property rotationDays de quantos em quantos dias o sistema exige troca; 0 significa sem validade.
 * @property history senhas anteriores, da mais recente para a mais antiga.
 */
@Serializable
data class VaultEntry(
    val id: String,
    val title: String,
    val username: String = "",
    val url: String = "",
    val notes: String = "",
    val password: String,
    val passwordSince: Long,
    val rotationDays: Int = 0,
    val history: List<PasswordRecord> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
) {
    override fun toString(): String = "VaultEntry(id=$id)"

    /**
     * O que o app garante em todo item que grava. Um arquivo de fora que não cumpra isso foi
     * fabricado, e a restauração o recusa.
     */
    val isWellFormed: Boolean
        get() = id.isNotBlank() &&
            title.isNotBlank() &&
            password.isNotEmpty() &&
            rotationDays in 0..EntryDetails.MAX_ROTATION_DAYS &&
            history.none { it.password.isEmpty() }

    /**
     * Momento em que a senha atual vence, ou `null` se o item não tem validade.
     *
     * A data de início é limitada a uma faixa de datas possíveis antes da conta: com um valor
     * absurdo (arquivo fabricado), a soma daria a volta e o item apareceria "vencendo em -600 milhões
     * de dias".
     */
    val expiresAt: Long?
        get() =
            if (rotationDays > 0) {
                passwordSince.coerceIn(0, MAX_TIMESTAMP) + TimeUnit.DAYS.toMillis(rotationDays.toLong())
            } else {
                null
            }

    fun expiry(now: Long): Expiry {
        val deadline = expiresAt ?: return Expiry.None
        val remaining = deadline - now.coerceIn(0, MAX_TIMESTAMP)
        if (remaining <= 0) return Expiry.Expired(daysOverdue = TimeUnit.MILLISECONDS.toDays(-remaining).toDays())
        // Arredonda para cima: faltando 1 hora ainda é "vence em 1 dia", nunca "0 dias".
        val day = TimeUnit.DAYS.toMillis(1)
        val daysLeft = (remaining / day + if (remaining % day == 0L) 0 else 1).toDays()
        return if (daysLeft <= Expiry.WARNING_DAYS) Expiry.Soon(daysLeft) else Expiry.Valid(daysLeft)
    }

    private fun Long.toDays(): Int = coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /**
     * Diz se [candidate] repete a senha atual ou alguma anterior. Sistemas como o GLPI recusam
     * senhas já usadas, então a tela de troca avisa antes de o usuário perder a viagem.
     */
    fun reuseOf(candidate: String): PasswordReuse? = when {
        candidate == password -> PasswordReuse.Current
        else -> history.firstOrNull { it.password == candidate }?.let { PasswordReuse.Previous(usedUntil = it.until) }
    }

    /** Troca a senha: a atual vai para o topo do histórico e o prazo de validade recomeça. */
    fun withNewPassword(newPassword: String, now: Long): VaultEntry {
        require(newPassword.isNotEmpty()) { "a nova senha não pode ser vazia" }
        require(newPassword != password) { "a nova senha é igual à atual" }
        // Se o relógio do aparelho voltou, o período não pode terminar antes de começar.
        val retired = PasswordRecord(password = password, since = passwordSince, until = maxOf(now, passwordSince))
        return copy(password = newPassword, passwordSince = now, history = listOf(retired) + history, updatedAt = now)
    }

    /** Todas as senhas que este item já teve, atual inclusive. */
    val allPasswords: Set<String> get() = buildSet {
        add(password)
        history.mapTo(this) { it.password }
    }

    private companion object {
        /** 31/12/9999, em milissegundos: nenhuma data real passa disso. */
        const val MAX_TIMESTAMP = 253_402_300_799_999L
    }
}

sealed interface PasswordReuse {
    data object Current : PasswordReuse
    data class Previous(val usedUntil: Long) : PasswordReuse
}

sealed interface Expiry {
    data object None : Expiry
    data class Valid(val daysLeft: Int) : Expiry
    data class Soon(val daysLeft: Int) : Expiry
    data class Expired(val daysOverdue: Int) : Expiry

    companion object {
        /** A partir de quantos dias do vencimento o item passa a pedir atenção. */
        const val WARNING_DAYS = 7
    }
}

/** Campos que o usuário edita num item, fora a senha (que tem fluxo próprio, com histórico). */
data class EntryDetails(
    val title: String,
    val username: String = "",
    val url: String = "",
    val notes: String = "",
    val rotationDays: Int = 0
) {
    init {
        require(title.isNotBlank()) { "o item precisa de um nome" }
        require(rotationDays in 0..MAX_ROTATION_DAYS) { "validade fora do intervalo" }
    }

    companion object {
        const val MAX_ROTATION_DAYS = 3650
    }
}

/**
 * O mesmo texto, com cada surrogate solto trocado por U+FFFD (o caractere de substituição).
 *
 * Um surrogate solto é metade de um caractere que ocupa duas posições (um emoji, por exemplo),
 * deixada para trás por um corte de tamanho ou por uma colagem. Ele não tem forma em UTF-8: ao
 * gravar, virava "?" em silêncio, e o que o cofre guardava em disco deixava de ser o que estava na
 * tela. Trocado antes de gravar, memória e disco ficam iguais, e a senha mestra já segue a mesma
 * regra.
 */
fun String.wellFormed(): String {
    if (indices.none { isLoneSurrogate(it) }) return this
    return buildString(length) {
        for (index in this@wellFormed.indices) append(if (this@wellFormed.isLoneSurrogate(index)) REPLACEMENT else this@wellFormed[index])
    }
}

private const val REPLACEMENT = '\uFFFD'

private fun String.isLoneSurrogate(index: Int): Boolean {
    val char = this[index]
    return when {
        char.isHighSurrogate() -> index + 1 >= length || !this[index + 1].isLowSurrogate()
        char.isLowSurrogate() -> index == 0 || !this[index - 1].isHighSurrogate()
        else -> false
    }
}

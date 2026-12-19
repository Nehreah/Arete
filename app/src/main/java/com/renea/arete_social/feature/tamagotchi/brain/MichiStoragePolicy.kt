package com.renea.arete_social.feature.tamagotchi.brain

/** Character budgets before optional JSON decoding. Missing and invalid records are distinct. */
internal object MichiStoragePolicy {
    const val MEMORY_CHARS = 128 * 1024
    const val CHAT_CHARS = 256 * 1024
    const val ENCOUNTER_CHARS = 1024 * 1024
    const val PERSONALITY_CHARS = 64 * 1024
    const val ROUTINE_CHARS = 128 * 1024

    fun checked(raw: String?, limit: Int): String? {
        require(limit > 0)
        if (raw != null) require(raw.length in 1..limit) { "Invalid optional Michi record size" }
        return raw
    }

    fun canAccess(isOwner: Boolean, foreground: Boolean, owner: String, petOwner: String, session: String?): Boolean =
        isOwner && foreground && owner.isNotBlank() && petOwner == owner && session == owner
}

/** Session-wide blocked-user predicate for local Michi stores. */
internal object MichiBloqueo {
    @Volatile
    var esUsuarioBloqueado: (String) -> Boolean = { false }

    fun bloqueado(usuarioId: String?): Boolean =
        !usuarioId.isNullOrBlank() && runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)
}

package com.renea.arete_social.feature.tamagotchi.brain

fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok) { "Check ${checks + 1}" }; checks++ }
    val limits = listOf(MichiStoragePolicy.MEMORY_CHARS, MichiStoragePolicy.CHAT_CHARS,
        MichiStoragePolicy.ENCOUNTER_CHARS, MichiStoragePolicy.PERSONALITY_CHARS, MichiStoragePolicy.ROUTINE_CHARS)
    for (limit in limits) {
        verify(MichiStoragePolicy.checked(null, limit) == null)
        for (length in listOf(0, 1, 2, limit - 1, limit, limit + 1)) {
            val raw = "x".repeat(length)
            val result = runCatching { MichiStoragePolicy.checked(raw, limit) }
            verify(result.isSuccess == (length in 1..limit))
            if (result.isSuccess) verify(result.getOrThrow() === raw)
        }
    }
    verify(runCatching { MichiStoragePolicy.checked(null, 0) }.isFailure)
    val identities = listOf("", " ", "a", "b", "ab", "á")
    for (owner in identities) for (pet in identities) for (session in identities + listOf(null))
        for (local in listOf(false, true)) for (foreground in listOf(false, true)) {
            val expected = local && foreground && owner.trim().isNotEmpty() && pet == owner && session == owner
            verify(MichiStoragePolicy.canAccess(local, foreground, owner, pet, session) == expected)
        }
    println("Fase 15: $checks comprobaciones JVM superadas (tamaño y acceso).")
}

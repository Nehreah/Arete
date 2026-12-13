package com.renea.arete_social.feature.tamagotchi.brain
fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value) { "Fallo ${checks+1}" }; checks++ }
    val base = 1_800_000_000_000L
    val empty = MichiMemory()
    fun care(i: Int, time: Long = base + i) = MichiEpisode("ticket-$i", MichiMemoryKind.DRINK, time, room = "studio")
    fun game(i: Int, time: Long = base + i) = MichiEpisode("ticket-$i", MichiMemoryKind.SNAKE, time, extraXp = 2)
    var memory = empty
    for (i in 0 until 1000) {
        val now = base + i
        memory = memory.record(care(i), now)
        verify(memory.episodes.size == minOf(i+1, 300))
        verify(memory.episodes.first() == care(i))
        verify(memory.record(care(i), now) == memory)
        verify(memory.episodes.map { it.id }.distinct().size == memory.episodes.size)
        verify(memory.recent(now).size == minOf(i+1, 20))
        verify(memory.recent(now, MichiMemoryKind.SNAKE).isEmpty())
    }
    val now = base + 1000
    val mixed = memory.record(game(999, now), now)
    verify(mixed.episodes.size == 300)
    verify(mixed.recent(now, MichiMemoryKind.SNAKE).single().extraXp == 2)
    verify(mixed.episodes.count { it.sourceId == "ticket-999" } == 2)
    verify(mixed.edit(MichiMemoryEdit.Delete("game:ticket-999"), now).recent(now, MichiMemoryKind.SNAKE).isEmpty())
    val off = mixed.edit(MichiMemoryEdit.Learning(false), now)
    verify(off.record(care(1000, now), now) == off)
    verify(off.edit(MichiMemoryEdit.Favorite(MichiFavorite.HANGMAN), now).favorite == MichiFavorite.HANGMAN)
    val cleared = off.edit(MichiMemoryEdit.Clear, now)
    verify(cleared.episodes.isEmpty() && !cleared.learning && cleared.favorite == null)
    val expired = mixed.normalized(now + MichiMemory.RETENTION)
    verify(expired.episodes.isEmpty())
    verify(expired.normalized(now).episodes.isEmpty())
    verify(expired.record(care(1000, now), now) == expired)
    val exact = empty.record(care(0), base)
    verify(exact.recent(base + MichiMemory.RETENTION - 1).size == 1)
    verify(exact.recent(base + MichiMemory.RETENTION).isEmpty())
    for (room in MichiMemory.ROOMS) for (kind in MichiMemoryKind.entries.filterNot { it.isGame }) {
        val e = MichiEpisode("x", kind, base, room = room)
        verify(empty.record(e, base).episodes.single() == e)
        verify(empty.record(e.copy(room = "private"), base).episodes.isEmpty())
        verify(empty.record(e.copy(extraXp = 1), base).episodes.isEmpty())
        verify(empty.record(e.copy(sourceId = "text with spaces"), base).episodes.isEmpty())
        verify(empty.record(e.copy(observedAt = base + 1), base).episodes.isEmpty())
    }
    for (kind in MichiMemoryKind.entries.filter { it.isGame }) {
        val e = MichiEpisode("g", kind, base, extraXp = 0)
        verify(empty.record(e, base).episodes.single() == e)
        verify(empty.record(e.copy(extraXp = -1), base).episodes.isEmpty())
        verify(empty.record(e.copy(room = "studio"), base).episodes.isEmpty())
        verify(empty.record(e.copy(extraXp = null), base).episodes.isEmpty())
    }
    val keys = (0..20).flatMap { owner -> (0..20).flatMap { char -> (0..2).map { birth -> MichiMemory.key("o$owner", "c$char", birth.toLong()) } } }
    verify(keys.distinct().size == keys.size)
    verify(MichiMemory.key("a:b", "c", 1) != MichiMemory.key("a", "b:c", 1))
    verify(MichiMemory.key("a", "b", 1) == MichiMemory.key("a", "b", 1))
    println("Fase 09: $checks comprobaciones JVM del dominio superadas; ${keys.size} claves distintas verificadas.")
}

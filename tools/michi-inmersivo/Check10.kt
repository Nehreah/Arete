import com.renea.arete_social.feature.tamagotchi.brain.*
import java.time.Instant
import java.time.ZoneId

fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok) { "Check ${checks+1}" }; checks++ }
    val now = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
    val zone = ZoneId.of("America/Bogota")
    val episodes = listOf(MichiEpisode("s1", MichiMemoryKind.SNAKE, now-1000, extraXp=5), MichiEpisode("h1", MichiMemoryKind.HANGMAN, now-86400000, extraXp=3), MichiEpisode("f1", MichiMemoryKind.FEED, now-2000, room="lounge"))
    val memory = MichiMemory(favorite=MichiFavorite.SNAKE, episodes=episodes)
    val facts = MichiChatFacts("CURIOSO", 40, 55, 70, 80, 60, 99, false, false, false, memory, "Observar el PC")
    fun answer(q: String, f: MichiChatFacts=facts, p: MichiChatTopic?=null) = MichiConversation.respond(q,f,now,zone,p)
    val cases = mapOf("Hola" to MichiChatTopic.GREETING, "¿Cómo estás?" to MichiChatTopic.NEEDS, "¿Tienes hambre?" to MichiChatTopic.HUNGER, "¿Sed?" to MichiChatTopic.WATER, "¿Energía?" to MichiChatTopic.ENERGY, "¿Ánimo?" to MichiChatTopic.MOOD, "salud" to MichiChatTopic.HEALTH, "limpieza" to MichiChatTopic.HYGIENE, "¿Qué hiciste hoy?" to MichiChatTopic.MEMORY, "¿Partidas?" to MichiChatTopic.GAMES, "favorito" to MichiChatTopic.FAVORITE, "rutina" to MichiChatTopic.ROUTINE, "eventos" to MichiChatTopic.SOCIAL, "ayuda" to MichiChatTopic.HELP, "xyz" to MichiChatTopic.UNKNOWN)
    for ((q,t) in cases) { verify(answer(q).first==t); verify(answer(q.uppercase()).first==t) }
    verify("55%" in answer("sed").second); verify("40%" in answer("hambre").second)
    verify("2 registro(s)" in answer("qué hiciste hoy").second)
    verify("1 registro(s)" in answer("partidas ayer").second)
    verify("Hangman" in answer("y ayer",p=MichiChatTopic.GAMES).second)
    verify("Bug Eater" !in answer("partidas ayer").second)
    verify("No tengo actividades" in answer("hangman hoy").second)
    verify("No puedo consultar" in answer("recuerdos",facts.copy(memory=null)).second)
    verify("No tengo actividades" in answer("recuerdos",facts.copy(memory=memory.copy(episodes=emptyList()))).second)
    verify("no una actividad ya realizada" in answer("rutina").second)
    verify("No tengo una rutina" in answer("rutina",facts.copy(routine=null)).second)
    verify("Todavía no tengo acceso" in answer("amigos").second)
    verify("No tengo una respuesta fiable" in answer("xyz").second)
    verify("Bug Eater" in answer("favorito").second)
    verify("No tengo una actividad" in answer("favorito",facts.copy(memory=memory.copy(favorite=null))).second)
    verify(MichiConversation.cleanInput("  \u0000hola ")=="hola")
    verify(MichiConversation.cleanInput("x".repeat(1000)).length==400)
    verify(MichiConversation.cleanInput(" \n ").isEmpty())
    val styles = listOf("ENERGETICO","TRANQUILO","CURIOSO","SOCIABLE","GLOTON","ARTISTA")
    for (style in styles) for (n in 0..100) {
        val f=facts.copy(temperament=style, hydration=n, hunger=n, energy=n, health=n, hygiene=n, happiness=n)
        for (q in listOf("sed","hambre","energía","salud","limpieza","ánimo")) verify("$n%" in answer(q,f).second)
    }
    var history=MichiChatHistory(save=true)
    for (i in 1..150) {
        val t=MichiChatTurn("id$i",now+i,"hola","respuesta",MichiChatTopic.GREETING)
        history=history.append(t,now+i); verify(history.turns.size==minOf(i,60)); verify(history.append(t,now+i)==history)
        verify(MichiChatHistory().append(t,now+i).turns.isEmpty())
    }
    verify(history.normalized(now+MichiChatHistory.RETENTION+151).turns.isEmpty())
    verify(history.copy(save=false).normalized(now+151).turns.isEmpty())
    verify(history.append(MichiChatTurn("old",now,"hola","respuesta",MichiChatTopic.GREETING),now).turns==history.turns)
    verify(history.copy(turns=emptyList()).normalized(now+151).turns.isEmpty())
    println("Fase 10: $checks comprobaciones JVM del dominio superadas.")
}

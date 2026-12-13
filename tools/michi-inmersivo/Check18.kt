import com.renea.arete_social.feature.tamagotchi.brain.*
import java.time.Instant
import java.time.ZoneId
fun main() {
    var checks = 0
    fun verify(ok: Boolean, description: String) { check(ok) { "Check ${checks+1}: $description" }; checks++ }
    val now = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
    val zone = ZoneId.of("America/Bogota")
    val day = 86_400_000L
    val memory = MichiMemory(episodes=listOf(
        MichiEpisode("s1",MichiMemoryKind.SNAKE,now-1000,extraXp=5),
        MichiEpisode("s2",MichiMemoryKind.SNAKE,now-day,extraXp=7),
        MichiEpisode("h1",MichiMemoryKind.HANGMAN,now-day-1000,extraXp=3),
        MichiEpisode("w1",MichiMemoryKind.DRINK,now-500,room="lounge"),
        MichiEpisode("w2",MichiMemoryKind.DRINK,now-day,room="laboratory"),
        MichiEpisode("f1",MichiMemoryKind.FEED,now-2000,room="laboratory"),
        MichiEpisode("s3",MichiMemoryKind.SNAKE,now-7*day,extraXp=100)
    ))
    val facts=MichiChatFacts("CURIOSO",40,55,70,80,60,99,false,false,false,memory,"Observar el PC")
    fun answer(q:String, prior:MichiLocalQuery?=null, f:MichiChatFacts=facts) = MichiConversation.respond(q,f,now,zone,prior?.topic,prior)
    fun query(q:String, prior:MichiLocalQuery?=null) = MichiConversation.localQuery(q,prior?.topic,prior)
    val snake=query("¿Cuántas partidas de Bug Eater hoy?")!!
    verify(snake.kinds==setOf(MichiMemoryKind.SNAKE) && snake.period==MichiQueryPeriod.TODAY && snake.mode==MichiAnswerMode.COUNT,"scope")
    val yesterday=query("¿Y ayer?",snake)!!
    verify(yesterday.kinds==snake.kinds && yesterday.period==MichiQueryPeriod.YESTERDAY,"carry game")
    verify("1 registro(s)" in answer("¿Y ayer?",snake).second,"count snake yesterday")
    verify("7 XP extra" in answer("¿Cuánta XP?",yesterday).second,"XP scope")
    verify("12 XP extra" in answer("¿Cuánta XP de Bug Eater en los últimos 7 días?").second,"seven calendar days")
    verify("12 XP extra" in answer("¿Cuánta XP de Bug Eater esta semana?").second,"current calendar week")
    verify("100 XP extra" in answer("¿Cuánta XP de Bug Eater la semana pasada?").second,"previous calendar week")
    verify(answer("¿Tienes hambre y sed?").second.let { "40%" in it && "55%" in it },"two current stats")
    verify("Hangman" in answer("última partida de ahorcado").second,"Spanish alias")
    verify("Bebió agua" in answer("¿Bebiste agua ayer en laboratorio?").second,"room and date")
    verify("No tengo actividades" in answer("¿Bebiste agua ayer en sala?").second,"wrong room")
    verify("Comió croquetas" in answer("¿Comiste hoy?").second,"past food")
    verify("55%" in answer("¿Tienes sed?").second,"current water")
    verify("No guardo un historial" in answer("¿Cuánta energía tenías ayer?").second,"historical stat")
    verify("No guardo un historial" in answer("¿Hidratación ayer?").second,"historical hydration")
    verify(query("¿Hidratación ayer?")==null,"no misleading scope")
    verify("De nada" in answer("Muchas gracias").second,"thanks")
    verify("Hasta luego" in answer("hasta luego").second,"farewell")
    verify(query("eventos hoy",snake)==null && answer("eventos hoy",snake).first==MichiChatTopic.SOCIAL,"social priority")
    verify(query("simula una conversación",snake)==null,"social simulation")
    verify(query("hola",snake)==null,"reset on unrelated")
    verify("No puedo consultar" in answer("partidas",f=facts.copy(memory=null)).second,"unavailable memory")
    verify("No tengo actividades" in answer("partidas",f=facts.copy(memory=memory.copy(episodes=emptyList()))).second,"empty memory")
    for (t in listOf("ENERGETICO","TRANQUILO","CURIOSO","SOCIABLE","GLOTON","ARTISTA")) {
        val f=facts.copy(temperament=t)
        for (n in 0..100) {
            val g=f.copy(hydration=n,hunger=n,energy=n,health=n,hygiene=n,happiness=n)
            for (word in listOf("sed","hambre","energía","salud","higiene","ánimo")) verify("$n%" in answer(word,f=g).second,"current stats $t $word $n")
        }
        for (word in listOf("ayer","anteayer","hoy","cuántas veces","la última","cuánta XP","últimos siete días")) {
            val q=query(word,snake)!!
            verify(q.kinds==snake.kinds,"follow-up $word")
            verify(answer(word,snake,f).second.length<=1200,"reply length")
        }
    }
    val midnight=Instant.parse("2026-12-12T05:00:00Z").toEpochMilli()
    val mf=facts.copy(memory=MichiMemory(episodes=listOf(MichiEpisode("m1",MichiMemoryKind.DRINK,midnight-1,room="lounge"),MichiEpisode("m2",MichiMemoryKind.DRINK,midnight,room="lounge"))))
    verify("1 registro(s)" in MichiConversation.respond("bebiste hoy",mf,midnight,zone).second,"local midnight today")
    verify("1 registro(s)" in MichiConversation.respond("bebiste ayer",mf,midnight,zone).second,"local midnight yesterday")
    println("Fase 18: $checks comprobaciones JVM superadas.")
}

import com.renea.arete_social.feature.tamagotchi.logic.*
import com.renea.arete_social.feature.tamagotchi.model.*
private var checks = 0
private fun verify(value: Boolean) { check(value) { "Fallo en comprobación ${checks+1}" }; checks++ }
private const val now = 1_800_000_000_000L
private fun pet() = PetEntity("owner", "Michi", stage = PetStage.ADULTO, personajeId = "cat", birthMillis = now-90_000_000L,
    lastTickMillis = now, hunger = 55, energy = 65, hygiene = 50, hydration = 40, health = 45, isSick = true,
    chispas = 3, medicinas = 3, lastDayResetMillis = inicioDiaMillis(now))
private fun confirm(p: PetEntity, l: HabitatCareLedger, t: HabitatCareTicket, at: Long = now) = HabitatCareTransactions.confirm(p,l,t,at)
fun main() {
    for (room in listOf("sanctuary", "lounge", "arcade", "laboratory", "studio")) for (kind in HabitatCareKind.entries) {
        val p = if (kind == HabitatCareKind.WAKE) pet().copy(isSleeping=true,duermeDesdeMillis=now-PetBalance.SLEEP_MILLIS_FOR_TURBO) else pet()
        val t = HabitatCareTicket.create(p,kind,room,now)
        val d = confirm(p,HabitatCareLedger(),t)
        verify(d.write && d.result.exito && d.ledger.receipts.size == 1)
        val expected = when(kind) {
            HabitatCareKind.FEED -> p.alimentar(FoodType.RACION_SOLAR,now)
            HabitatCareKind.SOLAR -> p.alimentar(FoodType.CHISPA_SOCIAL,now)
            HabitatCareKind.DRINK -> p.beber(now)
            HabitatCareKind.PLAY -> p.jugar(now)
            HabitatCareKind.CLEAN -> p.banar(now)
            HabitatCareKind.HEAL -> p.curar(now)
            HabitatCareKind.SLEEP -> p.setHabitatSleep(true,room,now)
            HabitatCareKind.WAKE -> p.setHabitatSleep(false,room,now)
        }
        verify(d.pet == expected.pet)
        repeat(50) { n ->
            val duplicate = confirm(d.pet,d.ledger,t,now+n)
            verify(!duplicate.write && duplicate.result.exito && duplicate.pet == d.pet && duplicate.ledger == d.ledger)
        }
        verify(!confirm(d.pet,d.ledger,t.copy(room="other"),now+1).write)
        verify(!confirm(d.pet,d.ledger,t.copy(kind=if(kind==HabitatCareKind.PLAY) HabitatCareKind.HEAL else HabitatCareKind.PLAY),now+1).write)
        verify(!confirm(p.copy(personajeId="different"),HabitatCareLedger(),t).write)
        verify(!confirm(p.copy(birthMillis=p.birthMillis+1),HabitatCareLedger(),t).write)
        verify(!confirm(p.copy(petType=PetType.PERRO),HabitatCareLedger(),t).write)
        verify(!confirm(p,HabitatCareLedger(),t,now+HabitatCareTransactions.TTL_MS+1).write)
        verify(!confirm(p,HabitatCareLedger(),t.copy(issuedAt=now+1)).write)
        val egg = p.copy(stage=PetStage.HUEVO)
        val denied = confirm(egg,HabitatCareLedger(),t)
        verify(denied.write && denied.result==ResultadoCuidado.HUEVO && denied.pet==egg)
        verify(!confirm(p,denied.ledger,t).write && !confirm(p,denied.ledger,t).result.exito)
        verify(confirm(p.copy(isCorrupted=true),HabitatCareLedger(),t).result==ResultadoCuidado.FUERA_DE_LINEA)
    }
    val p = pet()
    for ((kind, unavailable, result) in listOf(
        Triple(HabitatCareKind.SOLAR,p.copy(chispas=0),ResultadoCuidado.SIN_CHISPAS),
        Triple(HabitatCareKind.FEED,p.copy(hunger=100),ResultadoCuidado.NO_TIENE_HAMBRE),
        Triple(HabitatCareKind.DRINK,p.copy(hydration=100),ResultadoCuidado.NO_TIENE_SED),
        Triple(HabitatCareKind.HEAL,p.copy(medicinas=0),ResultadoCuidado.SIN_MEDICINA),
        Triple(HabitatCareKind.CLEAN,p.copy(hygiene=100),ResultadoCuidado.YA_LIMPIA),
        Triple(HabitatCareKind.PLAY,p.copy(energy=0),ResultadoCuidado.POCA_ENERGIA),
        Triple(HabitatCareKind.SLEEP,p.copy(energy=100),ResultadoCuidado.NO_TIENE_SUENO))) {
        val ticket=HabitatCareTicket.create(p,kind,"lounge",now)
        val d=confirm(unavailable,HabitatCareLedger(),ticket)
        verify(d.result==result && d.pet==unavailable)
        verify(!confirm(p,d.ledger,ticket).write)
    }
    val old=HabitatCareTicket.create(p,HabitatCareKind.WAKE,"lounge",now)
    var ledger=confirm(p,HabitatCareLedger(),old).ledger
    verify(confirm(p,HabitatCareLedger(),old).pet==p)
    repeat(HabitatCareTransactions.MAX_RECEIPTS-1) {
        val d=confirm(p,ledger,HabitatCareTicket.create(p,HabitatCareKind.WAKE,"lounge",now))
        verify(d.write); ledger=d.ledger
    }
    verify(!confirm(p,ledger,HabitatCareTicket.create(p,HabitatCareKind.WAKE,"lounge",now)).write)
    val later=now+HabitatCareTransactions.TTL_MS+1
    ledger=confirm(p,ledger,HabitatCareTicket.create(p,HabitatCareKind.WAKE,"lounge",later),later).ledger
    verify(ledger.receipts.size==1)
    verify(!confirm(p,ledger,old,now).write)
    for (activity in TipoActividadJuego.entries) {
        val open=SesionesJuego.abrir(p,LibroSesionesJuego(),"game",now,activity)
        verify(open.resultado==AperturaSesionJuego.Abierta)
        val abandon=SesionesJuego.cerrar(p,open.libro,"game",RecompensaJuego.Ninguna,now+1)
        verify(abandon.pet==p && abandon.resultado==CierreSesionJuego.Descartado)
        val noReward=SesionesJuego.cerrar(p,abandon.libro,"game",RecompensaJuego(true,20),now+2)
        verify(noReward.pet==p && noReward.resultado==CierreSesionJuego.YaCerrada)
        val won=SesionesJuego.cerrar(p,open.libro,"game",RecompensaJuego(true,20),now+1)
        verify(won.resultado is CierreSesionJuego.Aplicado)
        repeat(50) { n ->
            val dup=SesionesJuego.cerrar(won.pet,won.libro,"game",RecompensaJuego(true,20),now+2+n)
            verify(dup.pet==won.pet && dup.resultado==CierreSesionJuego.YaCerrada)
        }
        val expired=SesionesJuego.cerrar(p,open.libro,"game",RecompensaJuego(true,20),now+SesionesJuego.ABIERTA_CADUCA_MILLIS+1)
        verify(expired.pet==p && expired.resultado==CierreSesionJuego.Descartado)
    }
    println("Fase 04: $checks comprobaciones de dominio superadas (sin Android ni serialización real)")
}

package com.renea.arete_social.feature.tamagotchi.brain

import com.renea.arete_social.domain.model.PerfilIntereses
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

/** Contexto de lectura efímero. Nunca se serializa ni se añade a recuerdos. */
enum class MichiContextKind(val label: String) { FRIEND("Amistades"), PET("Michis"), EVENT("Eventos"), COMMUNITY("Comunidades"), PLACE("Lugares") }
data class MichiContextFact(val kind: MichiContextKind, val sourceId: String, val title: String,
    val observedAt: Long, val expiresAt: Long, val public: Boolean, val authorized: Boolean,
    val blocked: Boolean = false, val eventAt: Long? = null, val detail: String? = null)
data class MichiContextSnapshot(val ownerId: String, val capturedAt: Long, val facts: List<MichiContextFact>)
fun interface MichiContextProvider {
    val interesesParaEventos: StateFlow<PerfilIntereses>? get() = null
    suspend fun read(ownerId: String, kinds: Set<MichiContextKind>): MichiContextSnapshot?
}
object MichiAccessPolicy {
    const val VIEW_MS = 20_000L
    const val PROFILE_MS = 5 * 60_000L
    const val MAX_PER_KIND = 5
    fun fresh(at: Long, now: Long, age: Long) = at > 0 && now >= at && now - at < age
    fun text(value: String): String = value.filter { !it.isISOControl() && Character.getType(it) != Character.FORMAT.toInt() }
        .replace(Regex("\\s+"), " ").trim().take(80).trim()
    fun eligible(fact: MichiContextFact, now: Long): Boolean = fact.public && fact.authorized && !fact.blocked &&
        fact.sourceId.isNotBlank() && text(fact.title).isNotBlank() && fresh(fact.observedAt, now, PROFILE_MS) &&
        now < fact.expiresAt && (fact.kind != MichiContextKind.EVENT || (fact.eventAt ?: 0) > now)
    fun requested(question: String): Set<MichiContextKind> {
        val words = Normalizer.normalize(question.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").split(' ').toSet()
        return buildSet {
            if (words.any { it in setOf("amigo", "amigos", "amistad", "amistades", "amiga", "amigas") }) add(MichiContextKind.FRIEND)
            if (words.any { it in setOf("michis", "mascotas") } || MichiSocialPreview.intent(question) == MichiSocialIntent.SIMULATION) add(MichiContextKind.PET)
            if (words.any { it in setOf("evento", "eventos", "novedad", "novedades") }) add(MichiContextKind.EVENT)
            if (words.any { it in setOf("grupo", "grupos", "comunidad", "comunidades") }) add(MichiContextKind.COMMUNITY)
            if (words.any { it in setOf("sitio", "sitios", "lugar", "lugares") }) add(MichiContextKind.PLACE)
        }
    }
    fun visible(snapshot: MichiContextSnapshot?, owner: String, kinds: Set<MichiContextKind>, now: Long): List<MichiContextFact> {
        if (snapshot == null || owner.isBlank() || snapshot.ownerId != owner || !fresh(snapshot.capturedAt, now, VIEW_MS)) return emptyList()
        return kinds.sortedBy { it.ordinal }.flatMap { kind -> snapshot.facts.asSequence().filter { it.kind == kind && eligible(it, now) }
            .distinctBy { it.sourceId }.take(MAX_PER_KIND).toList() }
    }
    fun answer(snapshot: MichiContextSnapshot?, owner: String, kinds: Set<MichiContextKind>, now: Long, zone: ZoneId): String {
        if (snapshot == null || snapshot.ownerId != owner || !fresh(snapshot.capturedAt, now, VIEW_MS))
            return "No puedo verificar el contexto de Areté en esta consulta."
        val facts = visible(snapshot, owner, kinds, now)
        if (facts.isEmpty()) return "No tengo resultados públicos verificables en la copia local de Areté para esta consulta. Puede haber información no sincronizada."
        val formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ROOT).withZone(zone)
        return ("Según los datos públicos disponibles localmente (pueden no estar actualizados): " + facts.groupBy { it.kind }.entries.joinToString(" | ") { (kind, items) ->
            kind.label + ": " + items.joinToString("; ") { f ->
                "«${text(f.title)}»" + (if (kind == MichiContextKind.EVENT) f.eventAt?.let { " (${formatter.format(Instant.ofEpochMilli(it))})" }.orEmpty() else "") +
                    (if (kind == MichiContextKind.PET) f.detail?.let { " — «${text(it)}»" }.orEmpty() else "")
            }
        }).take(1150)
    }
}


/** A fictional scene is a read-only preview, never a receipt or a sent message. */
enum class MichiSocialIntent { NONE, SIMULATION, HISTORY, EXCHANGE }
object MichiSocialPreview {
    fun intent(question: String): MichiSocialIntent {
        val words = Normalizer.normalize(question.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim().split(' ').toSet()
        fun any(vararg keys: String) = keys.any { it in words }
        return when {
            any("simula", "simular", "simulacion", "ficticia", "ficticio", "imagina") &&
                any("michi", "michis", "mascota", "mascotas", "conversacion", "charla", "dialogo") -> MichiSocialIntent.SIMULATION
            any("envia", "enviar", "manda", "mandar", "invita", "invitar", "contacta") &&
                any("michi", "michis", "mascota", "mascotas", "amigo", "amigos", "mensaje", "mensajes") -> MichiSocialIntent.EXCHANGE
            any("hablado", "conversado", "chateado", "encontrado", "encuentro", "encuentros", "visita", "visitas", "recibido") &&
                any("michi", "michis", "mascota", "mascotas", "ellos", "ellas", "amigos", "mensaje", "mensajes") -> MichiSocialIntent.HISTORY
            else -> MichiSocialIntent.NONE
        }
    }
    fun answer(intent: MichiSocialIntent, facts: MichiChatFacts, now: Long): String = when (intent) {
        MichiSocialIntent.HISTORY -> facts.confirmedEncounters?.let { count ->
            if (count == 0) "No tengo encuentros firmados guardados en los últimos 30 días. Las simulaciones y el Mundo Social se mantienen separados."
            else "Tengo $count encuentro(s) firmado(s) registrado(s) en los últimos 30 días. Es un historial local, no una confirmación de permisos actuales."
        } ?: "No puedo verificar conversaciones ni encuentros de este Michi con otros todavía. Los registros del Mundo Social se mantienen separados."
        MichiSocialIntent.EXCHANGE -> "No he enviado ningún mensaje ni invitación. El chat no envía mensajes sociales; las pruebas autorizadas se gestionan por separado en Conexión social."
        MichiSocialIntent.SIMULATION -> {
            val partner = if (facts.contextEnabled) MichiAccessPolicy.visible(facts.context, facts.ownerId, setOf(MichiContextKind.PET), now).firstOrNull() else null
            val title = partner?.let { MichiAccessPolicy.text(it.title) }
            val intro = when (facts.temperament) {
                "ENERGETICO" -> "¡A explorar el hábitat!"
                "TRANQUILO" -> "Podríamos observar el paisaje."
                "CURIOSO" -> "¿Qué habrá en el siguiente rincón?"
                "SOCIABLE" -> "¡Una escena de juego compartido!"
                "GLOTON" -> "Exploremos cerca del comedero."
                "ARTISTA" -> "Observemos los colores del escenario."
                else -> "Exploremos el hábitat."
            }
            "SIMULACIÓN FICTICIA · No ocurrió ni se envió ningún mensaje. " +
                (title?.let { "Personaje inspirado en un dato público local: «$it». " } ?: "Personaje genérico ficticio, sin datos de otras personas. ") +
                "Mi Michi: $intro Otro Michi (ficción): Podemos imaginar una aventura en el escenario."
        }
        MichiSocialIntent.NONE -> "No hay una interacción social solicitada."
    }
}

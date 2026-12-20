package com.renea.arete_social.feature.tamagotchi.data

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareKind
import com.renea.arete_social.feature.tamagotchi.logic.AccionResultado
import com.renea.arete_social.feature.tamagotchi.logic.SesionesJuego
import com.renea.arete_social.feature.tamagotchi.logic.acariciar
import com.renea.arete_social.feature.tamagotchi.logic.alimentar
import com.renea.arete_social.feature.tamagotchi.logic.alternarSueno
import com.renea.arete_social.feature.tamagotchi.logic.setHabitatSleep
import com.renea.arete_social.feature.tamagotchi.logic.applyTick
import com.renea.arete_social.feature.tamagotchi.logic.banar
import com.renea.arete_social.feature.tamagotchi.logic.beber
import com.renea.arete_social.feature.tamagotchi.logic.curar
import com.renea.arete_social.feature.tamagotchi.logic.ganarChispaPorEncuentro
import com.renea.arete_social.feature.tamagotchi.logic.inicioDiaMillis
import com.renea.arete_social.feature.tamagotchi.logic.jugar
import com.renea.arete_social.feature.tamagotchi.logic.recibirChispas
import com.renea.arete_social.feature.tamagotchi.logic.recibirMedicina
import com.renea.arete_social.feature.tamagotchi.logic.regalarChispas
import com.renea.arete_social.feature.tamagotchi.logic.renombrar
import com.renea.arete_social.feature.tamagotchi.logic.reiniciar
import com.renea.arete_social.feature.personajes.model.Temperamento
import com.renea.arete_social.feature.tamagotchi.model.AperturaSesionJuego
import com.renea.arete_social.feature.tamagotchi.model.CierreSesionJuego
import com.renea.arete_social.feature.tamagotchi.model.FoodType
import com.renea.arete_social.feature.tamagotchi.model.LibroSesionesJuego
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.model.PetType
import com.renea.arete_social.feature.tamagotchi.model.RecompensaJuego
import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import com.renea.arete_social.feature.tamagotchi.model.TipoActividadJuego
import com.renea.arete_social.feature.tamagotchi.logic.HabitatCareTransactions
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareLedger
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareTicket
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Implementación 100 % offline, reactiva y persistente de [PetRepository]
 * (SharedPreferences + kotlinx.serialization). Todas las escrituras pasan por un [Mutex],
 * así dos acciones simultáneas nunca se pisan.
 */
class PetRepositoryLocal(
    context: Context,
    private val esUsuarioBloqueado: (String) -> Boolean = { false },
    private val factorDesgaste: () -> Double = { 1.0 }
) : PetRepository {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("antired_tamagotchi_db", Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true   // JSON antiguo con campos que ya no existen (p. ej. cyberIq)
        encodeDefaults = true
    }

    private val petFlows = ConcurrentHashMap<String, MutableStateFlow<PetEntity?>>()
    private val mutex = Mutex()

    private fun bloqueado(ownerId: String?): Boolean =
        !ownerId.isNullOrBlank() && runCatching { esUsuarioBloqueado(ownerId) }.getOrDefault(false)

    private fun getOrCreatePetFlow(ownerId: String): MutableStateFlow<PetEntity?> {
        if (bloqueado(ownerId)) return MutableStateFlow(null)
        return petFlows.computeIfAbsent(ownerId) { id ->
            val raw = prefs.getString(clave(id), null)
            val pet = raw?.let { runCatching { json.decodeFromString<PetEntity>(it) }.getOrNull() }
                ?.let { migrarSiNecesario(it, id) }
            MutableStateFlow(pet)
        }
    }

    /**
     * Sube mascotas guardadas con un esquema viejo al actual. Los campos nuevos ya toman
     * su valor por defecto al decodificar; aquí solo se re-guardan para no repetir el paso.
     * Nunca destruye datos y es idempotente.
     */
    private fun migrarSiNecesario(pet: PetEntity, ownerId: String): PetEntity {
        if (pet.schemaVersion >= SCHEMA_ACTUAL) return pet
        val migrada = pet.copy(
            schemaVersion = SCHEMA_ACTUAL,
            // v4: «Michi» es el nombre por defecto. Hasta ahora no se podía editar, así que un «Mimi»
            // guardado es el nombre antiguo por defecto y no uno elegido por la persona.
            name = if (pet.schemaVersion < 4 && pet.name == "Mimi") PetBalance.DEFAULT_NAME else pet.name,
            lastDayResetMillis = if (pet.lastDayResetMillis == 0L) inicioDiaMillis(System.currentTimeMillis()) else pet.lastDayResetMillis,
            lastTickMillis = if (pet.lastTickMillis == 0L) System.currentTimeMillis() else pet.lastTickMillis,
            // v7: Identidad pública única para interacciones sociales
            personajeId = if (pet.personajeId.isBlank()) UUID.randomUUID().toString() else pet.personajeId
        )
        guardarPet(ownerId, migrada)
        return migrada
    }

    override fun observePet(ownerId: String): Flow<PetEntity?> = getOrCreatePetFlow(ownerId).asStateFlow()

    fun obtenerMascotaActual(ownerId: String): PetEntity? = getOrCreatePetFlow(ownerId).value

    suspend fun limpiarTodo() {
        mutex.withLock {
            petFlows.values.forEach { it.value = null }
            petFlows.clear()
            prefs.edit().clear().commit()
        }
    }

    override suspend fun ensurePetExists(ownerId: String, name: String, type: PetType) {
        if (bloqueado(ownerId)) return
        mutex.withLock {
            val flow = getOrCreatePetFlow(ownerId)
            if (flow.value == null) {
                val ahora = System.currentTimeMillis()
                val pet = PetEntity(
                    ownerId = ownerId,
                    name = name,
                    petType = type,
                    personajeId = UUID.randomUUID().toString(),
                    temperamento = Temperamento.CURIOSO,
                    stage = PetStage.HUEVO,
                    birthMillis = ahora,
                    lastTickMillis = ahora,
                    lastDayResetMillis = inicioDiaMillis(ahora)
                )
                flow.value = pet
                guardarPet(ownerId, pet)
            }
        }
    }

    override suspend fun tick(ownerId: String) {
        mutate(ownerId) { AccionResultado(it, ResultadoCuidado.OK) }
    }

    override suspend fun feed(ownerId: String, food: FoodType) = mutate(ownerId) { it.alimentar(food) }
    override suspend fun play(ownerId: String) = mutate(ownerId) { it.jugar() }
    override suspend fun drink(ownerId: String) = mutate(ownerId) { it.beber() }
    override suspend fun clean(ownerId: String) = mutate(ownerId) { it.banar() }
    override suspend fun heal(ownerId: String) = mutate(ownerId) { it.curar() }
    override suspend fun toggleSleep(ownerId: String) = mutate(ownerId) { it.alternarSueno() }
    // El sueño inmersivo se confirma solo tras guardar: la escena no debe despertar
    // ni iniciar una ruta por una mutación que no pudo persistirse.
    override suspend fun setHabitatSleep(ownerId: String, sleeping: Boolean, room: String): ResultadoCuidado =
        mutex.withLock {
            if (bloqueado(ownerId)) return@withLock ResultadoCuidado.SIN_MASCOTA
            val flow = getOrCreatePetFlow(ownerId)
            val current = flow.value ?: return@withLock ResultadoCuidado.SIN_MASCOTA
            val updated = current.applyTick(factorDesgaste = factorDesgaste())
            val result = updated.setHabitatSleep(sleeping, room)
            if (!guardarConfirmado(mapOf(clave(ownerId) to json.encodeToString(result.pet))) { flow.value = result.pet })
                return@withLock ResultadoCuidado.NO_DISPONIBLE
            result.resultado
        }

    override suspend fun confirmHabitatCare(ownerId: String, ticket: HabitatCareTicket): ResultadoCuidado =
        mutex.withLock {
            if (bloqueado(ownerId)) return@withLock ResultadoCuidado.SIN_MASCOTA
            val flow = getOrCreatePetFlow(ownerId)
            val current = flow.value ?: return@withLock ResultadoCuidado.SIN_MASCOTA
            val key = "habitat_care_$ownerId"
            // Si el libro existente está dañado, no aceptar reintentos como nuevos cuidados.
            val ledger = try {
                prefs.getString(key, null)?.let { json.decodeFromString<HabitatCareLedger>(it) } ?: HabitatCareLedger()
            } catch (_: Exception) { return@withLock ResultadoCuidado.NO_DISPONIBLE }
            val now = System.currentTimeMillis()
            val updated = current.applyTick(now = now, factorDesgaste = factorDesgaste())
            val decision = HabitatCareTransactions.confirm(updated, ledger, ticket, now)
            if (!decision.write) return@withLock decision.result
            val values = mutableMapOf(clave(ownerId) to json.encodeToString(decision.pet), key to json.encodeToString(decision.ledger))
            if (decision.result.exito && (ticket.kind != HabitatCareKind.WAKE || updated.isSleeping)) {
                appendMemory(values, ownerId, current, MichiEpisode(ticket.id, MichiMemoryKind.valueOf(ticket.kind.name), now, room = ticket.room), now)
            }
            if (!guardarConfirmado(values) { flow.value = decision.pet })
                return@withLock ResultadoCuidado.NO_DISPONIBLE
            decision.result
        }
    override suspend fun cuddle(ownerId: String) = mutate(ownerId) { it.acariciar() }
    override suspend fun reboot(ownerId: String) = mutate(ownerId) { it.reiniciar() }
    override suspend fun earnSparkFromFriend(ownerId: String) = mutate(ownerId) { it.ganarChispaPorEncuentro() }
    override suspend fun giftSparks(ownerId: String, amount: Int) = mutate(ownerId) { it.regalarChispas(amount) }
    override suspend fun rename(ownerId: String, name: String) = mutate(ownerId) { it.renombrar(name) }
    override suspend fun receiveSparks(ownerId: String, amount: Int) = mutate(ownerId) { it.recibirChispas(amount) }
    override suspend fun receiveMedicine(ownerId: String) = mutate(ownerId) { it.recibirMedicina() }

    override suspend fun actualizarPet(ownerId: String, pet: PetEntity) {
        if (bloqueado(ownerId)) return
        mutex.withLock {
            val flow = getOrCreatePetFlow(ownerId)
            flow.value = pet
            guardarPet(ownerId, pet)
        }
    }

    /**
     * Aplica una acción de forma atómica:
     * 1) lee la mascota, 2) la pone al día con el tiempo real, 3) ejecuta la acción,
     * 4) guarda y publica el resultado.
     * Se guarda siempre (aunque la acción se rechace) porque poner al día ya cambió valores.
     */
    private suspend fun mutate(ownerId: String, accion: (PetEntity) -> AccionResultado): ResultadoCuidado =
        mutex.withLock {
            if (bloqueado(ownerId)) return@withLock ResultadoCuidado.SIN_MASCOTA
            val flow = getOrCreatePetFlow(ownerId)
            val actual = flow.value ?: return@withLock ResultadoCuidado.SIN_MASCOTA
            val alDia = actual.applyTick(factorDesgaste = factorDesgaste())
            val resultado = accion(alDia)
            flow.value = resultado.pet
            guardarPet(ownerId, resultado.pet)
            resultado.resultado
        }

    // ── Sesiones de juego externo (Miau Snake) ───────────────────────────────

    override suspend fun abrirSesionJuego(
        ownerId: String,
        sesionId: String,
        actividad: TipoActividadJuego
    ): AperturaSesionJuego =
        transaccionSesion<AperturaSesionJuego>(ownerId, sinMascota = AperturaSesionJuego.Rechazada(ResultadoCuidado.SIN_MASCOTA), falloGuardado = AperturaSesionJuego.Rechazada(ResultadoCuidado.NO_DISPONIBLE)) { pet, libro, ahora ->
            val r = SesionesJuego.abrir(pet, libro, sesionId, ahora, actividad)
            Triple(pet, r.libro, r.resultado)
        }

    override suspend fun cerrarSesionJuego(ownerId: String, sesionId: String, recompensa: RecompensaJuego): CierreSesionJuego =
        transaccionSesion<CierreSesionJuego>(ownerId, sinMascota = CierreSesionJuego.Rechazado(ResultadoCuidado.SIN_MASCOTA), falloGuardado = CierreSesionJuego.Rechazado(ResultadoCuidado.NO_DISPONIBLE)) { pet, libro, ahora ->
            val r = SesionesJuego.cerrar(pet, libro, sesionId, recompensa, ahora)
            Triple(r.pet, r.libro, r.resultado)
        }

    /**
     * Igual que [mutate] (mismo [Mutex], misma puesta al día) pero además lee y escribe el libro de
     * sesiones. Mascota y libro se guardan en UNA sola edición de SharedPreferences: no puede quedar
     * una recompensa aplicada con la sesión aún abierta (ni al revés).
     */
    private suspend fun <T> transaccionSesion(
        ownerId: String,
        sinMascota: T,
        falloGuardado: T,
        bloque: (PetEntity, LibroSesionesJuego, Long) -> Triple<PetEntity, LibroSesionesJuego, T>
    ): T = mutex.withLock {
        if (bloqueado(ownerId)) return@withLock sinMascota
        val flow = getOrCreatePetFlow(ownerId)
        val actual = flow.value ?: return@withLock sinMascota
        val ahora = System.currentTimeMillis()
        val alDia = actual.applyTick(now = ahora, factorDesgaste = factorDesgaste())
        val previo = leerLibro(ownerId) ?: return@withLock falloGuardado
        val (pet, libro, resultado) = bloque(alDia, previo, ahora)
        val values = mutableMapOf(clave(ownerId) to json.encodeToString(pet), claveLibro(ownerId) to json.encodeToString(libro))
        if (resultado is CierreSesionJuego.Aplicado) {
            val closed = libro.sesiones.firstOrNull { session ->
                session.estado == com.renea.arete_social.feature.tamagotchi.model.EstadoSesionJuego.RECLAMADA &&
                    previo.buscar(session.id)?.estado == com.renea.arete_social.feature.tamagotchi.model.EstadoSesionJuego.ABIERTA
            }
            if (closed != null) {
                val kind = when (closed.actividad) {
                    TipoActividadJuego.ALIMENTAR -> MichiMemoryKind.SNAKE
                    TipoActividadJuego.BANAR -> MichiMemoryKind.HANGMAN
                    TipoActividadJuego.JUGAR -> MichiMemoryKind.GAME
                }
                appendMemory(values, ownerId, actual, MichiEpisode(closed.id, kind, ahora, extraXp = resultado.xpExtra), ahora)
            }
        }
        if (!guardarConfirmado(values) { flow.value = pet })
            return@withLock falloGuardado
        resultado
    }

    private fun memoryKey(ownerId: String, pet: PetEntity) = MichiMemory.key(ownerId, pet.personajeId, pet.birthMillis)
    private fun eligibleMemory(ownerId: String, pet: PetEntity) = pet.ownerId == ownerId && pet.petType == PetType.GATO &&
        pet.stage != PetStage.HUEVO && pet.personajeId.isNotBlank()
    private fun readMemory(key: String): MichiMemory? = try {
        MichiStoragePolicy.checked(prefs.getString(key, null), MichiStoragePolicy.MEMORY_CHARS)?.let { json.decodeFromString<MichiMemory>(it) } ?: MichiMemory()
    } catch (_: Exception) { null }

    /** Included in the same commit as the official receipt. Corrupt optional memory must not block care. */
    private fun appendMemory(values: MutableMap<String, String>, ownerId: String, pet: PetEntity, episode: MichiEpisode, now: Long) {
        if (!eligibleMemory(ownerId, pet)) return
        val key = memoryKey(ownerId, pet)
        val old = readMemory(key) ?: return
        val next = old.record(episode, now)
        if (next != old) values[key] = json.encodeToString(next)
    }

    override suspend fun michiMemory(ownerId: String, characterId: String, birthMillis: Long, edit: MichiMemoryEdit?): MichiMemory? = mutex.withLock {
        if (bloqueado(ownerId)) return@withLock null
        val pet = getOrCreatePetFlow(ownerId).value ?: return@withLock null
        if (!eligibleMemory(ownerId, pet) || pet.personajeId != characterId || pet.birthMillis != birthMillis) return@withLock null
        val key = memoryKey(ownerId, pet)
        // Explicit clear can recover corrupt optional memory; other operations fail closed.
        val old = readMemory(key) ?: if (edit == MichiMemoryEdit.Clear) MichiMemory(learning = false) else return@withLock null
        val now = System.currentTimeMillis()
        val next = if (edit == null) old.normalized(now) else old.edit(edit, now)
        if ((edit != null || next != old) && !guardarConfirmado(mapOf(key to json.encodeToString(next))) {}) return@withLock null
        next
    }

    override suspend fun michiChat(ownerId: String, characterId: String, birthMillis: Long, command: MichiChatCommand, routine: String?): MichiChatResult? = mutex.withLock {
        if (bloqueado(ownerId)) return@withLock null
        val pet = getOrCreatePetFlow(ownerId).value ?: return@withLock null
        if (!eligibleMemory(ownerId, pet) || pet.personajeId != characterId || pet.birthMillis != birthMillis) return@withLock null
        val key = "chat_" + memoryKey(ownerId, pet)
        val old = try { MichiStoragePolicy.checked(prefs.getString(key, null), MichiStoragePolicy.CHAT_CHARS)?.let { json.decodeFromString<MichiChatHistory>(it) } ?: MichiChatHistory() }
            catch (_: Exception) { if (command == MichiChatCommand.Clear) MichiChatHistory() else return@withLock null }
        val now = System.currentTimeMillis()
        val clean = old.normalized(now)
        var reply: MichiChatTurn? = null
        var contextExpiresAt: Long? = null
        var localQuery: MichiLocalQuery? = null
        val next = when (command) {
            MichiChatCommand.Read -> clean
            MichiChatCommand.Clear -> clean.copy(turns = emptyList())
            MichiChatCommand.ClearEncounters -> {
                val local = MichiPeer(ownerId, characterId, birthMillis)
                if (!clearEncounterLedgerLocked(local, now)) return@withLock null
                clean
            }
            is MichiChatCommand.Save -> clean.copy(save = command.enabled, turns = if (command.enabled) clean.turns else emptyList())
            is MichiChatCommand.Send -> {
                val text = MichiConversation.cleanInput(command.text)
                if (text.isEmpty()) return@withLock null
                val encounterCount = if (MichiSocialPreview.intent(text) == MichiSocialIntent.HISTORY) {
                    val ledger = readEncounterLedger(MichiPeer(ownerId, characterId, birthMillis))
                    ledger?.takeIf { now >= it.highWater }?.pruned(now)?.receipts?.size
                } else null
                val facts = MichiChatFacts(pet.temperamento.name, pet.hunger, pet.hydration, pet.energy, pet.happiness,
                    pet.hygiene, pet.health, pet.isSleeping, pet.isSick, pet.isCorrupted, readMemory(memoryKey(ownerId, pet)), routine, command.context, ownerId, command.useContext, encounterCount)
                val (topic, answer) = MichiConversation.respond(text, facts, now, java.time.ZoneId.systemDefault(), command.previous, command.localQuery)
                localQuery = MichiConversation.localQuery(text, command.previous, command.localQuery)
                val turn = MichiChatTurn(UUID.randomUUID().toString(), now, text, answer, topic)
                reply = turn
                if (topic == MichiChatTopic.SOCIAL) {
                    val selected = com.renea.arete_social.feature.tamagotchi.brain.MichiAccessPolicy.visible(command.context, ownerId,
                        com.renea.arete_social.feature.tamagotchi.brain.MichiAccessPolicy.requested(text), now)
                    contextExpiresAt = minOf(selected.minOfOrNull { it.expiresAt } ?: Long.MAX_VALUE,
                        command.context?.capturedAt?.let { it + com.renea.arete_social.feature.tamagotchi.brain.MichiAccessPolicy.VIEW_MS } ?: Long.MAX_VALUE,
                        now + com.renea.arete_social.feature.tamagotchi.brain.MichiAccessPolicy.VIEW_MS)
                }
                old.append(turn, now)
            }
        }
        // No raw chat is written unless explicitly enabled. Clearing and disabling commit even if empty.
        if ((next != old && (old.save || next.save) || command == MichiChatCommand.Clear || command is MichiChatCommand.Save) &&
            !guardarConfirmado(mapOf(key to json.encodeToString(next))) {}) return@withLock null
        MichiChatResult(next, reply, contextExpiresAt, localQuery)
    }

    /** Receiver commit through the explicit exchange bridge; never acknowledge before true. */
    internal suspend fun commitMichiEncounter(local: MichiPeer, receipt: MichiEncounterReceipt,
        authorize: () -> MichiEncounterAuthorization?): Boolean = mutex.withLock {
        if (bloqueado(local.owner)) return@withLock false
        val pet = getOrCreatePetFlow(local.owner).value ?: return@withLock false
        if (!eligibleMemory(local.owner, pet) || pet.personajeId != local.character || pet.birthMillis != local.birth)
            return@withLock false
        val key = MichiEncounterLedger.key(local)
        val old = readEncounterLedger(local) ?: return@withLock false
        val auth = authorize() ?: return@withLock false
        if (auth.messageAuth.local != local) return@withLock false
        val next = old.accept(receipt, auth, System.currentTimeMillis()) ?: return@withLock false
        guardarConfirmado(mapOf(key to json.encodeToString(next)),
            permitted = { authorize()?.messageAuth?.local == local }) {}
    }

    /** Sender-side receipt commit. The active foreground link is checked under the storage mutex. */
    internal suspend fun commitMichiOutgoing(local: MichiPeer, remote: MichiPeer, receipt: MichiEncounterReceipt,
        localKey: String, remoteKey: String, permitted: () -> Boolean): Boolean = mutex.withLock {
        if (!runCatching(permitted).getOrDefault(false)) return@withLock false
        if (bloqueado(local.owner)) return@withLock false
        val pet = getOrCreatePetFlow(local.owner).value ?: return@withLock false
        if (!eligibleMemory(local.owner, pet) || pet.personajeId != local.character || pet.birthMillis != local.birth ||
            !runCatching(permitted).getOrDefault(false)) return@withLock false
        val old = readEncounterLedger(local) ?: return@withLock false
        val next = old.acceptOutgoing(receipt, local, remote, localKey, remoteKey, System.currentTimeMillis()) ?: return@withLock false
        if (!runCatching(permitted).getOrDefault(false)) return@withLock false
        guardarConfirmado(mapOf(MichiEncounterLedger.key(local) to json.encodeToString(next)), permitted = permitted) {}
    }

    /** No legacy migration: old global social memories cannot be attributed to this identity. */
    internal suspend fun clearMichiEncounters(local: MichiPeer): Boolean = mutex.withLock {
        if (bloqueado(local.owner)) return@withLock false
        val pet = getOrCreatePetFlow(local.owner).value ?: return@withLock false
        if (!eligibleMemory(local.owner, pet) || pet.personajeId != local.character || pet.birthMillis != local.birth)
            return@withLock false
        clearEncounterLedgerLocked(local, System.currentTimeMillis())
    }

    private fun readEncounterLedger(local: MichiPeer): MichiEncounterLedger? = try {
        MichiStoragePolicy.checked(prefs.getString(MichiEncounterLedger.key(local), null), MichiStoragePolicy.ENCOUNTER_CHARS)?.let { json.decodeFromString<MichiEncounterLedger>(it) } ?: MichiEncounterLedger()
    } catch (_: Exception) { null }

    private suspend fun clearEncounterLedgerLocked(local: MichiPeer, now: Long): Boolean {
        val old = readEncounterLedger(local) ?: return false
        return guardarConfirmado(mapOf(MichiEncounterLedger.key(local) to json.encodeToString(old.clearHistory(now)))) {}
    }

    private fun leerLibro(ownerId: String): LibroSesionesJuego? = try {
        prefs.getString(claveLibro(ownerId), null)?.let { json.decodeFromString<LibroSesionesJuego>(it) } ?: LibroSesionesJuego()
    } catch (_: Exception) { null }

    /**
     * Confirmar en disco antes de publicar. Una cancelación anterior al commit no consume nada;
     * una vez iniciado, completar también la publicación del resultado bajo el mutex.
     * SharedPreferences puede cambiar su caché incluso si commit devuelve false: restaurarla
     * antes de admitir otra transacción. No declarar éxito cuando el disco falla.
     */
    private suspend fun guardarConfirmado(values: Map<String, String>, permitted: () -> Boolean = { true }, publish: () -> Unit): Boolean {
        currentCoroutineContext().ensureActive()
        // El mismo bloque no cancelable incluye la publicación en memoria, bajo el mutex.
        return withContext(NonCancellable) {
            val committed = withContext(Dispatchers.IO) io@{
                if (!runCatching(permitted).getOrDefault(false)) return@io false
                val previous = values.keys.associateWith { prefs.getString(it, null) }
                val saved = runCatching {
                    val editor = prefs.edit()
                    values.forEach { (key, value) -> editor.putString(key, value) }
                    if (!permitted()) return@io false
                    editor.commit()
                }.getOrDefault(false)
                if (!saved) runCatching {
                    val rollback = prefs.edit()
                    previous.forEach { (key, value) -> if (value == null) rollback.remove(key) else rollback.putString(key, value) }
                    rollback.commit()
                }
                saved
            }
            if (committed) publish()
            committed
        }
    }

    /** Borra todo dato local (mascota, memoria, chat, encuentros, personalidad/rutina) del usuario bloqueado. */
    suspend fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int = mutex.withLock {
        val owners = mutableSetOf<String>()
        for (k in prefs.all.keys.toList()) {
            if (k.startsWith("pet_")) owners.add(k.removePrefix("pet_"))
            if (k.startsWith("sesiones_juego_")) owners.add(k.removePrefix("sesiones_juego_"))
            if (k.startsWith("habitat_care_")) owners.add(k.removePrefix("habitat_care_"))
        }
        owners.addAll(petFlows.keys)
        var borrados = 0
        val editor = prefs.edit()
        for (owner in owners) {
            if (!esMismoUsuario(owner)) continue
            val raw = prefs.getString(clave(owner), null)
            val pet = raw?.let { runCatching { json.decodeFromString<PetEntity>(it) }.getOrNull() }
            val claves = mutableSetOf(clave(owner), claveLibro(owner), "habitat_care_$owner")
            if (pet != null) {
                val memoryKey = MichiMemory.key(owner, pet.personajeId, pet.birthMillis)
                claves += memoryKey
                claves += "chat_$memoryKey"
                claves += MichiEncounterLedger.key(MichiPeer(owner, pet.personajeId, pet.birthMillis))
                runCatching {
                    appContext.getSharedPreferences("michi_personality_v1", Context.MODE_PRIVATE)
                        .edit().remove(com.renea.arete_social.gui.tamagotchi.MichiPersonalityStore.clavePara(owner, pet.personajeId, pet.birthMillis)).apply()
                    appContext.getSharedPreferences("michi_routine_v1", Context.MODE_PRIVATE)
                        .edit().remove(com.renea.arete_social.gui.tamagotchi.MichiRoutineStore.clavePara(owner, pet.personajeId, pet.birthMillis)).apply()
                }
            }
            for (k in claves) {
                if (prefs.contains(k)) {
                    editor.remove(k)
                    borrados++
                }
            }
            petFlows.remove(owner)?.value = null
        }
        // Limpia cualquier flujo residual cuyos ids coincidan por alias.
        for (id in petFlows.keys.toList()) {
            if (!esMismoUsuario(id)) continue
            petFlows.remove(id)?.value = null
            borrados++
        }
        if (borrados > 0) editor.apply()
        borrados
    }

    private fun guardarPet(ownerId: String, pet: PetEntity) {
        runCatching {
            prefs.edit().putString(clave(ownerId), json.encodeToString(pet)).apply()
        }
    }

    private fun clave(ownerId: String) = "pet_$ownerId"
    private fun claveLibro(ownerId: String) = "sesiones_juego_$ownerId"

    private companion object {
        const val SCHEMA_ACTUAL = 9
    }
}

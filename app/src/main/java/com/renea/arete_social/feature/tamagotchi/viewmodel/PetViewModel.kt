package com.renea.arete_social.feature.tamagotchi.viewmodel

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.proximity.DetectorProximidad
import com.renea.arete_social.domain.repository.RepositorioEventos
import com.renea.arete_social.feature.tamagotchi.data.PetRepository
import com.renea.arete_social.feature.tamagotchi.brain.MichiMemory
import com.renea.arete_social.feature.tamagotchi.brain.MichiChatCommand
import com.renea.arete_social.feature.tamagotchi.brain.MichiChatResult
import com.renea.arete_social.feature.tamagotchi.brain.MichiContextProvider
import com.renea.arete_social.feature.tamagotchi.brain.MichiAccessPolicy
import com.renea.arete_social.feature.tamagotchi.brain.MichiSocialPreview
import com.renea.arete_social.feature.tamagotchi.brain.MichiSocialIntent
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.feature.tamagotchi.brain.MichiStoragePolicy
import com.renea.arete_social.feature.tamagotchi.brain.MichiNeeds
import com.renea.arete_social.feature.tamagotchi.brain.MichiSuggestedGame
import com.renea.arete_social.feature.tamagotchi.brain.MichiSuggestionPolicy
import kotlinx.coroutines.CancellationException
import com.renea.arete_social.feature.tamagotchi.brain.MichiMemoryEdit
import com.renea.arete_social.feature.tamagotchi.logic.Cuidado
import com.renea.arete_social.feature.tamagotchi.logic.milisHasta
import com.renea.arete_social.feature.tamagotchi.logic.modoSuperActivo
import com.renea.arete_social.feature.tamagotchi.logic.milisHastaSiguienteEtapa
import com.renea.arete_social.feature.tamagotchi.logic.necesidadUrgente
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareTicket
import com.renea.arete_social.feature.tamagotchi.model.FoodType
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.model.PetType
import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import com.renea.arete_social.feature.tamagotchi.notification.PetNotificationHelper
import com.renea.arete_social.gui.tamagotchi.PetActionType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Orquesta el estado y las acciones de la mascota.
 *
 * Responsabilidades (cada una en su propia función para poder entenderla sola):
 *  1. Mantener a la mascota al día con el tiempo real (ciclo de vida + reloj).
 *  2. Ejecutar los cuidados y explicar por qué algo no se pudo hacer.
 *  3. Detectar amigos cercanos (ganar chispas) y eventos que coinciden con tus gustos.
 *  4. Cambiar el nombre. (Las chispas y la medicina se envían desde el mapa, no desde aquí.)
 *
 * @param ownerId dueño de la mascota que se muestra.
 * @param viewerId quien está mirando ahora (si no es el dueño, la pantalla es solo de lectura).
 */
import com.renea.arete_social.domain.repository.RepositorioLibreria
import com.renea.arete_social.feature.tamagotchi.mensajes.GestorHistorialMichi
import com.renea.arete_social.feature.tamagotchi.mensajes.MensajeMichiLocal
import com.renea.arete_social.feature.tamagotchi.mensajes.TipoMensajeMichi

class PetViewModel(
    private val repository: PetRepository,
    private val ownerId: String,
    private val ownerNombre: String = "Usuario",
    private val viewerId: String,
    private val detectorProximidad: DetectorProximidad? = null,
    private val repositorioEventos: RepositorioEventos? = null,
    private val repositorioLibreria: RepositorioLibreria? = null,
    private val appContext: Context? = null,
    private val michiContextProvider: MichiContextProvider? = null
) : ViewModel(), DefaultLifecycleObserver {

    private val isOwner = ownerId == viewerId

    @Volatile
    private var isAppForeground = true
    private val appEnPrimerPlano = MutableStateFlow(true)

    val gestorHistorialMichi: GestorHistorialMichi? = if (appContext != null && isOwner) {
        GestorHistorialMichi(appContext, ownerId)
    } else null
    val historialMensajes: StateFlow<List<MensajeMichiLocal>> = gestorHistorialMichi?.mensajes
        ?: MutableStateFlow(emptyList())

    // ── Estado transitorio ───────────────────────────────────────────────────
    private val _activeAnimation = MutableStateFlow<PetActionType?>(null)
    private val _nearbyFriends = MutableStateFlow<List<Dispositivo>>(emptyList())
    private val _mensaje = MutableStateFlow<String?>(null)
    private val _radarReport = MutableStateFlow<String?>(null)

    private var mensajeJob: Job? = null
    private var lastLocation: Ubicacion? = null
    private var energiaAnterior: Int? = null
    /** Instante de activación del Súper visto en la emisión anterior (null hasta la primera: así no se avisa al abrir). */
    private var superDesdeAnterior: Long? = null
    private val ultimoEncuentroPorAmigo = HashMap<String, Long>()
    private val eventosNotificados = HashSet<String>()

    /** Reloj de 1 segundo: hace que las cuentas atrás de espera avancen en pantalla. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val reloj: Flow<Long> = appEnPrimerPlano.flatMapLatest { enPrimerPlano ->
        if (!enPrimerPlano) emptyFlow() else flow {
            while (true) {
                emit(System.currentTimeMillis())
                delay(1_000)
            }
        }
    }

    /** Si miras la mascota de otra persona y no hay datos locales, se muestra una de visita. */
    private val mascotaVisitante: PetEntity by lazy {
        val ahora = System.currentTimeMillis()
        PetEntity(
            ownerId = ownerId,
            name = PetBalance.DEFAULT_NAME,
            petType = PetType.GATO,
            stage = PetStage.ADULTO,
            hunger = 85, happiness = 90, energy = 85, hygiene = 90, health = 100,
            birthMillis = ahora - PetStage.ADULTO.minAgeMillis,
            lastTickMillis = ahora
        )
    }

    private data class Transitorio(
        val animacion: PetActionType?,
        val amigos: List<Dispositivo>,
        val mensaje: String?,
        val resumen: String?
    )

    val uiState: StateFlow<PetUiState> = combine(
        repository.observePet(ownerId).map { it ?: if (!isOwner) mascotaVisitante else null },
        combine(_activeAnimation, _nearbyFriends, _mensaje, _radarReport) { a, f, m, r ->
            Transitorio(a, f, m, r)
        },
        reloj
    ) { pet, t, ahora ->
        PetUiState(
            ownerId = ownerId,
            ownerNombre = ownerNombre,
            isOwner = isOwner,
            pet = pet,
            mood = pet?.let { PetMood.from(it) } ?: PetMood.NORMAL,
            alertMessage = t.mensaje ?: pet?.takeIf { isOwner }?.necesidadUrgente(),
            activeAnimation = t.animacion,
            nearbyFriends = t.amigos,
            radarReport = t.resumen,
            cooldownAlimentarSecs = pet.segundosHasta(Cuidado.ALIMENTAR, ahora),
            cooldownJugarSecs = pet.segundosHasta(Cuidado.JUGAR, ahora),
            cooldownLimpiarSecs = pet.segundosHasta(Cuidado.BANAR, ahora),
            segundosParaCrecer = pet?.milisHastaSiguienteEtapa(ahora)?.let { (it + 999L) / 1000L }
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        PetUiState(ownerId = ownerId, ownerNombre = ownerNombre, isOwner = isOwner)
    )

    private fun PetEntity?.segundosHasta(cuidado: Cuidado, ahora: Long): Int =
        if (this == null) 0 else ((milisHasta(cuidado, ahora) + 999L) / 1000L).toInt()

    init {
        if (isOwner) {
            runCatching { ProcessLifecycleOwner.get().lifecycle.addObserver(this) }
            iniciarCicloDeVida()
            iniciarRadarDeAmigos()
            iniciarSensorDeEventos()
            vigilarEnergiaLlena()
            vigilarModoSuper()
            vigilarLecturasObras()
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // 1. Ciclo de vida y reloj
    // ═════════════════════════════════════════════════════════════════════════

    private fun iniciarCicloDeVida() {
        viewModelScope.launch {
            repository.ensurePetExists(ownerId = ownerId, name = NOMBRE_POR_DEFECTO, type = PetType.GATO)
            appEnPrimerPlano.collectLatest { enPrimerPlano ->
                if (!enPrimerPlano) return@collectLatest
                while (isActive) {
                    repository.tick(ownerId)
                    delay(PetBalance.FOREGROUND_TICK_INTERVAL_MILLIS.milliseconds)
                }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        isAppForeground = true
        appEnPrimerPlano.value = true
        viewModelScope.launch { repository.tick(ownerId) }
    }

    override fun onStop(owner: LifecycleOwner) {
        isAppForeground = false
        appEnPrimerPlano.value = false
    }

    override fun onCleared() {
        if (isOwner) {
            runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(this) }
        }
    }

    /** Fuerza una sincronización del estado de la mascota (llamado desde pull-to-refresh). */
    fun recargar() {
        viewModelScope.launch { repository.tick(ownerId) }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // 2. Cuidados
    // ═════════════════════════════════════════════════════════════════════════

    private fun canAccessMichiPrivate(pet: PetEntity): Boolean =
        MichiStoragePolicy.canAccess(isOwner, isAppForeground, ownerId, pet.ownerId, GestorSesionLocal.obtenerUltimoUsuario())

    /** Recheck live account, pet identity and game conditions before presenting or opening a suggestion. */
    internal fun canUseMichiSuggestion(pet: PetEntity, game: MichiSuggestedGame): Boolean {
        if (!canAccessMichiPrivate(pet)) return false
        val state = uiState.value
        val current = state.pet ?: return false
        if (current.ownerId != pet.ownerId || current.personajeId != pet.personajeId || current.birthMillis != pet.birthMillis ||
            current.petType != PetType.GATO || current.stage == PetStage.HUEVO || current.isSleeping || current.isCorrupted ||
            state.activeAnimation != null || _activeAnimation.value != null) return false
        val snake = game == MichiSuggestedGame.SNAKE && state.cooldownAlimentarSecs == 0 && current.hunger < PetBalance.FULL_THRESHOLD
        val hangman = game == MichiSuggestedGame.HANGMAN && state.cooldownLimpiarSecs == 0 && current.hygiene < 95
        return MichiSuggestionPolicy.eligible(MichiNeeds(current.hunger, current.hydration, current.energy,
            current.happiness, current.hygiene, current.health, current.isSick), true, true, true, snake, hangman)
    }

    suspend fun michiMemory(pet: PetEntity, edit: MichiMemoryEdit? = null): MichiMemory? {
        if (!canAccessMichiPrivate(pet)) return null
        val result = repository.michiMemory(ownerId, pet.personajeId, pet.birthMillis, edit)
        return result.takeIf { canAccessMichiPrivate(pet) }
    }

    /** Explicit opt-in caller; never reads social context or returns data after account change. */
    suspend fun michiInitiativeMemory(pet: PetEntity): MichiMemory? {
        if (!isOwner || pet.ownerId != ownerId || !isAppForeground || GestorSesionLocal.obtenerUltimoUsuario() != ownerId) return null
        val memory = michiMemory(pet)
        return memory.takeIf { isAppForeground && GestorSesionLocal.obtenerUltimoUsuario() == ownerId }
    }

    internal fun michiSocialAccess(pet: PetEntity): Boolean {
        val current = uiState.value.pet ?: return false
        return canAccessMichiPrivate(pet) && current.ownerId == pet.ownerId && current.personajeId == pet.personajeId &&
            current.birthMillis == pet.birthMillis && current.petType == PetType.GATO && current.stage != PetStage.HUEVO &&
            GestorSesionLocal.obtenerUltimaVisibilidad() != com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
    }

    internal suspend fun michiExchangeCandidates(pet: PetEntity): List<com.renea.arete_social.feature.tamagotchi.brain.MichiContextFact> {
        if (!michiSocialAccess(pet)) return emptyList()
        val provider = michiContextProvider as? com.renea.arete_social.feature.tamagotchi.brain.AreteMichiContextProvider ?: return emptyList()
        val result = provider.exchangeCandidates(ownerId)
        return if (michiSocialAccess(pet)) result else emptyList()
    }

    internal fun openMichiExchange(pet: PetEntity,
        candidate: com.renea.arete_social.feature.tamagotchi.brain.MichiContextFact, initiator: Boolean,
        consent: com.renea.arete_social.feature.tamagotchi.brain.MichiForegroundConsent
    ): com.renea.arete_social.feature.tamagotchi.data.MichiIdentifiedExchange? {
        if (!michiSocialAccess(pet)) return null
        val localRepo = repository as? com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal ?: return null
        val provider = michiContextProvider as? com.renea.arete_social.feature.tamagotchi.brain.AreteMichiContextProvider ?: return null
        return provider.openExchange(localRepo,
            com.renea.arete_social.feature.tamagotchi.brain.MichiPeer(pet.ownerId, pet.personajeId, pet.birthMillis),
            candidate, initiator, consent)
    }

    suspend fun michiChat(pet: PetEntity, command: MichiChatCommand, routine: String?): MichiChatResult? {
        if (!isOwner || pet.ownerId != ownerId || !isAppForeground || GestorSesionLocal.obtenerUltimoUsuario() != ownerId) return null
        val verified = if (command is MichiChatCommand.Send) {
            val intent = MichiSocialPreview.intent(command.text)
            val kinds = when (intent) {
                MichiSocialIntent.HISTORY, MichiSocialIntent.EXCHANGE -> emptySet()
                else -> MichiAccessPolicy.requested(command.text)
            }
            val snapshot = if (command.useContext && kinds.isNotEmpty() && isAppForeground && GestorSesionLocal.obtenerUltimoUsuario() == ownerId) {
                try { michiContextProvider?.read(ownerId, kinds) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            } else null
            if (!isAppForeground || GestorSesionLocal.obtenerUltimoUsuario() != ownerId) return null
            command.copy(context = snapshot)
        } else command
        val result = repository.michiChat(ownerId, pet.personajeId, pet.birthMillis, verified, routine)
        return result.takeIf { canAccessMichiPrivate(pet) }
    }

    fun feed(food: FoodType) = ejecutar(PetActionType.FEED) { repository.feed(ownerId, food) }

    /** La escena crea el ticket antes de animar. Solo el repositorio decide y registra el cuidado. */
    suspend fun confirmHabitatCare(ticket: HabitatCareTicket): Boolean {
        if (!isOwner || !isAppForeground) return false
        if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) return false
        // Desde aquí la confirmación se considera iniciada, incluso si el usuario sale.
        return kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            val result = repository.confirmHabitatCare(ownerId, ticket)
            if (result.exito) {
                mensajeJob?.cancel()
                _mensaje.value = null
            } else mostrarMensaje(result.texto(nombreMascota()))
            result.exito
        }
    }
    fun play() = ejecutar(PetActionType.PLAY) { repository.play(ownerId) }
    fun clean() = ejecutar(PetActionType.CLEAN) { repository.clean(ownerId) }
    fun heal() = ejecutar(PetActionType.HEAL) { repository.heal(ownerId) }

    fun toggleSleep() = runIfOwner {
        val antes = repository.observePet(ownerId).first()
        val resultado = repository.toggleSleep(ownerId)
        val nombre = antes?.name ?: NOMBRE_POR_DEFECTO
        if (!resultado.exito) {
            mostrarMensaje(resultado.texto(nombre))
            return@runIfOwner
        }
        val despues = repository.observePet(ownerId).first()
        val horas = PetBalance.SLEEP_MILLIS_FOR_TURBO / 3_600_000L
        val estabaDormida = antes?.isSleeping == true
        val ganoTurbo = estabaDormida && antes?.modoTurbo == false && despues?.modoTurbo == true
        _activeAnimation.value = if (ganoTurbo) PetActionType.TRAIN else PetActionType.SLEEP
        when {
            ganoTurbo -> mostrarMensaje("$nombre descansó bien: ¡mejor ánimo y XP doble por un rato!")
            estabaDormida -> mostrarMensaje("$nombre despertó. Con $horas h de sueño o más despierta feliz y con XP doble.")
            else -> mostrarMensaje("$nombre duerme. Si la dejas toda la noche (7-8 h) recupera toda la energía y despierta con XP doble.", 7_000L)
        }
    }
    fun reboot() = ejecutar(PetActionType.REBOOT) { repository.reboot(ownerId) }

    /**
     * Un juego externo (Miau Snake o Ahorcado) ya aplicó su recompensa a través de su puente: aquí
     * solo se celebra en pantalla. No toca el repositorio ni el estado de la mascota.
     */
    fun celebrarJuegoExterno(mensaje: String, animacion: PetActionType = PetActionType.PLAY) = runIfOwner {
        _activeAnimation.value = animacion
        mostrarMensaje(mensaje)
    }

    fun actualizarPet(pet: PetEntity) = runIfOwner {
        repository.actualizarPet(ownerId, pet)
    }

    /** Mimos al tocar a la mascota. Las pausas cortas se ignoran en silencio. */
    fun cuddle() = runIfOwner {
        val resultado = repository.cuddle(ownerId)
        if (resultado != ResultadoCuidado.OK && resultado != ResultadoCuidado.EN_ESPERA) {
            mostrarMensaje(resultado.texto(nombreMascota()))
        }
    }

    /** Cambia el nombre de la mascota. Devuelve true si se guardó (la pantalla cierra el diálogo). */
    fun renombrar(nuevoNombre: String, alTerminar: (Boolean) -> Unit = {}) = runIfOwner {
        val resultado = repository.rename(ownerId, nuevoNombre)
        if (resultado.exito) {
            mostrarMensaje("¡Ahora se llama ${nombreMascota()}!")
        } else {
            mostrarMensaje(resultado.texto(nombreMascota()))
        }
        alTerminar(resultado.exito)
    }

    fun clearAnimation() {
        _activeAnimation.value = null
    }

    fun dismissRadarReport() {
        _radarReport.value = null
    }

    private fun ejecutar(animacion: PetActionType, accion: suspend () -> ResultadoCuidado) = runIfOwner {
        val resultado = accion()
        if (resultado.exito) {
            _activeAnimation.value = animacion
            // Si había un aviso viejo (p. ej. "tiene hambre") se quita para que no confunda.
            mensajeJob?.cancel()
            _mensaje.value = null
        } else {
            mostrarMensaje(resultado.texto(nombreMascota()))
        }
    }

    private suspend fun nombreMascota(): String =
        repository.observePet(ownerId).first()?.name ?: NOMBRE_POR_DEFECTO

    /** Muestra un mensaje un rato. Un mensaje nuevo reemplaza al anterior sin que se pisen los temporizadores. */
    private fun mostrarMensaje(texto: String, duracionMs: Long = 5_000L) {
        mensajeJob?.cancel()
        _mensaje.value = texto
        mensajeJob = viewModelScope.launch {
            delay(duracionMs)
            _mensaje.value = null
        }
    }

    private fun runIfOwner(bloque: suspend () -> Unit) {
        if (isOwner) viewModelScope.launch { bloque() }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // 3. Amigos y eventos cercanos
    // ═════════════════════════════════════════════════════════════════════════

    private fun iniciarRadarDeAmigos() {
        val detector = detectorProximidad ?: return
        viewModelScope.launch {
            detector.ubicacionPropia().catch { }.collect { lastLocation = it }
        }
        viewModelScope.launch {
            detector.descubrir().catch { }.collect { lista ->
                _nearbyFriends.value = lista
                val ahora = System.currentTimeMillis()
                lista.forEach { amigo ->
                    val ultimo = ultimoEncuentroPorAmigo[amigo.id]
                    if (ultimo == null || ahora - ultimo >= PetBalance.FRIEND_SPARK_COOLDOWN_MILLIS) {
                        ultimoEncuentroPorAmigo[amigo.id] = ahora
                        saludarAmigo(amigo)
                    }
                }
            }
        }
    }

    /** Un amigo apareció cerca: la mascota lo avisa y la persona gana chispas (con tope diario). */
    private fun saludarAmigo(amigo: Dispositivo) {
        viewModelScope.launch {
            val mascota = nombreMascota()
            val amigoNombre = amigo.nombre.ifBlank { "un amigo" }
            val distancia = amigo.distanciaMetros?.toInt()
            val resultado = repository.earnSparkFromFriend(ownerId)
            val texto = PetNotificationHelper.textoAmigoCercano(mascota, amigoNombre, distancia)
            val textoCompleto = if (resultado.exito) "$texto Ganaste raciones solares ☀" else texto
            mostrarMensaje(textoCompleto, 7_000L)
            gestorHistorialMichi?.agregarMensaje(mascota, textoCompleto, TipoMensajeMichi.AMIGO)
            if (!isAppForeground) {
                appContext?.let {
                    PetNotificationHelper.notificarAmigoCercano(
                        context = it,
                        mascota = mascota,
                        amigoNombre = amigoNombre,
                        distanciaMetros = distancia,
                        amigoId = amigo.usuarioId ?: amigo.id
                    )
                }
            }
        }
    }

    private fun iniciarSensorDeEventos() {
        val repo = repositorioEventos ?: return
        val intereses = michiContextProvider?.interesesParaEventos ?: return
        viewModelScope.launch {
            appEnPrimerPlano.collectLatest { enPrimerPlano ->
                if (!enPrimerPlano) return@collectLatest
                while (isActive) {
                    val origen = lastLocation ?: UBICACION_POR_DEFECTO
                    val eventos = runCatching { repo.eventosCercanos(origen, RADIO_EVENTOS_METROS) }
                        .getOrDefault(emptyList())
                    val gustos = intereses.value
                    val afin = eventos.firstOrNull { ev ->
                        ev.id !in eventosNotificados && gustos.coincideCon("${ev.nombre} ${ev.descripcion}")
                    }
                    if (afin != null) {
                        eventosNotificados.add(afin.id)
                        val mascota = nombreMascota()
                        val textoEvento = "$mascota encontró un plan para ti: «${afin.nombre}». ¿Vamos?"
                        mostrarMensaje(textoEvento, 8_000L)
                        gestorHistorialMichi?.agregarMensaje(mascota, textoEvento, TipoMensajeMichi.EVENTO)
                        appContext?.let {
                            PetNotificationHelper.notificarEventoInteres(
                                context = it,
                                mascota = mascota,
                                eventoTitulo = afin.nombre,
                                detalle = afin.descripcion,
                                eventoId = afin.id
                            )
                        }
                    }
                    delay(35.seconds)
                }
            }
        }
        // Si la persona cambia sus gustos, los eventos se vuelven a evaluar.
        viewModelScope.launch {
            intereses.drop(1).collect {
                eventosNotificados.clear()
                appContext?.let { PetNotificationHelper.limpiarEventosNotificados(it) }
            }
        }
    }

    /** Cuando la energía CRUZA el 100 % (no cada vez que se abre la pantalla) se muestra un resumen. */
    /**
     * Cuando el Modo Súper se activa con la pantalla de la mascota a la vista, se celebra con un mensaje
     * y la animación de turbo. No avisa al abrir la pantalla con un Súper que ya estaba en marcha.
     */
    private fun vigilarModoSuper() {
        viewModelScope.launch {
            repository.observePet(ownerId).filterNotNull().collect { pet ->
                val antes = superDesdeAnterior
                superDesdeAnterior = pet.superDesdeMillis
                if (antes != null && pet.superDesdeMillis > antes && pet.modoSuperActivo()) {
                    val horas = PetBalance.SUPER_DURATION_MILLIS / 3_600_000L
                    _activeAnimation.value = PetActionType.TRAIN
                    val textoSuper = "¡${pet.name} despertó sus súper poderes! Durante $horas h ves los lugares y eventos de tu zona regional."
                    mostrarMensaje(textoSuper, 8_000L)
                    gestorHistorialMichi?.agregarMensaje(pet.name, textoSuper, TipoMensajeMichi.SUPER)
                }
            }
        }
    }

    private fun vigilarEnergiaLlena() {
        viewModelScope.launch {
            repository.observePet(ownerId).filterNotNull().collect { pet ->
                val antes = energiaAnterior
                energiaAnterior = pet.energy
                if (antes != null && antes < 100 && pet.energy >= 100) {
                    val reporte = construirResumen(pet.name)
                    _radarReport.value = reporte
                    gestorHistorialMichi?.agregarMensaje(pet.name, reporte, TipoMensajeMichi.ENERGIA)
                }
            }
        }
    }

    private fun vigilarLecturasObras() {
        val repo = repositorioLibreria ?: return
        viewModelScope.launch {
            repo.escucharLecturasObras(ownerId).collect { obraId ->
                val petActual = repository.observePet(ownerId).first()
                if (petActual != null && !petActual.isSleeping && petActual.energy > 50) {
                    val mascota = petActual.name
                    val textoLectura = "Alguien está leyendo tu obra en el mapa 📖"
                    mostrarMensaje("¡$mascota te avisa!: $textoLectura", 8_000L)
                    gestorHistorialMichi?.agregarMensaje(mascota, textoLectura, TipoMensajeMichi.LECTURA)
                    if (!isAppForeground) {
                        appContext?.let { PetNotificationHelper.notificarAlguienLeyendo(it, mascota, obraId = obraId) }
                    }
                }
            }
        }
    }

    private suspend fun construirResumen(mascota: String): String {
        val amigos = _nearbyFriends.value
        val origen = lastLocation ?: UBICACION_POR_DEFECTO
        val eventos = runCatching { repositorioEventos?.eventosCercanos(origen, RADIO_EVENTOS_METROS) ?: emptyList() }
            .getOrDefault(emptyList())

        return buildString {
            append("¡$mascota está a tope de energía! Esto hay cerca de ti:\n\n")
            if (amigos.isNotEmpty()) {
                val nombres = amigos.take(3).joinToString(", ") { it.nombre.ifBlank { "Un amigo" } }
                append("👥 Amigos: $nombres")
                if (amigos.size > 3) append(" y ${amigos.size - 3} más")
                append("\n")
            } else {
                append("👥 No hay amigos cerca por ahora.\n")
            }
            if (eventos.isNotEmpty()) {
                append("📍 Planes: ${eventos.take(2).joinToString(", ") { "«${it.nombre}»" }}\n")
            } else {
                append("📍 No hay planes registrados cerca hoy.\n")
            }
            append("\n¡Aprovechemos para salir a explorar!")
        }
    }

    private companion object {
        const val NOMBRE_POR_DEFECTO = PetBalance.DEFAULT_NAME
        const val RADIO_EVENTOS_METROS = 5_000.0
        // Sin GPS todavía se usa el centro de Cali, que es donde está la comunidad de Aréte.
        val UBICACION_POR_DEFECTO = Ubicacion(3.4516, -76.5320)
    }
}

class PetViewModelFactory(
    private val repository: PetRepository,
    private val ownerId: String,
    private val ownerNombre: String = "Usuario",
    private val viewerId: String,
    private val detectorProximidad: DetectorProximidad? = null,
    private val repositorioEventos: RepositorioEventos? = null,
    private val repositorioLibreria: RepositorioLibreria? = null,
    private val appContext: Context? = null,
    private val michiContextProvider: MichiContextProvider? = null
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return PetViewModel(
            repository, ownerId, ownerNombre, viewerId,
            detectorProximidad, repositorioEventos, repositorioLibreria, appContext, michiContextProvider
        ) as T
    }
}


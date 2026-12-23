package com.renea.arete_social.feature.comunidades

import com.renea.arete_social.domain.model.CambioFotoPublicacion

import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.PublicacionMuro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.repository.RepositorioReportesDeEspacio
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.ReporteModeracion
import com.renea.arete_social.domain.model.RolComunidad
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.domain.repository.RepositorioEventos
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.SilencioDeComunidad
import com.renea.arete_social.domain.repository.SincronizacionComunidades
import com.renea.arete_social.domain.util.formatearFechaNumericaLocal
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ComunidadDetalleViewModel(
    private val repositorioComunidades: RepositorioComunidades,
    private val repositorioEventos: RepositorioEventos,
    private val repositorioUsuarios: RepositorioUsuarios,
    private val comunidadId: String,
    val usuarioId: String,
    private val sincronizacion: SincronizacionComunidades? = null,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val repositorioReportes: RepositorioReportesDeEspacio? = null,
    private val repositorioModeracion: RepositorioModeracion? = null,
    private val silencio: SilencioDeComunidad? = null
) : ViewModel() {

    private fun mismoId(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        if (a.equals(b, ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(a, b) == true
    }

    private val _estado = MutableStateFlow<ComunidadDetalleUiState>(ComunidadDetalleUiState.Cargando)
    val estado: StateFlow<ComunidadDetalleUiState> = _estado.asStateFlow()

    private var publicacionesMuro: List<PublicacionMuro> = emptyList()
    private var archivosObservados: List<ArchivoComunidad>? = null

    init {
        sincronizacion?.anunciarMiembrosYPublicaciones(comunidadId)
        cargar()
        viewModelScope.launch {
            repositorioComunidades.observarArchivosComunidad(comunidadId).collect { archivos ->
                archivosObservados = archivos
                val actual = _estado.value
                if (actual is ComunidadDetalleUiState.Listo) _estado.value = actual.copy(archivos = archivos)
            }
        }
        if (sincronizacion != null) {
            viewModelScope.launch {
                sincronizacion.cambiosDelDetalle(comunidadId).collect { cargar() }
            }
        }
        if (repositorioReportes != null) {
            viewModelScope.launch {
                repositorioReportes.observarReportes(RepositorioReportesDeEspacio.ambitoComunidad(comunidadId)).collect { lista ->
                    val actual = _estado.value
                    if (actual is ComunidadDetalleUiState.Listo) {
                        _estado.value = actual.copy(
                            reportes = if (actual.puedeRevisarReportes) lista else emptyList()
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            repositorioEventos.eventosEliminados.collect { idEliminado ->
                val actual = _estado.value
                if (actual is ComunidadDetalleUiState.Listo) {
                    _estado.value = actual.copy(
                        eventos = actual.eventos.filterNot { it.id == idEliminado }
                    )
                }
            }
        }
        // Recargar eventos de esta comunidad cuando llega un evento por BLE/mesh,
        // sin esperar a que el usuario haga pull-to-refresh o navegue a otra pantalla.
        viewModelScope.launch {
            repositorioEventos.eventosActualizados.collect {
                val actual = _estado.value
                if (actual is ComunidadDetalleUiState.Listo) {
                    val eventosReales = runCatching {
                        withTimeoutOrNull(1000L) { repositorioEventos.listarPorComunidad(comunidadId) }
                    }.getOrNull() ?: return@collect
                    val listaEventos = eventosReales.map(::convertirEvento)
                    _estado.value = actual.copy(eventos = listaEventos)
                }
            }
        }
    }

    fun recargar() {
        sincronizacion?.anunciarMiembrosYPublicaciones(comunidadId)
        cargar()
    }

    private fun cargar() {
        viewModelScope.launch {
            val comunidad = runCatching { repositorioComunidades.obtenerComunidad(comunidadId) }.getOrNull()
            if (comunidad == null) {
                _estado.value = ComunidadDetalleUiState.Error("No se encontró la comunidad solicitada")
                return@launch
            }

            val esMiembro = runCatching { repositorioComunidades.esMiembro(comunidadId, usuarioId) }.getOrDefault(false)

            // Detectar si el propio usuario ya envió solicitud pero está pendiente de aprobación
            val solicitudEnviada = if (!esMiembro) {
                runCatching {
                    repositorioComunidades.listarSolicitudesPendientes(comunidadId).any { mismoId(it, usuarioId) }
                }.getOrDefault(false)
            } else false

            // Carga de roles de miembros desde el repositorio
            val rolesMap = runCatching { repositorioComunidades.listarMiembrosConRoles(comunidadId) }.getOrDefault(emptyMap())
            val miRolDirecto = rolesMap[usuarioId]
                ?: rolesMap.entries.firstOrNull { mismoId(it.key, usuarioId) }?.value
            val miRol = RolComunidad.desdeCodigo(
                miRolDirecto ?: if (mismoId(usuarioId, comunidad.liderId)) "LEADER" else if (esMiembro) "MEMBER" else ""
            ).codigo

            // Carga de miembros reales desde el repositorio
            val miembrosIds = runCatching { repositorioComunidades.listarMiembrosIds(comunidadId) }.getOrDefault(emptyList())
            val miembrosReales = miembrosIds.map { id ->
                val usuario = runCatching {
                    withTimeoutOrNull(500L) { repositorioUsuarios.obtenerPorId(id) }
                }.getOrNull()

                val rolMiembroRaw = rolesMap[id]
                    ?: rolesMap.entries.firstOrNull { mismoId(it.key, id) }?.value
                val rolObj = RolComunidad.desdeCodigo(rolMiembroRaw ?: if (mismoId(id, comunidad.liderId)) "LEADER" else "MEMBER")
                val rolTexto = rolObj.texto
                val emoji = rolObj.emoji
                val nombreFallback = if (mismoId(id, usuarioId)) "Yo (${id.take(6)})" else if (mismoId(id, comunidad.liderId)) "Líder (${id.take(6)})" else "Miembro (${id.take(6)})"

                MiembroComunidad(
                    id = id,
                    nombre = usuario?.nombre?.ifBlank { null } ?: nombreFallback,
                    rol = rolTexto,
                    online = usuario?.estadoVisibilidad != Visibilidad.INVISIBLE,
                    avatarEmoji = emoji,
                    fotoUrl = usuario?.foto
                )
            }

            val listaMiembros = miembrosReales.ifEmpty {
                listOf(
                    MiembroComunidad(id = comunidad.liderId.ifBlank { "lider" }, nombre = "Comandante Zero", rol = "Líder", online = true, avatarEmoji = "🛡️")
                )
            }

            // Carga de publicaciones reales del muro desde el repositorio
            publicacionesMuro = runCatching { repositorioComunidades.listarPublicacionesMuro(comunidadId) }.getOrDefault(emptyList())

            // Carga de eventos comunitarios reales geolocalizados
            val eventosReales = runCatching {
                withTimeoutOrNull(1000L) { repositorioEventos.listarPorComunidad(comunidadId) }
            }.getOrNull() ?: emptyList()
            val listaEventos = eventosReales.map(::convertirEvento)

            // Carga de archivos reales de la comunidad
            val listaArchivos = runCatching { repositorioComunidades.listarArchivosComunidad(comunidadId) }.getOrDefault(emptyList())

            // Carga de solicitudes pendientes (solo relevante para líder/admin de comunidad privada)
            val solicitudes = if (!comunidad.tipo.esTipoComunidadAbierta() && RolComunidad.desdeCodigo(miRol).puedeGestionar()) {
                runCatching { repositorioComunidades.listarSolicitudesPendientes(comunidadId) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val invitables = if (!comunidad.tipo.esTipoComunidadAbierta() && RolComunidad.desdeCodigo(miRol).puedeGestionar()) {
                val idsExistentes = (miembrosIds + solicitudes + listOf(usuarioId)).toSet()
                com.renea.arete_social.feature.auth.GestorAmistades.amigosIds.value
                    .filter { amigoId -> idsExistentes.none { mismoId(it, amigoId) } }
                    .map { amigoId ->
                        val usuario = runCatching {
                            withTimeoutOrNull(400L) { repositorioUsuarios.obtenerPorId(amigoId) }
                        }.getOrNull()
                        MiembroComunidad(
                            id = amigoId,
                            nombre = usuario?.nombre?.ifBlank { null } ?: "Amistad (${amigoId.take(6)})",
                            rol = "Amistad",
                            online = usuario?.estadoVisibilidad != Visibilidad.INVISIBLE,
                            avatarEmoji = "🤝",
                            fotoUrl = usuario?.foto
                        )
                    }
            } else {
                emptyList()
            }

            val anterior = _estado.value
            val silenciada = if (anterior is ComunidadDetalleUiState.Listo) anterior.notificacionesSilenciadas else false
            val rolObj = RolComunidad.desdeCodigo(miRol)
            val puedeRevisar = rolObj.puedeGestionar() || rolObj == RolComunidad.MODERATOR
            val reportes = if (puedeRevisar) {
                runCatching {
                    repositorioReportes?.listarReportes(RepositorioReportesDeEspacio.ambitoComunidad(comunidadId))
                        ?: emptyList()
                }.getOrDefault(emptyList())
            } else emptyList()

            _estado.value = ComunidadDetalleUiState.Listo(
                comunidad = comunidad,
                uniendose = false,
                esMiembro = esMiembro,
                miRol = miRol,
                notificacionesSilenciadas = silenciada,
                publicaciones = publicacionesMuro,
                miembros = listaMiembros,
                eventos = listaEventos,
                archivos = archivosObservados ?: listaArchivos,
                solicitudesPendientes = solicitudes,
                solicitudEnviada = solicitudEnviada,
                contactosInvitables = invitables,
                reportes = reportes
            )

        }
    }

    fun subirArchivo(context: android.content.Context, uri: android.net.Uri) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return

        viewModelScope.launch {
            try {
                val miUsuario = runCatching { repositorioUsuarios.obtenerPorId(usuarioId) }.getOrNull()
                val miNombre = miUsuario?.nombre?.ifBlank { "Usuario" } ?: "Usuario"
                val archivo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val bytes = leerAdjunto(context, uri, ArchivoComunidad.MAX_BYTES, "El archivo supera los 54 MB.")
                    val nombre = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    Triple(bytes, nombre ?: "Archivo_${System.currentTimeMillis()}", resolver.getType(uri) ?: "*/*")
                }
                repositorioComunidades.subirArchivoComunidad(
                    comunidadId = comunidadId,
                    autorId = usuarioId,
                    autorNombre = miNombre,
                    nombreArchivo = archivo.second,
                    bytes = archivo.first,
                    tipoMime = archivo.third
                )
                cargar()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, e.message ?: "No se pudo guardar el archivo.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun leerAdjunto(context: android.content.Context, uri: android.net.Uri, limite: Int, exceso: String): ByteArray {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { entrada ->
            val buffer = ByteArray(8192)
            val salida = java.io.ByteArrayOutputStream()
            while (true) {
                val leidos = entrada.read(buffer)
                if (leidos < 0) break
                require(salida.size() + leidos <= limite) { exceso }
                salida.write(buffer, 0, leidos)
            }
            salida.toByteArray()
        }
        require(bytes != null && bytes.isNotEmpty()) { "No se pudo leer el adjunto o está vacío." }
        return bytes
    }

    val progresoArchivosLan = repositorioComunidades.observarProgresoArchivosLan(comunidadId)

    fun solicitarArchivosLan() {
        repositorioComunidades.solicitarArchivosLan(comunidadId)
    }

    fun descargarArchivoLan(archivoId: String) {
        repositorioComunidades.descargarArchivoLan(comunidadId, archivoId)
    }

    suspend fun prepararArchivoParaAbrir(archivo: ArchivoComunidad): ArchivoComunidad? =
        repositorioComunidades.prepararArchivoParaAbrir(comunidadId, archivo.id)

    fun toggleMembresia() {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        val nuevoEstado = !actual.esMiembro
        _estado.value = actual.copy(uniendose = true)

        viewModelScope.launch {
            runCatching {
                if (nuevoEstado) {
                    repositorioComunidades.unirseAComunidad(comunidadId, usuarioId)
                } else {
                    repositorioComunidades.salirDeComunidad(comunidadId, usuarioId)
                }
            }.onSuccess {
                cargar()
            }.onFailure {
                val actualTrasFallo = _estado.value
                if (actualTrasFallo is ComunidadDetalleUiState.Listo) {
                    _estado.value = actualTrasFallo.copy(uniendose = false)
                }
            }
        }
    }

    fun publicar(
        context: android.content.Context,
        texto: String,
        foto: ByteArray? = null,
        categoria: String = "Todos",
        alTerminar: (Boolean) -> Unit = {}
    ) {
        val actual = _estado.value
        val textoLimpio = texto.trim()
        if (actual !is ComunidadDetalleUiState.Listo || !actual.puedeGestionar || (textoLimpio.isEmpty() && foto == null)) {
            alTerminar(false)
            return
        }

        viewModelScope.launch {
            val miUsuario = runCatching { repositorioUsuarios.obtenerPorId(usuarioId) }.getOrNull()
            val miNombre = miUsuario?.nombre?.ifBlank { "Tú" } ?: "Tú"

            try {
                repositorioComunidades.crearPublicacionMuro(
                    comunidadId = comunidadId,
                    autorId = usuarioId,
                    autorNombre = miNombre,
                    contenido = textoLimpio,
                    imagenBytes = foto,
                    categoria = categoria,
                    oficial = true
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, e.message ?: "No se pudo publicar.", android.widget.Toast.LENGTH_SHORT).show()
                alTerminar(false)
                return@launch
            }

            alTerminar(true)
            cargar()
        }
    }

    internal fun esAutorPublicacion(autorId: String): Boolean = mismoId(autorId, usuarioId)

    internal suspend fun editarPublicacion(publicacionId: String, texto: String, foto: CambioFotoPublicacion) {
        repositorioComunidades.editarPublicacionMuro(comunidadId, publicacionId, usuarioId, texto, foto)
        cargar()
    }

    internal suspend fun retirarPublicacion(publicacionId: String) {
        repositorioComunidades.retirarPublicacionMuro(comunidadId, publicacionId, usuarioId)
        cargar()
    }

    internal suspend fun descargarFotoPublicacion(publicacionId: String, revision: Long): Boolean {
        val guardada = repositorioComunidades.descargarFotoPublicacion(comunidadId, publicacionId, revision)
        if (guardada) {
            publicacionesMuro = repositorioComunidades.listarPublicacionesMuro(comunidadId)
            val actual = _estado.value
            if (actual is ComunidadDetalleUiState.Listo) {
                _estado.value = actual.copy(publicaciones = publicacionesMuro)
            }
        }
        return guardada
    }

    fun toggleLike(pubId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return

        viewModelScope.launch {
            repositorioComunidades.toggleLikePublicacion(comunidadId, pubId, usuarioId)
            cargar()
        }
    }

    private fun convertirEvento(evento: com.renea.arete_social.domain.model.Evento): EventoComunidad {
        val ubicacion = evento.ubicacion.takeIf { evento.ubicacionConocida }
        return EventoComunidad(
            id = evento.id,
            titulo = evento.nombre,
            fecha = formatearFecha(evento.fecha),
            ubicacion = ubicacion?.let { String.format(Locale.ROOT, "📍 Lat: %.4f, Lon: %.4f", it.latitud, it.longitud) }
                ?: "Sin ubicación",
            descripcion = evento.descripcion,
            asistentes = evento.participantesIds.size,
            asistire = evento.asistenciaElegida(evento.participantesIds.any { mismoId(it, usuarioId) }),
            latitud = ubicacion?.latitud,
            longitud = ubicacion?.longitud,
            eventoReal = evento,
            puedeCambiarAsistencia = !evento.cancelado && !mismoId(evento.creadorId, usuarioId)
        )
    }

    fun toggleAsistir(eventoId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return

        val evento = actual.eventos.find { it.id == eventoId } ?: return
        if (!evento.puedeCambiarAsistencia) return
        val vaAAsistir = !evento.asistire

        viewModelScope.launch {
            runCatching {
                if (vaAAsistir) {
                    repositorioEventos.unirse(eventoId, usuarioId)
                } else {
                    repositorioEventos.salir(eventoId, usuarioId)
                }
            }.onSuccess { cargar() }
        }
    }

    fun alternarNotificaciones() {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        val nuevoSilenciado = silencio?.alternar(comunidadId) ?: return
        _estado.value = actual.copy(notificacionesSilenciadas = nuevoSilenciado)
    }

    fun sincronizarNotificaciones() {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        val silenciada = silencio?.estaSilenciada(comunidadId) ?: return
        if (actual.notificacionesSilenciadas != silenciada) {
            _estado.value = actual.copy(notificacionesSilenciadas = silenciada)
        }
    }

    fun actualizarComunidad(
        nombre: String,
        descripcion: String,
        tipo: String,
        fotoBytes: ByteArray? = null,
        extension: String = "jpg",
        onError: (String) -> Unit = {},
        onExito: () -> Unit = {}
    ) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return

        viewModelScope.launch {
            try {
                val urlFoto = fotoBytes?.let {
                    repositorioComunidades.subirAvatarComunidad(comunidadId, it, extension)
                }
                repositorioComunidades.actualizarComunidad(comunidadId, nombre, descripcion, tipo, urlFoto)
                cargar()
                onExito()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: "No se pudo actualizar la comunidad.")
            }
        }
    }

    fun asignarRol(usuarioDestinoId: String, nuevoRol: String) {
        viewModelScope.launch {
            runCatching {
                repositorioComunidades.asignarRol(comunidadId, usuarioDestinoId, nuevoRol)
            }.onSuccess {
                cargar()
            }
        }
    }

    fun transferirLiderazgo(nuevoLiderId: String) {
        viewModelScope.launch {
            runCatching {
                repositorioComunidades.transferirLiderazgo(comunidadId, nuevoLiderId)
            }.onSuccess {
                cargar()
            }
        }
    }

    fun eliminarComunidad(onEliminada: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                repositorioComunidades.eliminarComunidad(comunidadId)
            }.onSuccess {
                onEliminada()
            }
        }
    }

    /**
     * Aprueba la solicitud de membresía de [solicitanteId].
     * Solo debe llamarse cuando el usuario actual es LIDER, OWNER o MODERADOR.
     * Tras aprobarse, recarga el estado (el solicitante desaparece de la bandeja y
     * aparece en la lista de miembros en cuanto el ledger se sincroniza).
     */
    fun aprobarSolicitud(solicitanteId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        if (!actual.puedeGestionar) return

        viewModelScope.launch {
            runCatching {
                repositorioComunidades.aprobarMiembro(comunidadId, solicitanteId)
            }.onSuccess {
                cargar()
            }
        }
    }

    /**
     * Rechaza la solicitud de membresía de [solicitanteId].
     * Actualiza el estado del miembro a EXPELLED en Room sin emitir una operación de ledger
     * (el rechazo no necesita propagarse por mesh — simplemente dejamos de considerar la solicitud).
     */
    fun rechazarSolicitud(solicitanteId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        if (!actual.puedeGestionar) return

        // Optimistic UI: eliminar de la lista localmente
        _estado.value = actual.copy(
            solicitudesPendientes = actual.solicitudesPendientes.filterNot { it == solicitanteId }
        )

        viewModelScope.launch {
            // Marcar al solicitante como EXPELLED en Room para evitar que reaparezca
            runCatching {
                repositorioComunidades.salirDeComunidad(comunidadId, solicitanteId)
            }
        }
    }

    /**
     * Expulsa a un miembro de la comunidad.
     * Solo disponible para el líder o administradores autorizados.
     */
    fun invitarMiembro(amigoId: String, onResultado: (Boolean) -> Unit = {}) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo || !actual.puedeGestionar) {
            onResultado(false)
            return
        }
        viewModelScope.launch {
            val ok = runCatching {
                repositorioComunidades.invitarMiembro(comunidadId, amigoId)
            }.getOrDefault(false)
            onResultado(ok)
        }
    }

    fun expulsarMiembro(miembroId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo) return
        if (!actual.puedeGestionar) return

        // Actualización optimista de la interfaz
        _estado.value = actual.copy(
            miembros = actual.miembros.filterNot { it.id == miembroId }
        )

        viewModelScope.launch {
            runCatching {
                repositorioComunidades.expulsarMiembro(comunidadId, miembroId)
            }.onSuccess {
                cargar()
            }
        }
    }

    /**
     * Reporta localmente a un miembro de esta comunidad. El reporte se guarda en el dispositivo
     * y se intenta entregar por la red P2P a los administradores/moderadores del espacio.
     */
    fun reportarMiembro(
        miembroId: String,
        motivo: MotivoReporte,
        descripcion: String,
        bloquearTambien: Boolean = false,
        onResultado: (Boolean) -> Unit = {}
    ) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo || mismoId(miembroId, usuarioId) ||
            (!actual.esMiembro && !actual.puedeRevisarReportes)
        ) {
            onResultado(false)
            return
        }
        viewModelScope.launch {
            val reporte = ReporteModeracion(
                id = java.util.UUID.randomUUID().toString(),
                reportadorId = usuarioId,
                reportadoId = miembroId,
                tipo = TipoReporte.USUARIO,
                referenciaId = comunidadId,
                motivo = motivo,
                descripcion = descripcion.trim().take(500).ifEmpty { null },
                creadoEn = System.currentTimeMillis()
            )
            val guardado = runCatching {
                repositorioReportes?.guardarReporte(
                    RepositorioReportesDeEspacio.ambitoComunidad(comunidadId), reporte
                ) == true
            }.getOrDefault(false)
            if (!guardado) {
                onResultado(false)
                return@launch
            }
            // Emitir antes de un posible bloqueo: el bloqueo purga los datos locales sobre esa persona.
            runCatching { sincronizacion?.emitirReporteComunidad(comunidadId, reporte) }
            if (bloquearTambien) {
                runCatching { repositorioModeracion?.bloquearUsuario(miembroId) }
            }
            onResultado(true)
        }
    }

    /** Descarta un reporte revisado por un administrador o moderador de la comunidad. */
    fun descartarReporte(reporteId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo || !actual.puedeRevisarReportes) return
        viewModelScope.launch {
            runCatching {
                repositorioReportes?.eliminarReporte(
                    RepositorioReportesDeEspacio.ambitoComunidad(comunidadId), reporteId
                )
            }
            cargar()
        }
    }

    /** Expulsa al miembro reportado y cierra el reporte (solo administradores). */
    fun expulsarReportado(reporteId: String, miembroId: String) {
        val actual = _estado.value
        if (actual !is ComunidadDetalleUiState.Listo || !actual.puedeGestionar) return
        viewModelScope.launch {
            runCatching {
                repositorioComunidades.expulsarMiembro(comunidadId, miembroId)
            }.onSuccess {
                runCatching {
                    repositorioReportes?.eliminarReporte(
                        RepositorioReportesDeEspacio.ambitoComunidad(comunidadId), reporteId
                    )
                }
                cargar()
            }
        }
    }


    private fun formatearFecha(timestamp: Long): String {
        return try {
            formatearFechaNumericaLocal(timestamp)
        } catch (_: Exception) {
            "Fecha programada"
        }
    }
}

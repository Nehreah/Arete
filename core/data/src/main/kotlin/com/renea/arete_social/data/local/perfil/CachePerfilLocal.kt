package com.renea.arete_social.data.local.perfil

import com.renea.arete_social.domain.repository.CopiaDelPerfilPropio

import android.content.SharedPreferences
import android.util.Log
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.model.CartaResumenP2P
import com.renea.arete_social.domain.model.ManifiestoPerfil
import com.renea.arete_social.domain.model.ObraLibreria
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.model.PerfilIntereses
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.SeccionBaseDatos
import com.renea.arete_social.domain.model.SeccionBitacoraDatos
import com.renea.arete_social.domain.model.SeccionCartasDatos
import com.renea.arete_social.domain.model.SeccionGustosDatos
import com.renea.arete_social.domain.model.SeccionHeader
import com.renea.arete_social.domain.model.SeccionLibreriaDatos
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.TipoSeccionPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
import com.renea.arete_social.domain.model.aObrasSnapshot
import com.renea.arete_social.domain.repository.CopiasPerfilCercano
import com.renea.arete_social.data.local.room.dao.PeerSectionDao
import com.renea.arete_social.data.local.room.entity.PeerBitacoraEntity
import com.renea.arete_social.data.local.room.entity.PeerGustosEntity
import com.renea.arete_social.data.local.room.entity.PeerLibreriaEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Copia local del perfil en TEXTO para la sincronía por Bluetooth.
 *
 *  - "mío": lo que mi teléfono entrega a quien me lo pida por Bluetooth. Se actualiza cada vez que
 *    mi perfil, mis estados o mi librería cambian con internet. Se entrega a cualquiera si mi perfil es público; si es privado ([SnapshotPerfil.privado]), solo a mis amistades.
 *  - "recibidos": perfiles de otras personas recibidos por Bluetooth, para verlos sin conexión.
 *    Se descartan a los 7 días y se conservan como máximo [MAX_RECIBIDOS].
 *
 * @param interesesProveedor Proveedor perezoso de los gustos/intereses del usuario actual.
 *   Se inyecta para evitar dependencia circular. Puede devolver null si no hay intereses cargados.
 * @param cartasEnviadasProveedor Proveedor perezoso de las últimas cartas enviadas para el perfil P2P.
 *   Solo se usa al construir la sección CARTAS del manifiesto (solo para amigos).
 * @param publicacionesLegadas Fuente local para reconstruir la bitácora de copias propias anteriores.
 */
class CachePerfilLocal(
    private val prefs: SharedPreferences?,
    private val reloj: () -> Long = System::currentTimeMillis,
    private val interesesProveedor: (() -> PerfilIntereses)? = null,
    private val cartasEnviadasProveedor: (() -> List<CartaResumenP2P>)? = null,
    private val peerSectionDao: PeerSectionDao? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val publicacionesLegadas: (String) -> List<PublicacionPerfil> = { emptyList() },
    private val cuentaRecibidosProveedor: (() -> String?)? = null,
    private val publicacionesLocalesActuales: ((String) -> List<PublicacionPerfil>?)? = null,
    private val esUsuarioBloqueado: (String) -> Boolean = { false }
) : CopiasPerfilCercano, CopiaDelPerfilPropio {
    companion object {
        const val MAX_RECIBIDOS = 50
        const val VIGENCIA_RECIBIDO_MS = 7L * 24 * 60 * 60 * 1000L
        private const val PREFIJO_MIO = "mio_"
        private const val PREFIJO_RECIBIDO = "rec_"
        private const val PREFIJO_BITACORA_VERIFICADA = "bitacora_autor_verificado_"
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private data class Recibidos(val cuenta: String?, val perfiles: Map<String, SnapshotPerfil>)
    private val recibidos = MutableStateFlow(Recibidos(null, emptyMap()))
    private val cambiosFotosBitacora = MutableStateFlow(0L)
    override fun observarCambiosFotosBitacora(): Flow<Long> = cambiosFotosBitacora
    private val escrituraBitacoraRoom = Mutex()

    init {
        if (cuentaRecibidosProveedor != null && prefs != null) {
            prefs.edit().also { editor ->
                prefs.all.keys.filter { it.startsWith(PREFIJO_RECIBIDO) }.forEach(editor::remove)
            }.apply()
        }
        actualizarCuentaRecibidos()
    }

    override fun cuentaRecibidosActual(): String? =
        if (cuentaRecibidosProveedor == null) "" else cuentaRecibidosProveedor.invoke()?.takeIf { it.isNotBlank() }

    private fun prefijoRecibidos(cuenta: String): String = if (cuenta.isEmpty()) PREFIJO_RECIBIDO
    else "cuenta_recibida_${AlmacenMediaPerfil.calcularHashSha256(cuenta.toByteArray(Charsets.UTF_8))}:"

    fun actualizarCuentaRecibidos() = synchronized(this) {
        val cuenta = cuentaRecibidosActual()
        if (recibidos.value.cuenta == cuenta) return@synchronized
        val perfiles = if (cuenta == null) emptyMap() else cargarRecibidos(cuenta)
        recibidos.value = Recibidos(cuenta, perfiles)
        if (!cuenta.isNullOrEmpty()) retirarBitacoraCaducadaRoom(cuenta)
    }

    private fun cargarRecibidos(cuenta: String): Map<String, SnapshotPerfil> {
        val prefs = prefs ?: return emptyMap()
        val prefijo = prefijoRecibidos(cuenta)
        val perfiles = mutableMapOf<String, SnapshotPerfil>()
        val caducados = mutableListOf<String>()
        for ((clave, valor) in prefs.all) {
            if (!clave.startsWith(prefijo)) continue
            val snapshot = (valor as? String)?.let(::leerJson) ?: continue
            if (vencido(snapshot)) {
                caducados.add(clave)
            } else {
                perfiles[snapshot.usuarioId] = migrarRutas(snapshot)
            }
        }
        if (caducados.isNotEmpty()) {
            prefs.edit().also { editor -> caducados.forEach(editor::remove) }.apply()
        }
        return perfiles
    }

    private fun cuentaAceptada(esperada: String?): String? {
        if (prefs == null) return null
        actualizarCuentaRecibidos()
        val cuenta = recibidos.value.cuenta ?: return null
        return cuenta.takeIf { cuentaRecibidosProveedor == null || esperada == cuenta }
    }

    private fun vencido(s: SnapshotPerfil) = reloj() - s.actualizadoEn > VIGENCIA_RECIBIDO_MS

    private fun leerJson(texto: String): SnapshotPerfil? =
        runCatching { json.decodeFromString(SnapshotPerfil.serializer(), texto) }.getOrNull()

    private fun migrarRutas(snapshot: SnapshotPerfil): SnapshotPerfil = snapshot.copy(
        foto = AlmacenMediaPerfil.migrarSiEsDataUrl(snapshot.foto, esAvatar = true),
        portada = AlmacenMediaPerfil.migrarSiEsDataUrl(snapshot.portada, esAvatar = false)
    )

    private fun decodificar(texto: String): SnapshotPerfil? = leerJson(texto)?.let(::migrarRutas)

    private fun escribir(prefs: SharedPreferences, clave: String, s: SnapshotPerfil) {
        prefs.edit().putString(clave, json.encodeToString(SnapshotPerfil.serializer(), s)).apply()
    }

    // ── Mi perfil (lo que entrego por Bluetooth) ─────────────────────────────

    private data class SnapshotPropio(val snapshot: SnapshotPerfil, val bitacoraPendiente: Boolean = false)

    fun miSnapshot(miId: String): SnapshotPerfil? = synchronized(this) {
        val propio = leerSnapshotPropio(miId) ?: return@synchronized null
        if (propio.bitacoraPendiente) propio.snapshot.copy(estados = emptyList()) else propio.snapshot
    }

    private fun leerSnapshotPropio(miId: String): SnapshotPropio? {
        val prefs = prefs ?: return null
        val clave = PREFIJO_MIO + miId
        val marca = PREFIJO_BITACORA_VERIFICADA + miId
        val snapshot = prefs.getString(clave, null)?.let(::decodificar) ?: return null
        val ahora = reloj()
        val verificado = prefs.getBoolean(marca, false)
        val vigentes = snapshot.estados.filter { it.ts > ahora - VIGENCIA_BITACORA_MS }
        val estados = if (verificado || vigentes.isEmpty()) vigentes else {
            // Las copias anteriores no guardaban el autor de cada entrada.
            val ids = vigentes.map { it.id }.toSet()
            val propias = runCatching { publicacionesLegadas(miId) }.getOrElse {
                // Si Keystore no está disponible no publicar una copia de autoría incierta
                // ni marcar como migrado el snapshot que se podrá sanear después.
                return SnapshotPropio(snapshot, bitacoraPendiente = true)
            }
            propias.filter { it.usuarioId == miId && it.id in ids }.aEstadosSnapshot(ahora)
        }
        if (verificado && estados == snapshot.estados) return SnapshotPropio(snapshot)
        val editor = prefs.edit().putBoolean(marca, true)
        val saneado = if (estados == snapshot.estados && vigentes.isEmpty()) snapshot else {
            val actualizado = snapshot.copy(estados = estados, actualizadoEn = ahora, perfilVer = snapshot.perfilVer + 1)
            editor.putString(clave, json.encodeToString(SnapshotPerfil.serializer(), actualizado))
            actualizado
        }
        editor.apply()
        return SnapshotPropio(saneado)
    }

    private fun modificarMio(
        miId: String,
        reemplazarBitacora: Boolean = false,
        cambio: (SnapshotPerfil) -> SnapshotPerfil
    ): Boolean = synchronized(this) {
        val prefs = prefs ?: return@synchronized false
        val existente = leerSnapshotPropio(miId)
        val bitacoraPendiente = existente?.bitacoraPendiente == true
        val actual = existente?.snapshot ?: SnapshotPerfil(usuarioId = miId, privado = true)
        val actualizado = cambio(actual)
        if (actualizado != actual || existente == null || (reemplazarBitacora && bitacoraPendiente)) {
            val copia = actualizado.copy(actualizadoEn = reloj(), perfilVer = actual.perfilVer + 1)
            val clave = PREFIJO_MIO + miId
            val marca = PREFIJO_BITACORA_VERIFICADA + miId
            val anterior = prefs.getString(clave, null)
            val verificado = prefs.getBoolean(marca, false)
            val editor = prefs.edit().putString(clave, json.encodeToString(SnapshotPerfil.serializer(), copia))
            if (!bitacoraPendiente || reemplazarBitacora) editor.putBoolean(marca, true)
            if (reemplazarBitacora) {
                if (!editor.commit()) {
                    prefs.edit().putString(clave, anterior).putBoolean(marca, verificado).apply()
                    return@synchronized false
                }
            } else editor.apply()
        }
        true
    }

    /** [privado] decide a quién se entrega por Bluetooth: false = a cualquiera cercano, true = solo a amistades. */
    fun actualizarMiPerfil(
        miId: String,
        nombre: String,
        descripcion: String,
        privado: Boolean,
        foto: String? = null,
        portada: String? = null,
        fotoHash: String? = null,
        portadaHash: String? = null,
        hobby: String? = null,
        deporte: String? = null,
        ritmoMusical: String? = null,
        serieFavorita: String? = null,
        libroFavorito: String? = null,
        signoZodiacal: String? = null,
        reemplazarCamposOpcionales: Boolean = false
    ) = modificarMio(miId) {
        it.copy(
            nombre = nombre,
            descripcion = descripcion,
            privado = privado,
            foto = if (reemplazarCamposOpcionales) foto else foto ?: it.foto,
            portada = if (reemplazarCamposOpcionales) portada else portada ?: it.portada,
            fotoHash = if (reemplazarCamposOpcionales) fotoHash else fotoHash ?: it.fotoHash,
            portadaHash = if (reemplazarCamposOpcionales) portadaHash else portadaHash ?: it.portadaHash,
            avatarLanHash = if (reemplazarCamposOpcionales || foto != null) {
                hashOriginalLan(foto, "avatar_", fotoHash)
            } else it.avatarLanHash,
            portadaLanHash = if (reemplazarCamposOpcionales || portada != null) {
                hashOriginalLan(portada, "portada_", portadaHash)
            } else it.portadaLanHash,
            hobby = if (reemplazarCamposOpcionales) hobby else hobby ?: it.hobby,
            deporte = if (reemplazarCamposOpcionales) deporte else deporte ?: it.deporte,
            ritmoMusical = if (reemplazarCamposOpcionales) ritmoMusical else ritmoMusical ?: it.ritmoMusical,
            serieFavorita = if (reemplazarCamposOpcionales) serieFavorita else serieFavorita ?: it.serieFavorita,
            libroFavorito = if (reemplazarCamposOpcionales) libroFavorito else libroFavorito ?: it.libroFavorito,
            signoZodiacal = if (reemplazarCamposOpcionales) signoZodiacal else signoZodiacal ?: it.signoZodiacal
        )
    }

    private fun hashOriginalLan(ruta: String?, prefijo: String, miniatura: String?): String? =
        AlmacenMediaPerfil.leerOriginalPerfilLan(ruta, prefijo)?.let(AlmacenMediaPerfil::calcularHashSha256)
            ?.takeUnless { it == miniatura }

    /**
     * Asegura que el snapshot local esté inicializado con los datos de sesión/caché,
     * permitiendo responder inmediatamente por Bluetooth aunque nunca se haya abierto la pantalla de Perfil.
     */
    fun asegurarMiSnapshotInicializado(
        miId: String,
        nombre: String?,
        descripcion: String?,
        foto: String?,
        portada: String?,
        privado: Boolean = false
    ) {
        val existente = miSnapshot(miId)
        if (existente != null && (
                existente.foto != null && existente.avatarLanHash == null ||
                    existente.portada != null && existente.portadaLanHash == null
                )
        ) {
            modificarMio(miId) { actual ->
                actual.copy(
                    avatarLanHash = actual.avatarLanHash ?: hashOriginalLan(actual.foto, "avatar_", actual.fotoHash),
                    portadaLanHash = actual.portadaLanHash ?: hashOriginalLan(actual.portada, "portada_", actual.portadaHash)
                )
            }
        }
        if (existente == null && !nombre.isNullOrBlank()) {
            val fotoHash = foto?.let { f ->
                if (f.startsWith("/") || f.startsWith("file:")) {
                    AlmacenMediaPerfil.obtenerOGenerarHashMiniatura(f, esAvatar = true)
                } else null
            }
            val portadaHash = portada?.let { p ->
                if (p.startsWith("/") || p.startsWith("file:")) {
                    AlmacenMediaPerfil.obtenerOGenerarHashMiniatura(p, esAvatar = false)
                } else null
            }
            actualizarMiPerfil(
                miId = miId,
                nombre = nombre,
                descripcion = descripcion ?: "",
                privado = privado,
                foto = foto,
                portada = portada,
                fotoHash = fotoHash,
                portadaHash = portadaHash
            )
        }
    }

    override fun actualizarPerfilPropio(miId: String, usuario: Usuario, fotoHash: String?, portadaHash: String?) {
        actualizarMiPerfil(
            miId = miId,
            nombre = usuario.nombre,
            descripcion = usuario.descripcion,
            privado = usuario.perfilPrivado,
            foto = usuario.foto,
            portada = usuario.portada,
            fotoHash = fotoHash,
            portadaHash = portadaHash,
            hobby = usuario.hobby,
            deporte = usuario.deporte,
            ritmoMusical = usuario.ritmoMusical,
            serieFavorita = usuario.serieFavorita,
            libroFavorito = usuario.libroFavorito,
            signoZodiacal = usuario.signoZodiacal,
            reemplazarCamposOpcionales = true
        )
    }

    override fun actualizarMisEstados(miId: String, publicaciones: List<PublicacionPerfil>): Boolean =
        modificarMio(miId, reemplazarBitacora = true) {
            // El almacén antiguo puede contener entradas recibidas de otros autores.
            val propias = (publicacionesLocalesActuales?.invoke(miId) ?: publicaciones)
                .filter { publicacion -> publicacion.usuarioId == miId }
            it.copy(estados = propias.aEstadosSnapshot(reloj()))
        }

    fun actualizarMisObras(miId: String, obras: List<ObraLibreria>) =
        modificarMio(miId) { it.copy(obras = obras.aObrasSnapshot()) }

    // ── Protocolo v2: Manifiesto y Secciones ──────────────────────────────────

    /**
     * Construye el manifiesto según el nivel de amistad:
     * - Amigo: Manifiesto completo con hashes de foto, portada y secciones disponibles.
     * - Desconocido: Manifiesto privado que contiene ÚNICAMENTE el nombre para chat y mapa.
     */
    fun miManifiesto(miId: String, esAmigo: Boolean): ManifiestoPerfil? {
        val snapshot = miSnapshot(miId) ?: return null
        val esPrivado = snapshot.privado && !esAmigo
        if (esPrivado) {
            return ManifiestoPerfil(
                v = 2,
                usuarioId = miId,
                nombre = snapshot.nombre,
                versionGlobal = snapshot.perfilVer,
                esPrivado = true,
                fotoHash = null,
                portadaHash = null,
                secciones = emptyMap(),
                actualizadoEn = snapshot.actualizadoEn
            )
        }

        val verSeccion = snapshot.perfilVer.coerceAtLeast(1L)
        val secMap = mutableMapOf<String, SeccionHeader>()
        if (snapshot.descripcion.isNotBlank()) {
            val bytesDesc = snapshot.descripcion.toByteArray(Charsets.UTF_8)
            secMap[TipoSeccionPerfil.BASE.name] = SeccionHeader(
                version = verSeccion,
                hashSha256 = AlmacenMediaPerfil.calcularHashSha256(bytesDesc),
                tamanoBytes = bytesDesc.size
            )
        }
        if (snapshot.estados.isNotEmpty()) {
            val jsonEstados = json.encodeToString(SeccionBitacoraDatos.serializer(), SeccionBitacoraDatos(snapshot.estados))
            val b = jsonEstados.toByteArray(Charsets.UTF_8)
            secMap[TipoSeccionPerfil.BITACORA.name] = SeccionHeader(
                version = verSeccion,
                hashSha256 = AlmacenMediaPerfil.calcularHashSha256(b),
                tamanoBytes = b.size
            )
        }
        if (snapshot.obras.isNotEmpty()) {
            val jsonObras = json.encodeToString(SeccionLibreriaDatos.serializer(), SeccionLibreriaDatos(snapshot.obras))
            val b = jsonObras.toByteArray(Charsets.UTF_8)
            secMap[TipoSeccionPerfil.LIBRERIA.name] = SeccionHeader(
                version = verSeccion,
                hashSha256 = AlmacenMediaPerfil.calcularHashSha256(b),
                tamanoBytes = b.size
            )
        }

        // Sección GUSTOS: anunciada si el usuario tiene intereses o datos personales registrados
        val intereses = interesesProveedor?.invoke()
        val todasLasEtiquetas = buildList {
            intereses?.categoriasSeleccionadas?.let { addAll(it) }
            intereses?.subcategoriasSeleccionadas?.let { addAll(it) }
            intereses?.gustosPersonalizados?.let { addAll(it) }
        }
        val tieneGustos = todasLasEtiquetas.isNotEmpty() ||
            !snapshot.hobby.isNullOrBlank() || !snapshot.deporte.isNullOrBlank() ||
            !snapshot.ritmoMusical.isNullOrBlank() || !snapshot.serieFavorita.isNullOrBlank() ||
            !snapshot.libroFavorito.isNullOrBlank() || !snapshot.signoZodiacal.isNullOrBlank()
        if (tieneGustos) {
            val jsonGustos = json.encodeToString(
                SeccionGustosDatos.serializer(),
                SeccionGustosDatos(
                    intereses = todasLasEtiquetas,
                    categorias = intereses?.categoriasSeleccionadas?.toList() ?: emptyList(),
                    hobby = snapshot.hobby,
                    deporte = snapshot.deporte,
                    ritmoMusical = snapshot.ritmoMusical,
                    serieFavorita = snapshot.serieFavorita,
                    libroFavorito = snapshot.libroFavorito,
                    signoZodiacal = snapshot.signoZodiacal
                )
            )
            val b = jsonGustos.toByteArray(Charsets.UTF_8)
            secMap[TipoSeccionPerfil.GUSTOS.name] = SeccionHeader(
                version = verSeccion,
                hashSha256 = AlmacenMediaPerfil.calcularHashSha256(b),
                tamanoBytes = b.size
            )
        }

        // Sección CARTAS: anunciada si hay cartas disponibles para compartir con amigos (opt-in)
        if (esAmigo) {
            val cartasParaCompartir = cartasEnviadasProveedor?.invoke() ?: emptyList()
            if (cartasParaCompartir.isNotEmpty()) {
                val jsonCartas = json.encodeToString(
                    SeccionCartasDatos.serializer(),
                    SeccionCartasDatos(cartasParaCompartir)
                )
                val b = jsonCartas.toByteArray(Charsets.UTF_8)
                secMap[TipoSeccionPerfil.CARTAS.name] = SeccionHeader(
                    version = verSeccion,
                    hashSha256 = AlmacenMediaPerfil.calcularHashSha256(b),
                    tamanoBytes = b.size
                )
            }
        }

        return ManifiestoPerfil(
            v = 2,
            usuarioId = miId,
            nombre = snapshot.nombre,
            versionGlobal = snapshot.perfilVer,
            esPrivado = false,
            fotoHash = snapshot.fotoHash,
            portadaHash = snapshot.portadaHash,
            secciones = secMap,
            actualizadoEn = snapshot.actualizadoEn,
            avatarLanHash = snapshot.avatarLanHash,
            portadaLanHash = snapshot.portadaLanHash
        )
    }

    fun obtenerDatosSeccion(miId: String, seccion: TipoSeccionPerfil): String? {
        val snapshot = miSnapshot(miId) ?: return null
        return when (seccion) {
            TipoSeccionPerfil.BASE -> json.encodeToString(SeccionBaseDatos.serializer(), SeccionBaseDatos(snapshot.descripcion))
            TipoSeccionPerfil.BITACORA -> json.encodeToString(SeccionBitacoraDatos.serializer(), SeccionBitacoraDatos(snapshot.estados))
            TipoSeccionPerfil.LIBRERIA -> json.encodeToString(SeccionLibreriaDatos.serializer(), SeccionLibreriaDatos(snapshot.obras))
            TipoSeccionPerfil.GUSTOS -> {
                val intereses = interesesProveedor?.invoke()
                val etiquetas = buildList {
                    intereses?.categoriasSeleccionadas?.let { addAll(it) }
                    intereses?.subcategoriasSeleccionadas?.let { addAll(it) }
                    intereses?.gustosPersonalizados?.let { addAll(it) }
                }
                val tieneGustos = etiquetas.isNotEmpty() ||
                    !snapshot.hobby.isNullOrBlank() || !snapshot.deporte.isNullOrBlank() ||
                    !snapshot.ritmoMusical.isNullOrBlank() || !snapshot.serieFavorita.isNullOrBlank() ||
                    !snapshot.libroFavorito.isNullOrBlank() || !snapshot.signoZodiacal.isNullOrBlank()
                if (!tieneGustos) return null
                json.encodeToString(
                    SeccionGustosDatos.serializer(),
                    SeccionGustosDatos(
                        intereses = etiquetas,
                        categorias = intereses?.categoriasSeleccionadas?.toList() ?: emptyList(),
                        hobby = snapshot.hobby,
                        deporte = snapshot.deporte,
                        ritmoMusical = snapshot.ritmoMusical,
                        serieFavorita = snapshot.serieFavorita,
                        libroFavorito = snapshot.libroFavorito,
                        signoZodiacal = snapshot.signoZodiacal
                    )
                )
            }
            TipoSeccionPerfil.CARTAS -> {
                val cartas = cartasEnviadasProveedor?.invoke() ?: return null
                if (cartas.isEmpty()) return null
                json.encodeToString(SeccionCartasDatos.serializer(), SeccionCartasDatos(cartas))
            }
            else -> null
        }
    }

    private fun limpiarSeccionesRoomSiFaltan(
        usuarioId: String,
        tieneGustos: Boolean,
        tieneLibreria: Boolean
    ) {
        val dao = peerSectionDao ?: return
        if (tieneGustos && tieneLibreria) return
        scope.launch {
            if (!tieneGustos) dao.deleteGustos(usuarioId)
            if (!tieneLibreria) dao.deleteLibreria(usuarioId)
        }
    }

    private fun sincronizarBitacoraRoom(cuenta: String, usuarioId: String) {
        val dao = peerSectionDao ?: return
        scope.launch {
            escrituraBitacoraRoom.withLock {
                val lote = recibidos.value
                if (lote.cuenta != cuenta || cuentaRecibidosActual() != cuenta) return@withLock
                val ahora = reloj()
                val estados = lote.perfiles[usuarioId]?.estados.orEmpty()
                    .filter { it.ts > ahora - VIGENCIA_BITACORA_MS }
                    .map { PeerBitacoraEntity(it.id, usuarioId, it.texto, fotoHash = it.fotoHash, fecha = it.ts, cuentaLocal = cuenta) }
                dao.reemplazarBitacora(usuarioId, cuenta, estados)
            }
        }
    }

    private fun retirarBitacoraCaducadaRoom(cuenta: String) {
        val dao = peerSectionDao ?: return
        scope.launch {
            escrituraBitacoraRoom.withLock {
                if (cuentaRecibidosActual() != cuenta) return@withLock
                try {
                    dao.retirarBitacoraCaducada(cuenta, reloj() - VIGENCIA_BITACORA_MS)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("CachePerfilLocal", "No se pudo retirar la bitácora caducada (${e.javaClass.simpleName})")
                }
            }
        }
    }

    private fun mismoContenidoSeccion(a: SeccionHeader, b: SeccionHeader): Boolean =
        a.tamanoBytes == b.tamanoBytes &&
            a.hashSha256.isNotBlank() &&
            a.hashSha256.equals(b.hashSha256, ignoreCase = true)

    fun guardarManifiestoRecibido(
        m: ManifiestoPerfil,
        cuentaEsperada: String? = cuentaRecibidosActual()
    ): Boolean = synchronized(this) {
        val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized false
        val existente = buscarRecibido(recibidos.value.perfiles, m.usuarioId)
        if (existente != null && m.versionGlobal > 0L && existente.perfilVer > 0L && m.versionGlobal < existente.perfilVer) {
            return@synchronized false
        }
        val previo = existente ?: SnapshotPerfil(usuarioId = m.usuarioId)
        val usuarioId = m.usuarioId
        val tieneGustos = TipoSeccionPerfil.GUSTOS.name in m.secciones && !m.esPrivado
        val tieneLibreria = TipoSeccionPerfil.LIBRERIA.name in m.secciones && !m.esPrivado
        val nuevo = if (m.esPrivado) {
            SnapshotPerfil(
                usuarioId = usuarioId,
                nombre = m.nombre,
                privado = true,
                perfilVer = m.versionGlobal
            )
        } else {
            val aplicadasVigentes = previo.seccionesAplicadas.mapNotNull { (sec, headerPrevio) ->
                val headerNuevo = m.secciones[sec] ?: return@mapNotNull null
                if (mismoContenidoSeccion(headerPrevio, headerNuevo) && headerNuevo.version >= headerPrevio.version) {
                    sec to headerNuevo
                } else null
            }.toMap()
            previo.copy(
                nombre = m.nombre,
                privado = false,
                perfilVer = m.versionGlobal,
                descripcion = previo.descripcion.takeIf { TipoSeccionPerfil.BASE.name in m.secciones }.orEmpty(),
                foto = previo.foto.takeIf {
                    m.fotoHash != null && m.fotoHash == previo.fotoHash && m.avatarLanHash == previo.avatarLanHash
                },
                portada = previo.portada.takeIf {
                    m.portadaHash != null && m.portadaHash == previo.portadaHash && m.portadaLanHash == previo.portadaLanHash
                },
                fotoHash = m.fotoHash,
                portadaHash = m.portadaHash,
                avatarLanHash = m.avatarLanHash,
                portadaLanHash = m.portadaLanHash,
                estados = previo.estados.takeIf { TipoSeccionPerfil.BITACORA.name in aplicadasVigentes }.orEmpty(),
                obras = previo.obras.takeIf { tieneLibreria }.orEmpty(),
                intereses = previo.intereses.takeIf { tieneGustos },
                hobby = previo.hobby.takeIf { tieneGustos },
                deporte = previo.deporte.takeIf { tieneGustos },
                ritmoMusical = previo.ritmoMusical.takeIf { tieneGustos },
                serieFavorita = previo.serieFavorita.takeIf { tieneGustos },
                libroFavorito = previo.libroFavorito.takeIf { tieneGustos },
                signoZodiacal = previo.signoZodiacal.takeIf { tieneGustos },
                seccionesAplicadas = aplicadasVigentes
            )
        }
        guardarRecibido(nuevo, cuenta)
    }

    fun guardarSeccionRecibida(
        usuarioId: String,
        seccion: TipoSeccionPerfil,
        jsonDatos: String,
        cabeceraAplicada: SeccionHeader? = null,
        cuentaEsperada: String? = cuentaRecibidosActual()
    ) = synchronized(this) {
        val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized false
        val previo = buscarRecibido(recibidos.value.perfiles, usuarioId) ?: SnapshotPerfil(usuarioId = usuarioId)
        var aplicado = true
        val actualizado = when (seccion) {
            TipoSeccionPerfil.BASE -> {
                val d = runCatching { json.decodeFromString(SeccionBaseDatos.serializer(), jsonDatos) }.getOrNull()
                if (d != null) previo.copy(descripcion = d.descripcion) else { aplicado = false; previo }
            }
            TipoSeccionPerfil.BITACORA -> {
                val d = runCatching { json.decodeFromString(SeccionBitacoraDatos.serializer(), jsonDatos) }.getOrNull()
                if (d != null) previo.copy(estados = d.estados) else { aplicado = false; previo }
            }
            TipoSeccionPerfil.LIBRERIA -> {
                val d = runCatching { json.decodeFromString(SeccionLibreriaDatos.serializer(), jsonDatos) }.getOrNull()
                if (d != null) {
                    peerSectionDao?.let { dao ->
                        scope.launch {
                            val entidades = d.obras.map { o ->
                                PeerLibreriaEntity(
                                    obraId = o.id,
                                    usuarioId = usuarioId,
                                    titulo = o.titulo,
                                    sinopsis = "",
                                    tipo = o.tipo,
                                    caracteresTotal = o.contenido.length,
                                    contenido = o.contenido,
                                    actualizadoEn = o.ts
                                )
                            }
                            dao.insertOrUpdateLibreria(entidades)
                        }
                    }
                    previo.copy(obras = d.obras)
                } else { aplicado = false; previo }
            }
            TipoSeccionPerfil.GUSTOS -> {
                val d = runCatching { json.decodeFromString(SeccionGustosDatos.serializer(), jsonDatos) }.getOrNull()
                if (d != null) {
                    peerSectionDao?.let { dao ->
                        scope.launch {
                            dao.insertOrUpdateGustos(
                                PeerGustosEntity(
                                    usuarioId = usuarioId,
                                    interesesJson = json.encodeToString(ListSerializer(String.serializer()), d.intereses),
                                    categoriasJson = json.encodeToString(ListSerializer(String.serializer()), d.categorias)
                                )
                            )
                        }
                    }
                    // Guardamos los intereses y gustos personales en el snapshot recibido
                    previo.copy(
                        intereses = d.intereses,
                        hobby = d.hobby,
                        deporte = d.deporte,
                        ritmoMusical = d.ritmoMusical,
                        serieFavorita = d.serieFavorita,
                        libroFavorito = d.libroFavorito,
                        signoZodiacal = d.signoZodiacal
                    )
                } else { aplicado = false; previo }
            }
            TipoSeccionPerfil.CARTAS -> {
                // Las cartas recibidas vía manifiesto se almacenan separadamente; aquí solo
                // actualizamos el timestamp para indicar que el intercambio fue exitoso.
                previo.copy(actualizadoEn = reloj())
            }
            else -> { aplicado = false; previo }
        }
        val conCabecera = if (aplicado && cabeceraAplicada != null) {
            actualizado.copy(seccionesAplicadas = actualizado.seccionesAplicadas + (seccion.name to cabeceraAplicada))
        } else {
            actualizado
        }
        guardarRecibido(conCabecera, cuenta)
    }

    // ── Perfiles recibidos por Bluetooth ─────────────────────────────────────

    /** Guarda el perfil recibido con la hora de recepción de ESTE dispositivo (no la del emisor). */
    fun guardarRecibido(snapshot: SnapshotPerfil, cuentaEsperada: String? = cuentaRecibidosActual()): Boolean = synchronized(this) {
        val prefs = prefs ?: return@synchronized false
        val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized false
        val guardado = snapshot.copy(actualizadoEn = reloj())
        val anterior = recibidos.value.perfiles[guardado.usuarioId]
        escribir(prefs, prefijoRecibidos(cuenta) + guardado.usuarioId, guardado)
        recibidos.update { it.copy(perfiles = it.perfiles + (guardado.usuarioId to guardado)) }
        limpiarSeccionesRoomSiFaltan(
            usuarioId = guardado.usuarioId,
            tieneGustos = !guardado.privado && guardado.intereses != null,
            tieneLibreria = !guardado.privado && guardado.obras.isNotEmpty()
        )
        if (anterior == null || anterior.estados != guardado.estados) {
            sincronizarBitacoraRoom(cuenta, guardado.usuarioId)
        }
        if (anterior == null || anterior.estados != guardado.estados ||
            anterior.avatarLanHash != guardado.avatarLanHash || anterior.portadaLanHash != guardado.portadaLanHash
        ) {
            limpiarFotosBitacoraRecibidas(cuenta)
        }
        podar(prefs, cuenta)
        true
    }

    /** Revoca datos cacheados de un contacto (fin de amistad, bloqueo o cambio a privado). */
    fun revocarRecibido(
        usuarioId: String,
        mantenerNombre: Boolean = true,
        cuentaEsperada: String? = cuentaRecibidosActual()
    ) = synchronized(this) {
        val prefs = prefs ?: return@synchronized
        val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized
        val res = resolverIdentidad
        val claves = recibidos.value.perfiles.keys.filter { k ->
            k == usuarioId || res?.mismoUsuario(k, usuarioId) == true
        }.ifEmpty { listOf(usuarioId) }
        limpiarSeccionesRoomSiFaltan(usuarioId, tieneGustos = false, tieneLibreria = false)
        for (clave in claves) {
            val previo = recibidos.value.perfiles[clave]
            if (mantenerNombre && previo != null) {
                val revocado = SnapshotPerfil(
                    usuarioId = clave,
                    nombre = previo.nombre,
                    privado = true,
                    perfilVer = previo.perfilVer,
                    actualizadoEn = reloj()
                )
                escribir(prefs, prefijoRecibidos(cuenta) + clave, revocado)
                recibidos.update { it.copy(perfiles = it.perfiles + (clave to revocado)) }
            } else {
                prefs.edit().remove(prefijoRecibidos(cuenta) + clave).apply()
                recibidos.update { it.copy(perfiles = it.perfiles - clave) }
            }
            sincronizarBitacoraRoom(cuenta, clave)
        }
        limpiarFotosBitacoraRecibidas(cuenta)
    }

    override fun recibido(duenoId: String): SnapshotPerfil? = synchronized(this) {
        if (esUsuarioBloqueado(duenoId)) return@synchronized null
        actualizarCuentaRecibidos()
        buscarRecibido(recibidos.value.perfiles, duenoId)
    }

    /** Conserva las miniaturas de bitácora en la cuenta receptora. Una respuesta tardía ya revocada no se escribe. */
    fun guardarMediaPerfilRecibida(cuentaEsperada: String, autor: String, hash: String, bytes: ByteArray): java.io.File? =
        synchronized(this) {
            val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized null
            val actual = buscarRecibido(recibidos.value.perfiles, autor) ?: return@synchronized null
            if (actual.estados.any { it.ts > reloj() - VIGENCIA_BITACORA_MS && hash.equals(it.fotoHash, ignoreCase = true) }) {
                AlmacenMediaPerfil.guardarFotoBitacoraRecibida(cuenta, hash, bytes)?.let {
                    cambiosFotosBitacora.update { it + 1 }
                }
            }
            if (hash.equals(actual.fotoHash, ignoreCase = true) || hash.equals(actual.portadaHash, ignoreCase = true)) {
                AlmacenMediaPerfil.guardarBytesConHash(bytes, hash, esMiniatura = true)
            } else null
        }

    fun tieneFotoBitacoraRecibida(hash: String): Boolean = synchronized(this) {
        val cuenta = cuentaAceptada(cuentaRecibidosActual()) ?: return@synchronized false
        AlmacenMediaPerfil.fotoBitacoraRecibida(cuenta, hash) != null
    }

    fun guardarFotoLanRecibida(cuentaEsperada: String, autor: String, hash: String, bytes: ByteArray): Unit =
        synchronized(this) {
            val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized
            val perfil = buscarRecibido(recibidos.value.perfiles, autor) ?: return@synchronized
            val esAvatar = perfil.avatarLanHash == hash
            val esPortada = perfil.portadaLanHash == hash
            if (!esAvatar && !esPortada &&
                perfil.estados.none { it.ts > reloj() - VIGENCIA_BITACORA_MS && it.fotoLanHash == hash }
            ) return@synchronized
            val archivo = AlmacenMediaPerfil.guardarFotoBitacoraRecibida(cuenta, hash, bytes) ?: return@synchronized
            if (esAvatar || esPortada) {
                guardarRecibido(perfil.copy(
                    foto = if (esAvatar) archivo.absolutePath else perfil.foto,
                    portada = if (esPortada) archivo.absolutePath else perfil.portada
                ), cuenta)
            }
            cambiosFotosBitacora.update { it + 1 }
        }

    override fun publicacionesRecibidas(autor: String, cuentaEsperada: String?): List<PublicacionPerfil> = synchronized(this) {
        val cuenta = cuentaAceptada(cuentaEsperada) ?: return@synchronized emptyList()
        val actual = buscarRecibido(recibidos.value.perfiles, autor) ?: return@synchronized emptyList()
        actual.aPublicaciones(
            reloj(),
            resolverFoto = { hash ->
                AlmacenMediaPerfil.fotoBitacoraRecibida(cuenta, hash)?.absolutePath
                    ?: AlmacenMediaPerfil.obtenerArchivoPorHashExacto(hash)?.absolutePath
            },
            resolverFotoLan = { hash -> AlmacenMediaPerfil.fotoBitacoraRecibida(cuenta, hash)?.absolutePath }
        )
    }

    /**
     * Poda las fotos de bitácora recibidas y devuelve el próximo vencimiento relevante
     * (epoch ms) para que el llamador pueda dormir hasta esa fecha sin sondear.
     */
    fun podarFotosBitacoraRecibidas(): Long? = synchronized(this) {
        val cuenta = cuentaAceptada(cuentaRecibidosActual()) ?: return@synchronized null
        limpiarFotosBitacoraRecibidas(cuenta)
        proximoVencimientoFotosBitacoraRecibidas()
    }

    private fun proximoVencimientoFotosBitacoraRecibidas(): Long? {
        val ahora = reloj()
        val limiteBitacora = ahora - VIGENCIA_BITACORA_MS
        var proximo: Long? = null
        fun considerar(vence: Long) {
            val actual = proximo
            if (vence > ahora && (actual == null || vence < actual)) proximo = vence
        }
        for (perfil in recibidos.value.perfiles.values) {
            if (vencido(perfil)) continue
            val tieneFotosPerfil = !perfil.avatarLanHash.isNullOrBlank() || !perfil.portadaLanHash.isNullOrBlank()
            var tieneFotosEstado = false
            for (estado in perfil.estados) {
                val tieneFoto = !estado.fotoHash.isNullOrBlank() || !estado.fotoLanHash.isNullOrBlank()
                if (!tieneFoto) continue
                if (estado.ts > limiteBitacora) {
                    tieneFotosEstado = true
                    considerar(estado.ts + VIGENCIA_BITACORA_MS)
                }
            }
            if (tieneFotosPerfil || tieneFotosEstado) {
                considerar(perfil.actualizadoEn + VIGENCIA_RECIBIDO_MS)
            }
        }
        return proximo
    }

    private fun limpiarFotosBitacoraRecibidas(cuenta: String) {
        val limite = reloj() - VIGENCIA_BITACORA_MS
        val vigentes = recibidos.value.perfiles.values.asSequence().filterNot(::vencido)
            .flatMap { perfil ->
                sequenceOf(perfil.avatarLanHash, perfil.portadaLanHash) + perfil.estados.asSequence()
                    .filter { it.ts > limite }
                    .flatMap { sequenceOf(it.fotoHash, it.fotoLanHash) }
            }
            .mapNotNull { it?.lowercase() }
            .toSet()
        AlmacenMediaPerfil.limpiarBitacoraRecibida(cuenta, vigentes)
    }

    private fun buscarRecibido(perfiles: Map<String, SnapshotPerfil>, duenoId: String): SnapshotPerfil? {
        if (esUsuarioBloqueado(duenoId)) return null
        perfiles[duenoId]?.takeUnless { vencido(it) || esUsuarioBloqueado(it.usuarioId) }?.let { return it }
        val res = resolverIdentidad ?: return null
        val alias = listOfNotNull(res.ikDe(duenoId), res.usuarioDe(duenoId))
        for (a in alias) {
            perfiles[a]?.takeUnless { vencido(it) || esUsuarioBloqueado(it.usuarioId) }?.let { return it }
        }
        return perfiles.values.firstOrNull {
            !vencido(it) && !esUsuarioBloqueado(it.usuarioId) && res.mismoUsuario(it.usuarioId, duenoId)
        }
    }

    override fun observarRecibido(duenoId: String): Flow<SnapshotPerfil?> = synchronized(this) {
        actualizarCuentaRecibidos()
        val cuenta = recibidos.value.cuenta
        recibidos.map { lote ->
            if (lote.cuenta == cuenta && cuenta == cuentaRecibidosActual()) buscarRecibido(lote.perfiles, duenoId) else null
        }.distinctUntilChanged()
    }

    /** Devuelve los ids de copias recibidas que coinciden con el usuario bloqueado. */
    fun idsRecibidosCoincidentes(esMismoUsuario: (String) -> Boolean): Set<String> = synchronized(this) {
        actualizarCuentaRecibidos()
        val ids = linkedSetOf<String>()
        recibidos.value.perfiles.keys.filterTo(ids, esMismoUsuario)
        val cuenta = recibidos.value.cuenta ?: cuentaRecibidosActual()
        if (cuenta != null && prefs != null) {
            val prefijo = prefijoRecibidos(cuenta)
            prefs.all.keys.asSequence()
                .filter { it.startsWith(PREFIJO_RECIBIDO) || it.startsWith(prefijo) }
                .mapNotNull { prefs.getString(it, null)?.let(::decodificar)?.usuarioId }
                .filter(esMismoUsuario)
                .forEach(ids::add)
        }
        ids
    }

    /** Elimina de la copia recibida todo snapshot que pertenezca a un usuario bloqueado. */
    fun purgarRecibidos(esMismoUsuario: (String) -> Boolean) = synchronized(this) {
        val prefs = prefs ?: return@synchronized
        val cuenta = recibidos.value.cuenta ?: cuentaRecibidosActual() ?: return@synchronized
        val prefijo = prefijoRecibidos(cuenta)
        val claves = prefs.all.keys.filter { clave ->
            clave.startsWith(PREFIJO_RECIBIDO) || clave.startsWith(prefijo)
        }.filter { clave ->
            val snapshot = prefs.getString(clave, null)?.let(::decodificar) ?: return@filter false
            esMismoUsuario(snapshot.usuarioId)
        }
        if (claves.isNotEmpty()) {
            val ed = prefs.edit()
            claves.forEach(ed::remove)
            ed.apply()
        }
        val restantes = recibidos.value.perfiles.filterValues {
            !vencido(it) && !esMismoUsuario(it.usuarioId)
        }
        if (restantes.size != recibidos.value.perfiles.size) {
            recibidos.value = Recibidos(cuenta, restantes)
        }
    }

    fun actualizarRutaMedia(usuarioId: String, hashSha256: String, rutaArchivo: String) = synchronized(this) {
        val actual = recibido(usuarioId) ?: return@synchronized
        var foto = actual.foto
        var portada = actual.portada
        var modificado = false
        if (actual.fotoHash == hashSha256 && actual.avatarLanHash?.let { tieneFotoBitacoraRecibida(it) } != true) {
            foto = rutaArchivo
            modificado = true
        }
        if (actual.portadaHash == hashSha256 && actual.portadaLanHash?.let { tieneFotoBitacoraRecibida(it) } != true) {
            portada = rutaArchivo
            modificado = true
        }
        if (actual.estados.any { it.fotoHash == hashSha256 }) {
            modificado = true
        }
        if (modificado) {
            guardarRecibido(actual.copy(foto = foto, portada = portada))
        }
    }

    /**
     * Actualiza el contenido completo de una obra individual recibida bajo demanda (REQ_OBRA).
     */
    fun actualizarContenidoObraRecibida(duenoId: String, obraId: String, contenido: String) = synchronized(this) {
        val actual = recibido(duenoId) ?: return@synchronized
        val obrasActualizadas = actual.obras.map { o ->
            if (o.id == obraId) o.copy(contenido = contenido, recortada = false) else o
        }
        guardarRecibido(actual.copy(obras = obrasActualizadas))
        peerSectionDao?.let { dao ->
            scope.launch {
                dao.updateContenidoObra(obraId, contenido)
            }
        }
    }

    private fun podar(prefs: SharedPreferences, cuenta: String) {
        val vigentes = recibidos.value.perfiles.values.filterNot(::vencido).sortedByDescending { it.actualizadoEn }
        val conservar = vigentes.take(MAX_RECIBIDOS).map { it.usuarioId }.toSet()
        val sobrantes = recibidos.value.perfiles.keys - conservar
        if (sobrantes.isEmpty()) return
        val prefijo = prefijoRecibidos(cuenta)
        prefs.edit().also { ed -> sobrantes.forEach { ed.remove(prefijo + it) } }.apply()
        recibidos.update { it.copy(perfiles = it.perfiles - sobrantes) }
        limpiarFotosBitacoraRecibidas(cuenta)
    }

    /** Limpia solo snapshots de terceros al cerrar sesión (conserva el perfil propio por cuenta). */
    fun limpiarRecibidos(cuenta: String? = cuentaRecibidosActual()) = synchronized(this) {
        val prefijo = cuenta?.let(::prefijoRecibidos) ?: return@synchronized
        if (prefs != null) {
            val claves = prefs.all.keys.filter { it.startsWith(prefijo) }
            if (claves.isNotEmpty()) {
                val ed = prefs.edit()
                claves.forEach { ed.remove(it) }
                ed.apply()
            }
        }
        if (recibidos.value.cuenta == cuenta) recibidos.value = Recibidos(cuenta, emptyMap())
        AlmacenMediaPerfil.limpiarBitacoraRecibida(cuenta, emptySet())
    }

    fun limpiarTodo() = synchronized(this) {
        prefs?.edit()?.clear()?.commit()
        recibidos.value = Recibidos(cuentaRecibidosActual(), emptyMap())
    }
}

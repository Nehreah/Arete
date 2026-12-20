package com.renea.arete_social

import android.app.ActivityManager
import android.content.Context
import android.bluetooth.BluetoothManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.renea.arete_social.data.crypto.CifradorE2eeAndroid
import com.renea.arete_social.data.mesh.AccesoChatsRestringidos
import com.renea.arete_social.data.mesh.CicloTransportesMesh
import com.renea.arete_social.data.mesh.MessageRouterMesh
import com.renea.arete_social.data.mesh.RepositorioMensajesHibrido
import com.renea.arete_social.data.mesh.sync.CicloSincronizacionComunidades
import com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager
import com.renea.arete_social.data.network.wifi.WifiLanMeshBridge
import com.renea.arete_social.data.proximity.ble.ProximityManagerBle
import com.renea.arete_social.data.proximity.gps.ProximityManagerGps
import com.renea.arete_social.data.proximity.hibrido.ProximityManagerHibrido
import com.renea.arete_social.feature.ubicacion.GestorAutoPausaUbicacion
import com.renea.arete_social.data.community.CommunityFileManager
import com.renea.arete_social.data.community.CommunityJoinRequests
import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.community.RepositorioComunidadesLocalFirst
import com.renea.arete_social.data.event.EventRepositoryLocal
import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.identity.RecoveryManager
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.ModuloLocal
import com.renea.arete_social.data.local.lugares.RepositorioLugaresLocal
import com.renea.arete_social.data.local.salas.RepositorioSalasLocal
import com.renea.arete_social.data.local.regiones.RepositorioRegionesLocal
import com.renea.arete_social.data.local.amistades.RepositorioAmistadesLocal
import com.renea.arete_social.data.local.encuentros.RepositorioEncuentrosLocal
import com.renea.arete_social.data.local.perfil.RepositorioPublicacionesPerfilLocal
import com.renea.arete_social.data.local.moderacion.RepositorioModeracionLocal
import com.renea.arete_social.data.local.mural.GestorMuroComunidades
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.data.identity.GestorResolverIdentidad
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.domain.util.toHex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.renea.arete_social.feature.auth.GestorPerfilEfemero
import com.renea.arete_social.feature.auth.GestorAmistades
import com.renea.arete_social.feature.auth.SincronizacionPerfilBitacora
import com.renea.arete_social.feature.auth.soloPublicacionesVigentes
import com.renea.arete_social.feature.mensajeria.FabricaChat
import com.renea.arete_social.gui.mapa.PantallaSecundaria

/**
 * Composición manual de dependencias — no hay Hilt ni Koin en este proyecto. Se crea UNA sola
 * vez por proceso, desde [AreteApp] (v2). Antes se creaba en MainActivity.onCreate: cada
 * recreación de la Activity (rotación, modo oscuro, cambio de idioma…) construía otro router,
 * otro servidor GATT y otro SQLiteOpenHelper sin cerrar los anteriores. Se pasa hacia abajo por
 * el árbol de composables (AreteNavHost).
 */
class ContenedorApp(private val context: Context) {
    val identityManager = IdentityManager()

    init {
        val abrirPreferenciasPrivadas = com.renea.arete_social.data.local.prefs.MigracionPreferenciasPrivadas::abrir
        GestorPerfilEfemero.configurarPreferencias(abrirPreferenciasPrivadas)
        GestorPerfilEfemero.configurarBloqueo(::esUsuarioBloqueadoActual)
        GestorMuroComunidades.configurarPreferencias(abrirPreferenciasPrivadas)
        GestorMuroComunidades.configurarBloqueo(::esUsuarioBloqueadoActual)
        com.renea.arete_social.feature.auth.GestorAmistades.configurarBloqueo(::esUsuarioBloqueadoActual)
        com.renea.arete_social.feature.personajes.data.RepositorioPersonajesLocal.configurarBloqueo(::esUsuarioBloqueadoActual)
        com.renea.arete_social.feature.tamagotchi.brain.MichiBloqueo.esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        com.renea.arete_social.data.local.media.AlmacenMediaPerfil.inicializar(context.applicationContext)
        val migrarRutaPerfil = com.renea.arete_social.data.local.media.AlmacenMediaPerfil::migrarSiEsDataUrl
        com.renea.arete_social.feature.auth.GestorPerfilDatosTemporales.inicializar(context.applicationContext, migrarRutaPerfil)
        com.renea.arete_social.feature.auth.GestorAmistades.inicializar(context.applicationContext)
        com.renea.arete_social.feature.auth.GestorSesionLocal.inicializar(context.applicationContext, migrarRutaPerfil)
        com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoUsuario()?.let {
            runCatching {
                GestorPerfilEfemero.inicializar(
                    context.applicationContext, it, com.renea.arete_social.data.local.media.AlmacenMediaPerfil
                )
            }.onFailure { android.util.Log.w("ContenedorApp", "No se pudo abrir la bitácora cifrada") }
            identityManager.abrirCuenta(context, it, puedeMigrarLegado = true)
        }
        runCatching {
            GestorMuroComunidades.inicializar(context.applicationContext)
        }.onFailure { android.util.Log.w("ContenedorApp", "No se pudo abrir el muro cifrado") }
    }

    /** True si el dispositivo tiene conectividad real a internet en este momento. */
    fun hayInternet(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    // La identidad del dispositivo no sustituye una sesión activa en los transportes.
    private val usuarioIdConFallback: () -> String? = {
        com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoUsuario()
    }

    private fun abrirCachePrivada(nombre: String) = runCatching {
        com.renea.arete_social.data.local.prefs.MigracionPreferenciasPrivadas.abrir(context, nombre)
    }.onFailure {
        android.util.Log.w("ContenedorApp", "No se pudo abrir la caché cifrada $nombre")
    }.getOrNull()

    val cacheUsuarios = com.renea.arete_social.data.local.perfil.CacheUsuariosLocal(
        abrirCachePrivada("antired_usuarios_cache_prefs"),
        esUsuarioBloqueado = ::esUsuarioBloqueadoActual
    )

    val repositorioUsuarios: com.renea.arete_social.domain.repository.RepositorioUsuarios by lazy {
        com.renea.arete_social.data.local.perfil.RepositorioUsuariosLocal(
            cacheUsuariosLocal = cacheUsuarios,
            peerProfileDao = localDatabase.peerProfileDao(),
            miIdProveedor = usuarioIdConFallback,
            resolverIdentidad = resolverIdentidad,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }

    private val moderacionLocal by lazy {
        RepositorioModeracionLocal(
            context = context.applicationContext,
            miUsuarioIdProveedor = usuarioIdConFallback,
            onUsuarioBloqueado = { usuarioId -> purgarDatosDeUsuarioBloqueado(usuarioId) }
        )
    }

    val reportesComunidad: com.renea.arete_social.data.local.moderacion.RepositorioReportesComunidadLocal by lazy {
        com.renea.arete_social.data.local.moderacion.RepositorioReportesComunidadLocal(context.applicationContext).also {
            it.configurarBloqueo(::esUsuarioBloqueadoActual)
        }
    }

    /** Comprueba si [usuarioId] está bloqueado por la cuenta actual, resolviendo alias ID/IK. */
    private fun esUsuarioBloqueadoActual(usuarioId: String?): Boolean {
        if (usuarioId.isNullOrBlank()) return false
        if (runCatching { resolverIdentidad.esMio(usuarioId) }.getOrDefault(false)) return false
        usuarioIdConFallback()?.let { miId ->
            if (resolverIdentidad.mismoUsuario(miId, usuarioId) || miId.equals(usuarioId, ignoreCase = true)) return false
        }
        val bloqueados = runCatching { moderacionLocal.bloqueosMichiActuales() }.getOrNull() ?: return false
        if (bloqueados.isEmpty()) return false
        return bloqueados.any { bloqueado ->
            bloqueado.equals(usuarioId, ignoreCase = true) ||
                resolverIdentidad.mismoUsuario(bloqueado, usuarioId) ||
                resolverIdentidad.ikDe(bloqueado)?.equals(usuarioId, ignoreCase = true) == true ||
                resolverIdentidad.usuarioDe(bloqueado)?.equals(usuarioId, ignoreCase = true) == true
        }
    }

    /** Borra en todos los almacenes locales los datos asociados a la persona recién bloqueada. */
    private suspend fun purgarDatosDeUsuarioBloqueado(usuarioId: String) {
        if (usuarioId.isBlank()) return
        val esMismoUsuario: (String) -> Boolean = { otro ->
            !otro.isBlank() && (otro.equals(usuarioId, ignoreCase = true) ||
                runCatching { resolverIdentidad.mismoUsuario(usuarioId, otro) }.getOrDefault(false))
        }
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { gestorOutboxLocal.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { cacheUsuarios.eliminarCoincidentes(esMismoUsuario) }
            runCatching { cachePerfil.purgarRecibidos(esMismoUsuario) }
            runCatching { GestorPerfilEfemero.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { GestorMuroComunidades.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { GestorAmistades.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching {
                com.renea.arete_social.feature.tamagotchi.mensajes.GestorHistorialMichi
                    .purgarDatosDeUsuario(context.applicationContext, esMismoUsuario)
            }
            runCatching { (resolverPerfiles as? com.renea.arete_social.data.local.perfil.ResolverPerfilesLocal)?.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { (modulo.salas as? RepositorioSalasLocal)?.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { (modulo.encuentros as? RepositorioEncuentrosLocal)?.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching {
                (cartas as? com.renea.arete_social.data.local.cartas.RepositorioCartasLocalFirst)
                    ?.purgarDatosDeUsuario(esMismoUsuario)
            }
            runCatching {
                (libreria as? com.renea.arete_social.data.local.libreria.RepositorioLibreriaLocalFirst)
                    ?.purgarDatosDeUsuario(esMismoUsuario)
            }
            runCatching { gestorDescubrimientosLocal.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching {
                (repositorioComunidades as? RepositorioComunidadesLocalFirst)?.purgarDatosDeUsuario(esMismoUsuario)
            }
            runCatching {
                (repositorioEventos as? com.renea.arete_social.data.event.RepositorioEventosLocalFirst)
                    ?.purgarDatosDeUsuario(esMismoUsuario)
            }
            runCatching {
                (petRepository as? com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal)
                    ?.purgarDatosDeUsuario(esMismoUsuario)
            }
            runCatching { gestorRegalosMascota.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching { reportesComunidad.purgarDatosDeUsuario(esMismoUsuario) }
            runCatching {
                com.renea.arete_social.feature.personajes.data.RepositorioPersonajesLocal(
                    context.applicationContext
                ).purgarDatosDeUsuario(esMismoUsuario)
            }
        }
    }

    internal fun bloqueosMichiActuales(): Set<String>? = moderacionLocal.bloqueosMichiActuales()

    val modulo by lazy {
        ModuloLocal(
            lugares = RepositorioLugaresLocal(context.applicationContext),
            mensajes = mensajes,
            salas = RepositorioSalasLocal(context.applicationContext, esUsuarioBloqueado = ::esUsuarioBloqueadoActual),
            libreria = libreria,
            amistades = RepositorioAmistadesLocal(),
            encuentros = RepositorioEncuentrosLocal(esUsuarioBloqueado = ::esUsuarioBloqueadoActual, miUsuarioIdProveedor = usuarioIdConFallback),
            publicacionesPerfil = RepositorioPublicacionesPerfilLocal(),
            regiones = RepositorioRegionesLocal(),
            moderacion = moderacionLocal
        )
    }


    /** Ruta por calles entre dos personas en un encuentro; cae a línea recta si no hay red. */
    val calculadorRuta: com.renea.arete_social.domain.ruta.CalculadorRuta =
        com.renea.arete_social.data.network.ruta.CalculadorRutaOsrm()

    val cifradorE2ee: CifradorE2ee = CifradorE2eeAndroid(context.applicationContext)

    val interesesDelPerfil: com.renea.arete_social.domain.repository.InteresesDePerfil =
        com.renea.arete_social.data.local.perfil.GestorInteresesUsuario
    val mediosDelPerfil: com.renea.arete_social.domain.repository.MediosDelPerfil =
        com.renea.arete_social.data.local.media.AlmacenMediaPerfil
    val ajustesDelPerfil: com.renea.arete_social.domain.repository.AjustesDelPerfil =
        com.renea.arete_social.data.local.ajustes.AjustesDelPerfilLocal(context)

    val petRepository: com.renea.arete_social.feature.tamagotchi.data.PetRepository =
        com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal(
            context.applicationContext,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual,
            factorDesgaste = {
                if (com.renea.arete_social.data.local.ajustes.AjustesParche.activado(context.applicationContext)) 1.6 else 1.0
            }
        )

    val gestorOutboxLocal = com.renea.arete_social.data.local.outbox.GestorOutboxLocal(context.applicationContext)
    val gestorIdentidad = com.renea.arete_social.data.crypto.GestorIdentidadEcdsa(context.applicationContext)
    val pinesIdentidad = com.renea.arete_social.data.crypto.PinesIdentidad(context.applicationContext)

    val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad by lazy {
        GestorResolverIdentidad(identityManager, { id -> identityManager.abrirCuenta(context, id) }, usuarioIdConFallback)
    }

    // ─── Subsistema Local-First y P2P (Auditoría Arquitectónica v3) ───
    val featureFlagComunidadesP2p: Boolean = true
    val localDatabase: AppLocalDatabase by lazy { AppLocalDatabase.getInstance(context.applicationContext) }
    val deviceKeyManager = DeviceKeyManager(context = context.applicationContext)
    val signatureManager = SignatureManager()
    val epochKeyManager = EpochKeyManager()
    val communityRepositoryLocal by lazy {
        CommunityRepositoryLocal(
            database = localDatabase,
            signatureManager = signatureManager,
            epochKeyManager = epochKeyManager,
            ikActiva = { usuarioIdConFallback()?.let { resolverIdentidad.miIkHex() } }
        )
    }

    private val accesoChats: AccesoChatsRestringidos by lazy {
        AccesoChatsRestringidos(
            database = { localDatabase },
            comunidades = { communityRepositoryLocal },
            eventos = { gestorEventosBle },
            esMiembro = { id, usuario -> communityMeshSyncManager.esMiembroConAcceso(id, usuario) },
            identidad = resolverIdentidad,
            clavesEpoca = epochKeyManager,
            cuenta = com.renea.arete_social.feature.auth.GestorSesionLocal.usuarioActivo,
            amigos = GestorAmistades.amigosIds
        )
    }
    private val almacenArchivosComunidad = com.renea.arete_social.data.local.media.AlmacenArchivosComunidad(context)
    val repositorioComunidades by lazy {
        RepositorioComunidadesLocalFirst(
            localRepo = communityRepositoryLocal,
            remoteRepo = null,
            identityManager = identityManager,
            deviceKeyManager = deviceKeyManager,
            featureFlagP2p = featureFlagComunidadesP2p,
            syncManagerProveedor = { communityMeshSyncManager },
            deviceIdProvider = { identityManager.getOrLoadDeviceId(context) },
            almacenMedia = com.renea.arete_social.data.local.media.AlmacenMediaPerfil,
            context = context.applicationContext,
            gestorArchivosLanProveedor = { gestorArchivosLan },
            resolverIdentidad = resolverIdentidad,
            cambiosCuenta = com.renea.arete_social.feature.auth.GestorSesionLocal.usuarioActivo.map { Unit },
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual,
            almacenArchivos = almacenArchivosComunidad
        )
    }

    val eventRepositoryLocal by lazy { EventRepositoryLocal(localDatabase, identityManager) }
    val repositorioEventos: com.renea.arete_social.domain.repository.RepositorioEventos by lazy {
        com.renea.arete_social.data.event.RepositorioEventosLocalFirst(
            localRepo = eventRepositoryLocal,
            database = localDatabase,
            remoteRepo = null,
            gestorEventosBleProveedor = { gestorEventosBle },
            resolverIdentidad = resolverIdentidad,
            almacenMedia = com.renea.arete_social.data.local.media.AlmacenMediaPerfil,
            repositorioUsuarios = repositorioUsuarios,
            miUsuarioId = usuarioIdConFallback,
            puedeVerEvento = { evento, usuario -> gestorEventosBle.puedeAcceder(evento, usuario) },
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }
    val communityFileManager = CommunityFileManager(epochKeyManager)
    val recoveryManager = RecoveryManager(identityManager)
    val communityJoinRequests = CommunityJoinRequests(epochKeyManager)
    val silencioDeComunidad: com.renea.arete_social.domain.repository.SilencioDeComunidad =
        object : com.renea.arete_social.domain.repository.SilencioDeComunidad {
            override fun estaSilenciada(comunidadId: String): Boolean =
                com.renea.arete_social.data.local.ajustes.AjustesNotificacionesComunidad.estaSilenciada(context, comunidadId)

            override fun alternar(comunidadId: String): Boolean =
                com.renea.arete_social.data.local.ajustes.AjustesNotificacionesComunidad.alternarSilenciado(context, comunidadId)
        }

    val sincronizacionComunidades: com.renea.arete_social.domain.repository.SincronizacionComunidades
        get() = communityMeshSyncManager

    val repositorioMurales: com.renea.arete_social.domain.repository.RepositorioMurales by lazy {
        com.renea.arete_social.data.local.mural.RepositorioMuralesLocal(
            context.applicationContext, repositorioComunidades, resolverIdentidad::usuarioDe,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }

    fun guardarAvatarDeBienvenida(bytes: ByteArray): String =
        com.renea.arete_social.data.local.media.AlmacenMediaPerfil
            .guardarImagen(bytes, esAvatar = true, extension = "jpg").rutaMiniatura


    private val routerMesh = MessageRouterMesh(
        usuarioIdProveedor = usuarioIdConFallback,
        gestorIdentidad    = gestorIdentidad,
        pinesIdentidad     = pinesIdentidad,
        resolverClaveRemota = null,
        e2eePubProveedor   = { usuarioIdConFallback()?.let { cifradorE2ee.obtenerClavePublicaPropia(it) } },
        gestorOutboxLocal  = gestorOutboxLocal,
        resolverIdentidad  = resolverIdentidad,
        cifradorE2ee       = cifradorE2ee,
        puedeAnunciarIdentidad = {
            com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaVisibilidad() !=
                com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
        },
        chatGrupalRestringido = accesoChats::esRestringido
    ).also { router ->
        router.recibirComunidadRelay = { communityMeshSyncManager.procesarComunidadRelay(it) }
    }
    val messageRouter: MessageRouter = routerMesh
    internal val canalMichiPrivado: com.renea.arete_social.domain.mesh.CanalMichiPrivado = routerMesh

    internal fun canalesLocalesAutenticados(usuarioId: String): Set<String> =
        (messageRouter as MessageRouterMesh).canalesLocalesAutenticados(usuarioId)

    internal suspend fun puedeEncontrarseCon(miId: String, otroId: String): Boolean =
        usuarioIdConFallback() == miId && GestorAmistades.esAmigo(otroId) &&
            modulo.moderacion.obtenerUsuariosBloqueados().none { resolverIdentidad.mismoUsuario(it, otroId) }

    internal suspend fun recuperarEnlaceEncuentro(miId: String, otroId: String): Boolean =
        withTimeoutOrNull(6_000L) {
            if (canalesLocalesAutenticados(otroId).isEmpty()) {
                gattMensajeria?.forzarConexionConPeer(otroId)
                while (usuarioIdConFallback() == miId && canalesLocalesAutenticados(otroId).isEmpty()) {
                    delay(250L)
                }
            }
            usuarioIdConFallback() == miId
        } == true


    /** Gestor de sincronización P2P de comunidades sobre red mallada. */
    val communityMeshSyncManager: CommunityMeshSyncManager by lazy {
        CommunityMeshSyncManager(
            database                 = localDatabase,
            messageRouter            = messageRouter,
            miUsuarioIdProveedor     = usuarioIdConFallback,
            communityRepositoryLocal = communityRepositoryLocal,
            resolverIdentidad        = resolverIdentidad,
            signatureManager         = signatureManager,
            clavesEpoca              = epochKeyManager,
            identidadMuro            = identityManager,
            deviceKeyManager         = deviceKeyManager,
            deviceIdProvider         = { identityManager.getOrLoadDeviceId(context) },
            context                  = context.applicationContext,
            reportes                 = reportesComunidad
        )
    }

    // ─── Perfil en texto por Bluetooth: público a cualquiera, privado solo a amistades (sin internet; sin fotos ni PDF) ───
    val cachePerfil = com.renea.arete_social.data.local.perfil.CachePerfilLocal(
        abrirCachePrivada("antired_perfil_ble_cache"),
        // Proveedor de intereses/gustos para la sección GUSTOS del manifiesto v2
        interesesProveedor = {
            com.renea.arete_social.data.local.perfil.GestorInteresesUsuario.intereses.value
        },
        // Proveedor de cartas para la sección CARTAS (vacío por defecto; opt-in futuro)
        cartasEnviadasProveedor = null,
        peerSectionDao = localDatabase.peerSectionDao(),
        resolverIdentidad = resolverIdentidad,
        publicacionesLegadas = { miId ->
            com.renea.arete_social.feature.auth.GestorPerfilEfemero.leerPublicacionesPropiasPersistidas(context, miId)
        },
        cuentaRecibidosProveedor = usuarioIdConFallback,
        publicacionesLocalesActuales = GestorPerfilEfemero::publicacionesDeCuentaActiva
    ).also { c ->
        usuarioIdConFallback()?.let { miId ->
            val u = cacheUsuarios.obtener(miId)
            val nombre = u?.nombre ?: com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre()
            val desc = u?.descripcion ?: ""
            val foto = u?.foto ?: com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaFoto()
            val portada = u?.portada ?: com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaPortada()
            c.asegurarMiSnapshotInicializado(
                miId = miId,
                nombre = nombre,
                descripcion = desc,
                foto = foto,
                portada = portada,
                privado = u?.perfilPrivado ?: !cacheUsuarios.disponible
            )
        }
    }

    val gestorSnapshotLocal = com.renea.arete_social.data.local.perfil.GestorSnapshotLocal(
        cachePerfilLocal = cachePerfil,
        miIdProveedor = usuarioIdConFallback
    )

    val resolverPerfiles: com.renea.arete_social.domain.repository.ResolverPerfiles by lazy {
        com.renea.arete_social.data.local.perfil.ResolverPerfilesLocal(
            peerProfileDao = localDatabase.peerProfileDao(),
            cacheUsuariosLocal = cacheUsuarios,
            cachePerfilLocal = cachePerfil,
            peerSectionDao = localDatabase.peerSectionDao(),
            esMediaPropiaEnUso = { ruta ->
                val miSnap = usuarioIdConFallback()?.let(cachePerfil::miSnapshot)
                ruta == miSnap?.foto || ruta == miSnap?.portada
            },
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }

    private val scopeApp = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val receptorInvitacionesMichi =
        com.renea.arete_social.feature.juegos.mesh.NotificacionesInvitacionesMichi(context.applicationContext).let { avisos ->
            com.renea.arete_social.feature.juegos.mesh.ReceptorInvitacionesMichi(
                router = messageRouter,
                lectores = lectoresInvitacionesMichi,
                scope = scopeApp,
                bloqueado = { id ->
                    modulo.moderacion.obtenerUsuariosBloqueados().any { resolverIdentidad.mismoUsuario(it, id) }
                },
                relojMonotono = android.os.SystemClock::elapsedRealtime,
                avisar = avisos::aplicar,
                retirarTodos = avisos::retirarTodas
            )
        }

    internal suspend fun consultarInvitacionMichi(
        id: String,
        cuentaId: String
    ): com.renea.arete_social.feature.juegos.mesh.InvitacionMichiVigente? {
        val invitacion = receptorInvitacionesMichi.consultar(id, cuentaId) ?: return null
        val remitente = invitacion.paquete.remitenteId
        if (modulo.moderacion.obtenerUsuariosBloqueados().any { resolverIdentidad.mismoUsuario(it, remitente) }) return null
        if (usuarioIdConFallback() != cuentaId) return null
        return receptorInvitacionesMichi.consultar(id, cuentaId)
    }

    init {
        com.renea.arete_social.feature.auth.GestorAmistades.onAmigoEliminado = { exAmigoId ->
            scopeApp.launch { resolverPerfiles.revocarAccesoPerfil(exAmigoId) }
        }
    }

    private fun perfilPropioVisiblePara(solicitante: String): com.renea.arete_social.domain.model.SnapshotPerfil? {
        val miId = usuarioIdConFallback() ?: return null
        val perfil = cachePerfil.miSnapshot(miId) ?: return null
        val amigo = GestorAmistades.esAmigo(solicitante) ||
            resolverIdentidad.usuarioDe(solicitante)?.let(GestorAmistades::esAmigo) == true ||
            resolverIdentidad.ikDe(solicitante)?.let(GestorAmistades::esAmigo) == true
        return perfil.takeIf { !it.privado || amigo }
    }

    val gestorPerfilMediaBle = com.renea.arete_social.data.mesh.GestorPerfilMediaBle(
        router = messageRouter,
        resolverPerfiles = resolverPerfiles,
        miIdProveedor = usuarioIdConFallback,
        puedeServirMedio = medio@{ hash, solicitante ->
            val perfil = perfilPropioVisiblePara(solicitante) ?: return@medio false
            hash.equals(perfil.fotoHash, ignoreCase = true) || hash.equals(perfil.portadaHash, ignoreCase = true) ||
                perfil.estados.any { hash.equals(it.fotoHash, ignoreCase = true) }
        },
        mismoUsuario = resolverIdentidad::mismoUsuario,
        guardarMedioRecibido = cachePerfil::guardarMediaPerfilRecibida,
        podarMediosRecibidos = cachePerfil::podarFotosBitacoraRecibidas,
        observarCambiosMediosRecibidos = cachePerfil.observarCambiosFotosBitacora(),
        puedeServirFotoLan = { hash, solicitante ->
            perfilPropioVisiblePara(solicitante)?.let { perfil ->
                perfil.avatarLanHash == hash || perfil.portadaLanHash == hash ||
                    perfil.estados.any { it.fotoLanHash == hash }
            } == true
        },
        guardarFotoLan = { cuenta, autor, hash, bytes ->
            cachePerfil.guardarFotoLanRecibida(cuenta, autor, hash, bytes)
            if (usuarioIdConFallback() == cuenta) {
                cachePerfil.recibido(autor)?.takeIf { it.avatarLanHash == hash || it.portadaLanHash == hash }
                    ?.let { resolverPerfiles.registrarPerfilRecibido(it) }
            }
        },
        leerOriginalLan = { cuenta, hash ->
            val perfil = cachePerfil.miSnapshot(cuenta)
            val almacen = com.renea.arete_social.data.local.media.AlmacenMediaPerfil
            val bytes = when {
                perfil?.avatarLanHash == hash -> almacen.leerOriginalPerfilLan(perfil.foto, "avatar_")
                perfil?.portadaLanHash == hash -> almacen.leerOriginalPerfilLan(perfil.portada, "portada_")
                else -> almacen.leerFotoBitacoraLan(cuenta, hash)
            }
            bytes?.takeIf { almacen.calcularHashSha256(it) == hash }
        }
    ).also { it.iniciar() }

    val gestorPerfilBle = com.renea.arete_social.data.mesh.GestorPerfilBle(
        router = messageRouter,
        cache = cachePerfil,
        miIdProveedor = usuarioIdConFallback,
        esAmigo = { id -> com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(id) },
        resolverIdentidad = resolverIdentidad,
        onPerfilRecibido = { snapshot ->
            resolverPerfiles.registrarPerfilRecibido(snapshot)
            for (hash in listOfNotNull(snapshot.avatarLanHash, snapshot.portadaLanHash)) {
                if (!cachePerfil.tieneFotoBitacoraRecibida(hash)) {
                    gestorPerfilMediaBle.solicitarFotoLan(snapshot.usuarioId, hash)
                }
            }
            snapshot.fotoHash?.let { hash ->
                gestorPerfilMediaBle.solicitarMedia(snapshot.usuarioId, hash)
            }
            snapshot.portadaHash?.let { hash ->
                gestorPerfilMediaBle.solicitarMedia(snapshot.usuarioId, hash)
            }
            snapshot.estados.forEach { estado ->
                estado.fotoLanHash?.let { hash ->
                    if (!cachePerfil.tieneFotoBitacoraRecibida(hash)) {
                        gestorPerfilMediaBle.solicitarFotoLan(snapshot.usuarioId, hash)
                    }
                }
                estado.fotoHash?.let { hash ->
                    if (!cachePerfil.tieneFotoBitacoraRecibida(hash)) {
                        gestorPerfilMediaBle.solicitarMedia(snapshot.usuarioId, hash)
                    }
                }
            }
        }
    ).also { it.iniciar() }

    val sincronizadorCercanos = com.renea.arete_social.data.mesh.SincronizadorCercanos(
        gestorPerfilBle = gestorPerfilBle,
        resolverPerfiles = resolverPerfiles,
        miIdProveedor = usuarioIdConFallback,
        esAmigo = { id -> com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(id) }
    ).also { it.iniciar() }

    val gestorEventosBle = com.renea.arete_social.data.mesh.GestorEventosBle(
        database = localDatabase,
        router = messageRouter,
        miIdProveedor = usuarioIdConFallback,
        esAmigo = { id -> com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(id) },
        resolverIdentidad = resolverIdentidad,
        signEventoEstado = { eventId, organizerIkHex, version, isCancelled, dateTimeMs, title ->
            eventRepositoryLocal.firmarEstadoEvento(eventId, organizerIkHex, version, isCancelled, dateTimeMs, title)
        },
        esMiembroComunidad = communityMeshSyncManager::esMiembroConAcceso,
        firmarEventoCompleto = { datos -> identityManager.signWithIk(datos).toHex() },
        verificarEventoCompleto = { ik, datos, firma ->
            runCatching { identityManager.verifyWithPublicKey(ik.hexToByteArray(), datos, firma.hexToByteArray()) }.getOrDefault(false)
        },
        reportes = reportesComunidad,
        usuariosLocales = routerMesh::usuariosConectadosLocalmente
    ).also { gestor ->
        gestor.iniciar()
        // Conectar la señal mesh → señal reactiva del repositorio → refresco de UI.
        // Sin esto, los eventos recibidos vía P2P se guardaban en Room pero MapaViewModel
        // y ComunidadDetalleViewModel no se enteraban hasta que el GPS emitía un nuevo punto.
        gestor.onEventoActualizado = { repositorioEventos.notificarActualizado() }
    }

    val gestorArchivosLan = com.renea.arete_social.data.network.wifi.GestorArchivosLan(
        context = context.applicationContext,
        router = messageRouter,
        miIdProveedor = usuarioIdConFallback,
        esMiembroComunidad = communityMeshSyncManager::esMiembroConAcceso,
        verificarDescriptor = com.renea.arete_social.data.community.DescriptorArchivoComunitario(identityManager)::verificar,
        paresLanProveedor = ::paresArchivosLan,
        almacenArchivos = almacenArchivosComunidad
    ).also {
        com.renea.arete_social.feature.auth.GestorAmistades.configurarResolver(resolverIdentidad)
        it.iniciar()
    }

    val gestorMediaChatLan: ChatMediaLan? = if (FeatureFlags.CHAT_FOTOS || FeatureFlags.CHAT_VIDEO_LAN) {
        crearGestorMediaChatLan()
    } else {
        null
    }

    private fun crearGestorMediaChatLan() = com.renea.arete_social.data.network.wifi.GestorMediaChatLan(
        context = context.applicationContext,
        router = messageRouter,
        miIdProveedor = usuarioIdConFallback,
        mismoUsuario = { a, b -> resolverIdentidad.mismoUsuario(a, b) },
        estaBloqueado = ::esUsuarioBloqueadoActual,
        esParticipanteChat = { chatId, uid ->
            val miId = usuarioIdConFallback() ?: return@GestorMediaChatLan false
            val dmDest = runCatching { mensajes.obtenerDestinatarioChatDirecto(chatId, miId) }.getOrNull()
            if (dmDest != null) {
                resolverIdentidad.mismoUsuario(uid, dmDest)
            } else {
                val com = runCatching { repositorioComunidades.listarComunidades().firstOrNull { it.chatId == chatId } }.getOrNull()
                com != null && communityMeshSyncManager.esMiembroConAcceso(com.id, uid)
            }
        },
        paresLanProveedor = ::paresArchivosLan
    ).also {
        it.iniciar()
    }

    private fun paresArchivosLan(): List<String> = wifiLanMesh.dispositivos.value.mapNotNull { it.usuarioId }

    val gestorVisitasMesh = com.renea.arete_social.feature.personajes.logic.GestorVisitasMesh(
        router = messageRouter,
        repositorioCasa = com.renea.arete_social.feature.personajes.data.RepositorioCasaLocal(context.applicationContext),
        repositorioPersonajes = com.renea.arete_social.feature.personajes.data.RepositorioPersonajesLocal(context.applicationContext),
        gestorIdentidad = gestorIdentidad,
        miIdProveedor = usuarioIdConFallback,
        miPetProveedor = {
            usuarioIdConFallback()?.let { uid ->
                (petRepository as? com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal)?.obtenerMascotaActual(uid)
            }
        },
        esAmigo = { id -> com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(id) },
        estaBloqueado = ::esUsuarioBloqueadoActual,
        esInvisible = {
            com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaVisibilidad() ==
                com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
        }
    ).also { it.iniciar() }


    val cartas: com.renea.arete_social.domain.repository.RepositorioCartas by lazy {
        com.renea.arete_social.data.local.cartas.RepositorioCartasLocalFirst(
            context = context,
            messageRouter = messageRouter,
            remoteRepo = null,
            miIdProveedor = usuarioIdConFallback,
            resolverIdentidad = resolverIdentidad,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }

    val libreria: com.renea.arete_social.domain.repository.RepositorioLibreria by lazy {
        com.renea.arete_social.data.local.libreria.RepositorioLibreriaLocalFirst(
            context = context,
            cachePerfil = cachePerfil,
            remoteRepo = null,
            resolverIdentidad = resolverIdentidad,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )
    }

    private val mensajesHibrido = RepositorioMensajesHibrido(
        messageRouter          = messageRouter,
        miUsuarioIdProveedor   = usuarioIdConFallback,
        gestorOutboxLocal      = gestorOutboxLocal,
        cifradorE2ee           = cifradorE2ee,
        pinesIdentidad         = pinesIdentidad,
        resolverIdentidad      = resolverIdentidad,
        gestorIdentidad        = gestorIdentidad,
        estaBloqueado          = ::esUsuarioBloqueadoActual,
        chatGrupalRestringido      = accesoChats::esRestringido,
        puedeEnChatRestringido     = accesoChats::permite,
        audienciaChatRestringido   = accesoChats::audiencia,
        cifrarGrupoRestringido     = accesoChats::cifrar,
        descifrarGrupoRestringido  = accesoChats::descifrar,
        requiereCifradoEpocaGrupo  = accesoChats::requiereClaveDeEpoca,
        cambiosAccesoChat         = accesoChats::observarCambios
    )

    val mensajes: RepositorioMensajes = mensajesHibrido
    internal val fabricaChat by lazy {
        FabricaChat(
            mensajes = mensajes,
            usuarios = repositorioUsuarios,
            cifrador = cifradorE2ee,
            router = messageRouter,
            perfiles = resolverPerfiles,
            identidad = resolverIdentidad,
            moderacion = modulo.moderacion
        )
    }
    private val cicloSincronizacionComunidades = CicloSincronizacionComunidades(
        scopeApp, messageRouter, { communityMeshSyncManager }, communityRepositoryLocal
    )

    /**
     * Al recuperar conectividad (o al arrancar con ella) se republica la Outbox pendiente por la red.
     */
    init {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        scopeApp.launch { mensajesHibrido.drenarOutbox() }
                    }
                }
            })
        }

        cicloSincronizacionComunidades.iniciarObservacion()
    }

    // ─── Wi-Fi LAN: NSD/mDNS + TCP integrado en el mismo MessageRouter ───
    // Se mantiene independiente de BLE: un fallo de un transporte no debe tumbar el otro.
    val wifiLanMesh = WifiLanMeshBridge(
        context = context.applicationContext,
        peerIdProvider = usuarioIdConFallback,
        router = messageRouter,
        onState = { android.util.Log.i("AntiRedNetwork", it) },
        firmarHandshake = { datos -> gestorIdentidad.firmar(datos.toString(Charsets.UTF_8)) ?: "" },
        miClavePublica = { gestorIdentidad.obtenerClavePublicaBase64() ?: "" },
        verificarFirma = { datos, firma, clave -> gestorIdentidad.verificarFirma(datos.toString(Charsets.UTF_8), firma, clave) },
        validarClavePeer = { id, clave -> pinesIdentidad.obtener(id)?.let { it == clave } },
        puedeAnunciar = {
            com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaVisibilidad() !=
                com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
        },
        visibilidadFlujo = com.renea.arete_social.feature.auth.GestorSesionLocal.visibilidad
    )

    // ─── Internet Mesh: Puente sobre Wi-Fi y Datos Móviles (Amigos, Gacetas y Radar 2 km) ───
    val internetMesh = com.renea.arete_social.data.network.internet.InternetMeshBridge(
        context = context.applicationContext,
        peerIdProvider = usuarioIdConFallback,
        router = messageRouter,
        esAmigo = { id -> com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(id) },
        onState = { android.util.Log.i("AntiRedInternet", it) },
        firmarHandshake = { datos -> gestorIdentidad.firmar(datos.toString(Charsets.UTF_8)) ?: "" },
        verificarFirma = { datos, firma, clave -> gestorIdentidad.verificarFirma(datos.toString(Charsets.UTF_8), firma, clave) },
        aliasesProveedor = {
            listOfNotNull(
                usuarioIdConFallback(),
                resolverIdentidad.miIkHex(),
                com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoUsuario()
            ).distinct()
        },
        cifradorE2ee = cifradorE2ee,
        epochKeyManager = epochKeyManager,
        comunidadesActivasProveedor = { communityRepositoryLocal.getActiveCommunityIds() },
        onCompatibilidadAlerta = { titulo, subtitulo ->
            gestorLlamadas.mostrarNotificacion(
                com.renea.arete_social.domain.model.NotificacionTactica(
                    tipo = com.renea.arete_social.domain.model.TipoNotificacionTactica.AVISO_ACTUALIZACION,
                    titulo = titulo,
                    subtitulo = subtitulo,
                    remitenteId = "sistema-relay",
                    remitenteNombre = "Aréte Relay",
                    claveDedupe = "compat:$titulo"
                )
            )
        }
    )

    private val ultimoDescubrimientoPorPar = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val ultimoNombreDescubiertoPorPar = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val detectorGps = ProximityManagerGps(context.applicationContext, repositorioUsuarios, usuarioIdProveedor = usuarioIdConFallback)

    fun actualizarPermisoUbicacion() = detectorGps.actualizarPermiso()
    private val detectorBle = ProximityManagerBle(
        context = context.applicationContext,
        usuarioIdProveedor = usuarioIdConFallback,
        nombreProveedor = { com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre() },
        visibilidadProveedor = { com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaVisibilidad() },
        visibilidadFlujo = com.renea.arete_social.feature.auth.GestorSesionLocal.visibilidad,
        usuarioIdFlujo = com.renea.arete_social.feature.auth.GestorSesionLocal.usuarioActivo,
        onDispositivoDetectado = { id, nombre ->
            val ahora = System.currentTimeMillis()
            val ultimo = ultimoDescubrimientoPorPar[id] ?: 0L
            val dispararSync = (ahora - ultimo >= 45_000L)
            val nombreNuevo = nombre?.takeIf { it.isNotBlank() && ultimoNombreDescubiertoPorPar[id] != it }
            if (dispararSync) {
                ultimoDescubrimientoPorPar[id] = ahora
            }
            if (nombreNuevo != null) {
                ultimoNombreDescubiertoPorPar[id] = nombreNuevo
            }
            if (dispararSync || nombreNuevo != null) {
                scopeApp.launch {
                    resolverPerfiles.registrarParDescubierto(id, nombre)
                    if (dispararSync) {
                        sincronizadorCercanos.onParDetectado(id)
                        gestorEventosBle.emitirResumenEventos(destinatarioDirecto = id)
                    }
                }
            }
        },
        resolverNombreProveedor = { id ->
            cacheUsuarios.obtener(id)?.nombre ?: cachePerfil.recibido(id)?.nombre
        }
    )

    val detectorProximidad =
        ProximityManagerHibrido(detectorGps, detectorBle, wifiLanMesh.dispositivos)

    /** Descubrimiento directo por Bluetooth BLE (independiente del GPS). */
    val flujoBleDispositivos: kotlinx.coroutines.flow.Flow<List<com.renea.arete_social.domain.model.Dispositivo>>
        get() = detectorBle.descubrir()

    /** Descubrimiento directo por Wi‑Fi LAN (NSD/TCP). */
    val flujoWifiDispositivos: kotlinx.coroutines.flow.StateFlow<List<com.renea.arete_social.domain.model.Dispositivo>>
        get() = wifiLanMesh.dispositivos

    /** Resuelve el nombre conocido de un par desde la caché local o su perfil recibido. */
    fun nombreConocidoDe(usuarioId: String): String? =
        cacheUsuarios.obtener(usuarioId)?.nombre ?: cachePerfil.recibido(usuarioId)?.nombre

    /** Gestiona la auto-pausa de ubicación tras inactividad en segundo plano. */
    val gestorAutoPausaUbicacion = GestorAutoPausaUbicacion(
        context = context.applicationContext,
        scope = scopeApp,
        proveedorMinutos = { ajustesDelPerfil.minutosInactividad },
        onPausarUbicacion = {
            // Al pausarse, borramos la posición en el repositorio local para no dejar un punto fantasma
            val uid = usuarioIdConFallback() ?: return@GestorAutoPausaUbicacion
            runCatching {
                repositorioUsuarios.actualizarUbicacion(
                    uid,
                    com.renea.arete_social.domain.model.Ubicacion(
                        latitud = 0.0, longitud = 0.0, timestamp = 0L
                    )
                )
            }
        },
        onReanudarUbicacion = null // La reanudación la gestiona MapaViewModel al colectar el GPS
    )

    // ─── Mensajería BLE GATT (sin WiFi, sin pairing) ─────────────────────────
    // RFCOMM (Bluetooth Clásico) requería que los dispositivos fueran descubiertos
    // primero por el stack Clásico (SDP lookup), pero nosotros los descubrimos por BLE,
    val solicitudNavegacionSecundaria = MutableSharedFlow<PantallaSecundaria>(extraBufferCapacity = 5)

    // que es una pila distinta. GATT usa directamente las MACs del escaneo BLE y no
    // necesita pairing previo. Soluciona definitivamente los mensajes que no llegaban.
    private val bluetoothAdapter = runCatching {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }.getOrNull()

    private fun puedeCompartirEstadoPublico(): Boolean =
        com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimaVisibilidad() !=
            com.renea.arete_social.domain.model.Visibilidad.INVISIBLE

    val gattMensajeria: com.renea.arete_social.data.mesh.GattMensajeriaManager? =
        bluetoothAdapter?.let { adapter ->
            com.renea.arete_social.data.mesh.GattMensajeriaManager(
                context = context.applicationContext,
                bluetoothAdapter = adapter,
                detectorProximidad = detectorBle,
                messageRouter = messageRouter,
                estadoPublicoProveedor = { com.renea.arete_social.data.local.ajustes.AjustesParche.estadoPublico(context) },
                diagnosticoConexion = BuildConfig.DEBUG,
                puedeCompartirEstadoPublico = ::puedeCompartirEstadoPublico,
                onEstadoPeerRecibido = { autor, estado ->
                    gestorLlamadas.recibirEstadoMascotaAutenticado(autor, estado)
                },
                usuarioIdProveedor = usuarioIdConFallback,
                dispositivoBtProveedor = { mac -> detectorBle.obtenerBluetoothDevice(mac) },
                onPresenciaVerificada = detectorBle::registrarPresenciaVerificada,
                permiteConexionSaliente = detectorBle::permiteConexion,
                onPeerConectado = { targetUid, _ ->
                    if (targetUid != null && targetUid.isNotBlank()) {
                        sincronizadorCercanos.onParDetectado(targetUid)
                        // Si hay una solicitud de amistad enviada hacia este par que aún no tenga ACK (no entregada),
                        // reintentar el envío inmediatamente ahora que hay conexión física GATT establecida.
                        if (com.renea.arete_social.feature.auth.GestorAmistades.tieneSolicitudEnviada(targetUid) &&
                            !com.renea.arete_social.feature.auth.GestorAmistades.estaSolicitudEntregada(targetUid)) {
                            val miPerfil = cachePerfil.miSnapshot(usuarioIdConFallback() ?: "")
                            val miNombre = miPerfil?.nombre ?: com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre() ?: "Usuario"
                            val miFoto = miPerfil?.foto ?: ""
                            gestorLlamadas.enviarSolicitudAmistad(targetUid, miNombre, miFoto)
                        }
                    }
                }
            ).also { gatt ->
                gatt.onModoTiempoRealCambiado = { activo ->
                    gestorPerfilMediaBle.configurarModoTiempoReal(activo)
                }
            }
        }
    // ─────────────────────────────────────────────────────────────────────────

    private val cicloTransportesMesh = CicloTransportesMesh(
        context, scopeApp, detectorBle, gattMensajeria, detectorProximidad, wifiLanMesh, internetMesh
    )
    private val sincronizacionPerfilBitacora = SincronizacionPerfilBitacora(
        scope = scopeApp,
        cuentaActual = usuarioIdConFallback,
        publicacionesVigentes = GestorPerfilEfemero.publicaciones.soloPublicacionesVigentes(),
        leerPublicaciones = GestorPerfilEfemero::publicacionesDeCuentaActiva,
        depurarVencidas = GestorPerfilEfemero::depurarVencidas,
        actualizarCopia = cachePerfil::actualizarMisEstados,
        anunciarPerfil = gestorPerfilBle::emitirPerfilActualizado
    )

    /** Prepara la cuenta y arranca los transportes disponibles. */
    fun iniciarMesh(iniciarServicio: Boolean = true) {
        // S-01: Cargar la identidad criptográfica del usuario actual antes de anunciar nada en mesh.
        val actualUid = usuarioIdConFallback() ?: return
        cachePerfil.actualizarCuentaRecibidos()
        runCatching {
            GestorPerfilEfemero.inicializar(
                context.applicationContext, actualUid, com.renea.arete_social.data.local.media.AlmacenMediaPerfil
            )
        }.onFailure { android.util.Log.w("ContenedorApp", "No se pudo abrir la bitácora cifrada") }
        sincronizacionPerfilBitacora.iniciar(actualUid)
        identityManager.abrirCuenta(context, actualUid)
        gestorIdentidad.cambiarUsuario(actualUid)
        com.renea.arete_social.data.local.perfil.GestorInteresesUsuario.establecerUsuario(actualUid)
        com.renea.arete_social.feature.auth.GestorAmistades.inicializar(context.applicationContext, actualUid)
        cicloSincronizacionComunidades.cargarClavesDeSesion()
        gestorAutoPausaUbicacion.iniciar()
        gestorPerfilBle.iniciar()
        gestorPerfilMediaBle.iniciar()
        sincronizadorCercanos.iniciar()
        gestorEventosBle.iniciar()
        gestorArchivosLan.iniciar()
        gestorVisitasMesh.iniciar()
        receptorInvitacionesMichi.iniciar(actualUid)

        cicloTransportesMesh.iniciar(iniciarServicio)
    }

    /**
     * Cierre de sesión: deja de anunciarse y de escuchar como el usuario anterior y olvida el
     * estado en memoria. Sin esto el dispositivo seguía siendo un nodo Mesh con la identidad del
     * usuario que ya cerró sesión.
     */
    fun detenerMesh() {
        sincronizacionPerfilBitacora.detener()
        com.renea.arete_social.feature.auth.GestorPerfilEfemero.limpiar()
        cicloTransportesMesh.cancelarDescubrimiento()
        gestorAutoPausaUbicacion.detener()
        gestorPerfilBle.detener()
        gestorPerfilMediaBle.detener()
        sincronizadorCercanos.detener()
        gestorEventosBle.detener()
        gestorArchivosLan.detener()
        gestorVisitasMesh.detener()
        receptorInvitacionesMichi.detener()
        com.renea.arete_social.feature.auth.GestorAmistades.limpiar()
        // Lo descubierto y los súper poderes son de la persona que cierra sesión.
        servicioVisionRegional.detener()
        servicioModoSuper.detener()
        gestorPasesBle.reiniciar()
        scopeApp.launch { runCatching { servicioDescubrimiento.limpiar() } }
        cicloTransportesMesh.detenerBle()
        detectorProximidad.limpiarEstadosMichi()
        ultimoDescubrimientoPorPar.clear()
        ultimoNombreDescubiertoPorPar.clear()
        cicloTransportesMesh.detenerRed()
        messageRouter.reiniciar()
        mensajesHibrido.reiniciarSesion()
        com.renea.arete_social.data.local.perfil.GestorInteresesUsuario.limpiarSesion()
        // El resolver toma la cuenta saliente antes de su primera operación suspendida.
        scopeApp.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            runCatching { resolverPerfiles.limpiarAlCerrarSesion() }
        }
        // S-01: Descargar claves de identidad mesh y épocas de memoria para que no persistan entre cuentas.
        cicloSincronizacionComunidades.limpiarClavesDeSesion()
        identityManager.liberarCuenta()
        gestorIdentidad.limpiarIdentidad()
        // S-05: Colgar llamada activa y limpiar estado de audio/sesión de llamadas.
        gestorLlamadas.limpiarSesion()
        // S-06: Limpiar ajustes de parche efímeros (compartidos entre usuarios si no se borran).
        com.renea.arete_social.data.local.ajustes.AjustesParche.limpiar(context.applicationContext)
        cicloTransportesMesh.detenerServicio()
    }

    /** Equivale a «Borrar datos» en Android. El sistema detiene el proceso y borra el sandbox. */
    suspend fun solicitarBorradoDatosLocales() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val actividad = context.applicationContext.getSystemService(ActivityManager::class.java)
        check(actividad?.clearApplicationUserData() == true) {
            "Android no aceptó la solicitud de borrado de los datos locales."
        }
    }

    val gestorLlamadas: com.renea.arete_social.feature.llamadas.GestorLlamadasYAudio =
        com.renea.arete_social.feature.llamadas.GestorLlamadasYAudio(
            context = context.applicationContext,
            repositorioMensajes = mensajes,
            repositorioUsuarios = repositorioUsuarios,
            usuarioIdActualProveedor = { usuarioIdConFallback() ?: "" },
            puedeCompartirEstadoPublico = ::puedeCompartirEstadoPublico,
            leerEstadoPublico = {
                com.renea.arete_social.data.local.ajustes.AjustesParche.estadoPublico(context.applicationContext)
            }
        ).also { gestor ->

            gestor.conectarConMesh(
                messageRouter = messageRouter,
                cifradorE2ee = cifradorE2ee,
                nombreProveedor = { id -> cachePerfil.recibido(id)?.nombre },
                gestorIdentidad = gestorIdentidad,
                pinesIdentidad = pinesIdentidad,
                resolverIdentidad = resolverIdentidad
            )
            gestor.onForzarConexionBle = { targetId ->
                gattMensajeria?.forzarConexionConPeer(targetId)
            }
            gestor.onEstadoMascotaRecibido = { id, est, ven ->
                detectorProximidad.actualizarEstadoDispositivo(id, est, ven)
            }
            mensajesHibrido.onMensajeNuevoRecibido = { remitenteId, chatId, contenido, mensajeId, timestamp ->
                gestorPerfilMediaBle.notificarActividadChat()
                sincronizadorCercanos.notificarActividadChat()

                val comunidadId = chatId.removePrefix("comunidad_")
                val silenciada = com.renea.arete_social.data.local.ajustes.AjustesNotificacionesComunidad.estaSilenciada(context, chatId) ||
                    com.renea.arete_social.data.local.ajustes.AjustesNotificacionesComunidad.estaSilenciada(context, comunidadId)
                if (!silenciada) {
                    val esCifrado = runCatching { cifradorE2ee.esCifrado(contenido) }.getOrDefault(false)
                    val descifrado = if (esCifrado) {
                        val claveRemitente = cifradorE2ee.obtenerClavePublicaConocida(remitenteId)
                        if (claveRemitente != null) {
                            runCatching {
                                cifradorE2ee.descifrar(
                                    textoCifrado = contenido,
                                    clavePublicaContraparteBase64 = claveRemitente,
                                    miUsuarioId = usuarioIdConFallback() ?: "",
                                    remitenteOriginalId = remitenteId,
                                    destinatarioOriginalId = usuarioIdConFallback() ?: "",
                                    chatId = chatId
                                )
                            }.getOrDefault("Nuevo mensaje")
                        } else {
                            "Nuevo mensaje"
                        }
                    } else if (com.renea.arete_social.feature.mensajeria.TextoMensaje.esProtocolo(contenido)) {
                        "Nuevo mensaje"
                    } else {
                        contenido
                    }
                    val preview = if (descifrado.startsWith("[VOZ_PTT:")) {
                        "🎙️ Nota de voz"
                    } else {
                        descifrado.replace("\n", " ").take(60)
                    }

                    gestor.mostrarNotificacion(
                        com.renea.arete_social.domain.model.NotificacionTactica(
                            tipo = com.renea.arete_social.domain.model.TipoNotificacionTactica.MENSAJE,
                            titulo = "MENSAJE",
                            subtitulo = preview,
                            remitenteId = remitenteId,
                            remitenteNombre = cachePerfil.recibido(remitenteId)?.nombre ?: remitenteId.take(8),
                            chatId = chatId,
                            timestamp = timestamp,
                            claveDedupe = "msg:$mensajeId"
                        )
                    )
                }
            }
        }

    /**
     * Chispas y medicina entre mascotas. Se envían desde el mapa y llegan por el canal de señales
     * (internet, Wi-Fi local o Bluetooth); aquí se conecta la entrega con la mascota de este teléfono.
     */
    val gestorRegalosMascota = com.renea.arete_social.feature.tamagotchi.regalos.GestorRegalosMascota(
        repositorio = petRepository,
        prefs = context.applicationContext.getSharedPreferences("antired_regalos_mascota", Context.MODE_PRIVATE),
        miIdProveedor = usuarioIdConFallback,
        miNombreProveedor = { com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre() },
        transporte = { destinatarioId, regaloId, tipo, cantidad, nombre ->
            gestorLlamadas.enviarRegaloMascota(destinatarioId, regaloId, tipo, cantidad, nombre)
        },
        alNotificar = { regalo, texto ->
            gestorLlamadas.mostrarNotificacion(
                com.renea.arete_social.domain.model.NotificacionTactica(
                    tipo = com.renea.arete_social.domain.model.TipoNotificacionTactica.REGALO_MASCOTA,
                    titulo = "REGALO PARA TU MASCOTA",
                    subtitulo = texto,
                    remitenteId = regalo.remitenteId,
                    remitenteNombre = regalo.remitenteNombre,
                    claveDedupe = "regalo:${regalo.regaloId}"
                )
            )
        },
        esUsuarioBloqueado = ::esUsuarioBloqueadoActual
    ).also { gestor -> gestorLlamadas.alRecibirRegaloMascota = gestor::recibir }

    // ── Descubrimiento de lugares y eventos, regiones y Modo Súper de Michi ──────────────────────
    // Ver PLAN_CHATS_ZONALES_Y_LUGARES.md. Todo es local al teléfono salvo las consultas de lugares,
    // eventos y regiones; los lugares y eventos descubiertos se recuerdan 24 h y se ocultan al vencer.

    /** Tu región más cercana (con histéresis) y la lista de regiones. Una sola fuente para chats y Súper. */
    val servicioRegionActual = com.renea.arete_social.feature.descubrimiento.ServicioRegionActual()

    /** Memoria de los lugares y eventos descubiertos (SQLite propio, sin tocar la base del Outbox). */
    val gestorDescubrimientosLocal =
        com.renea.arete_social.data.local.descubrimientos.GestorDescubrimientosLocal(
            context.applicationContext,
            esUsuarioBloqueado = ::esUsuarioBloqueadoActual
        )

    val servicioDescubrimiento = com.renea.arete_social.feature.descubrimiento.ServicioDescubrimiento(
        almacen = gestorDescubrimientosLocal,
        usuarioIdProveedor = usuarioIdConFallback
    )

    /** Dice si el Michi de la persona está en Modo Súper. */
    val servicioModoSuper = com.renea.arete_social.feature.tamagotchi.superpoderes.ServicioModoSuper(
        repositorio = petRepository,
        scope = scopeApp,
        // Con la app a la vista ya lo celebra la pantalla de la mascota; si no, se avisa con una notificación.
        alActivarse = { pet ->
            val aLaVista = runCatching {
                androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            }.getOrDefault(false)
            if (!aLaVista) {
                com.renea.arete_social.feature.tamagotchi.notification.PetNotificationHelper
                    .notificarSuperPoderes(context.applicationContext, pet.name, pet.superDesdeMillis)
            }
        }
    )

    /** Con el Súper activo, trae los lugares y eventos públicos de la zona regional más cercana. */
    val servicioVisionRegional = com.renea.arete_social.feature.descubrimiento.ServicioVisionRegional(
        modoSuper = servicioModoSuper.estado,
        region = servicioRegionActual,
        repositorioLugares = modulo.lugares,
        repositorioEventos = repositorioEventos,
        scope = scopeApp
    )

    /**
     * Pases por cercanía: lo que descubriste puede pasar a quien se cruza contigo por Bluetooth (24 h).
     * La firma es la identidad ECDSA de la app; con internet se comprueba que lo recibido existe de verdad.
     */
    val servicioPases = com.renea.arete_social.feature.descubrimiento.ServicioPases(
        descubrimiento = servicioDescubrimiento,
        firmar = { datos -> gestorIdentidad.firmar(datos) },
        miClavePublica = { gestorIdentidad.obtenerClavePublicaBase64() },
        verificarFirma = { datos, firma, clave -> gestorIdentidad.verificarFirma(datos, firma, clave) },
        verificador = com.renea.arete_social.feature.descubrimiento.VerificadorEntidadesRemoto(
            repositorioLugares = modulo.lugares,
            repositorioEventos = repositorioEventos,
            hayInternet = ::hayInternet
        )
    )

    /** Ofrece y recibe pases por la malla BLE. El ajuste «Compartir por cercanía» solo controla lo que se OFRECE. */
    val gestorPasesBle = com.renea.arete_social.data.mesh.GestorPasesBle(
        router = messageRouter,
        servicioPases = servicioPases,
        miIdProveedor = usuarioIdConFallback,
        // Parche activo = la persona acepta compartir con todo el que pida sincronizar (automático, sin
        // confirmar cada vez). El ajuste suelto «Compartir por cercanía» del perfil se mantiene como
        // alternativa, pero ya no puede dejar a Parche "encendido" sin compartir.
        compartirActivado = {
            val app = context.applicationContext
            com.renea.arete_social.data.local.ajustes.AjustesParche.activado(app) ||
                com.renea.arete_social.data.local.ajustes.AjustesPases.compartirActivado(app)
        }
    ).also { it.iniciar() }

    init {
        // Las regiones salen de la tabla `regiones`; mientras tanto (o sin internet) valen las embebidas.
        scopeApp.launch {
            runCatching { modulo.regiones.listar() }.onSuccess { servicioRegionActual.definirRegiones(it) }
        }
    }

    /**
     * Solo válido cuando ya hay sesión iniciada. Todas las pantallas que lo llaman
     * están detrás de Login/Registro en la navegación (AreteNavHost), así que en
     * la práctica siempre hay un usuario autenticado en ese punto.
     */
    fun usuarioIdActual(): String =
        usuarioIdConFallback()
            ?: error("usuarioIdActual() llamado sin sesión iniciada")
}

package com.renea.arete_social.data.local.perfil

import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.dao.PeerProfileDao
import com.renea.arete_social.data.local.room.dao.PeerSectionDao
import com.renea.arete_social.data.local.room.entity.PeerProfileEntity
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.PerfilPar
import com.renea.arete_social.domain.repository.ResolverPerfiles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Implementación local y Room de [ResolverPerfiles].
 * Fuente de verdad unificada para resolución de nombres, fotos y perfiles de pares (vecinos BLE y red).
 */
class ResolverPerfilesLocal(
    private val peerProfileDao: PeerProfileDao,
    private val cacheUsuariosLocal: CacheUsuariosLocal?,
    private val cachePerfilLocal: CachePerfilLocal?,
    private val peerSectionDao: PeerSectionDao? = null,
    private val esAmigoProveedor: (String) -> Boolean = { uid ->
        runCatching { com.renea.arete_social.feature.auth.GestorAmistades.esAmigo(uid) }.getOrDefault(false)
    },
    private val esMediaPropiaEnUso: (String) -> Boolean = { false },
    private val esUsuarioBloqueado: (String) -> Boolean = { false }
) : ResolverPerfiles {

    private fun bloqueado(usuarioId: String?): Boolean {
        if (usuarioId.isNullOrBlank()) return false
        return runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)
    }

    private fun esAmigoSeguro(usuarioId: String): Boolean =
        !bloqueado(usuarioId) && runCatching { esAmigoProveedor(usuarioId) }.getOrDefault(false)

    private fun perfilVisible(
        usuarioId: String,
        nombre: String,
        descripcion: String,
        foto: String?,
        portada: String?,
        esPrivado: Boolean,
        esAmigoReg: Boolean,
        ultimaVezVisto: Long
    ): PerfilPar {
        val amigo = esAmigoSeguro(usuarioId) || esAmigoReg
        val ocultar = esPrivado && !amigo
        return PerfilPar(
            usuarioId = usuarioId,
            nombre = nombre,
            descripcion = if (ocultar) "" else descripcion,
            foto = if (ocultar) null else foto,
            portada = if (ocultar) null else portada,
            esAmigo = amigo,
            ultimaVezVisto = ultimaVezVisto
        )
    }

    override suspend fun resolverNombre(usuarioId: String): String {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return "Alguien"
        val peer = peerProfileDao.getPeer(usuarioId)
        if (peer != null && !bloqueado(peer.usuarioId) && peer.nombre.isNotBlank() && peer.nombre != "Cargando…") {
            return peer.nombre
        }
        val ble = cachePerfilLocal?.recibido(usuarioId)
        if (ble != null && !bloqueado(ble.usuarioId) && ble.nombre.isNotBlank()) {
            return ble.nombre
        }
        val usuario = cacheUsuariosLocal?.obtener(usuarioId)
        if (usuario != null && !bloqueado(usuario.id) && usuario.nombre.isNotBlank()) {
            return usuario.nombre
        }
        return peer?.nombre?.takeIf { !bloqueado(peer.usuarioId) && it.isNotBlank() && it != "Cargando…" } ?: "Alguien"
    }

    override suspend fun resolverFoto(usuarioId: String): String? {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return null
        val amigo = esAmigoSeguro(usuarioId)
        val peer = peerProfileDao.getPeer(usuarioId)
        if (peer != null) {
            if (bloqueado(peer.usuarioId)) return null
            if (peer.esPrivado && !amigo && !peer.esAmigo) return null
            if (!peer.fotoPath.isNullOrBlank()) return peer.fotoPath
            if (peer.fotoHash == null) return null
        }
        val ble = cachePerfilLocal?.recibido(usuarioId)
        if (ble != null) {
            if (bloqueado(ble.usuarioId)) return null
            if (ble.privado && !amigo) return null
            if (!ble.foto.isNullOrBlank()) return ble.foto
            if (ble.fotoHash == null) return null
        }
        val usuario = cacheUsuariosLocal?.obtener(usuarioId)
        if (usuario != null && !bloqueado(usuario.id) && (!usuario.perfilPrivado || amigo) && !usuario.foto.isNullOrBlank()) {
            return usuario.foto
        }
        return null
    }

    override suspend fun obtenerPerfil(usuarioId: String): PerfilPar? {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return null
        val peer = peerProfileDao.getPeer(usuarioId)
        if (peer != null) {
            if (bloqueado(peer.usuarioId)) return null
            return perfilVisible(
                usuarioId = peer.usuarioId,
                nombre = peer.nombre,
                descripcion = peer.descripcion,
                foto = peer.fotoPath,
                portada = peer.portadaPath,
                esPrivado = peer.esPrivado,
                esAmigoReg = peer.esAmigo,
                ultimaVezVisto = peer.ultimaVezVisto
            )
        }
        val ble = cachePerfilLocal?.recibido(usuarioId)
        if (ble != null) {
            if (bloqueado(ble.usuarioId)) return null
            return perfilVisible(
                usuarioId = ble.usuarioId,
                nombre = ble.nombre,
                descripcion = ble.descripcion,
                foto = ble.foto,
                portada = ble.portada,
                esPrivado = ble.privado,
                esAmigoReg = false,
                ultimaVezVisto = ble.actualizadoEn
            )
        }
        val usuario = cacheUsuariosLocal?.obtener(usuarioId)
        if (usuario != null) {
            if (bloqueado(usuario.id)) return null
            return perfilVisible(
                usuarioId = usuario.id,
                nombre = usuario.nombre,
                descripcion = usuario.descripcion,
                foto = usuario.foto,
                portada = usuario.portada,
                esPrivado = usuario.perfilPrivado,
                esAmigoReg = false,
                ultimaVezVisto = System.currentTimeMillis()
            )
        }
        return null
    }

    override fun observarPerfil(usuarioId: String): Flow<PerfilPar?> {
        if (bloqueado(usuarioId)) return kotlinx.coroutines.flow.flowOf(null)
        return peerProfileDao.observePeer(usuarioId).map { peer ->
            peer?.takeUnless { bloqueado(it.usuarioId) }?.let {
                perfilVisible(
                    usuarioId = it.usuarioId,
                    nombre = it.nombre,
                    descripcion = it.descripcion,
                    foto = it.fotoPath,
                    portada = it.portadaPath,
                    esPrivado = it.esPrivado,
                    esAmigoReg = it.esAmigo,
                    ultimaVezVisto = it.ultimaVezVisto
                )
            }
        }
    }

    override suspend fun registrarParDescubierto(usuarioId: String, nombreProvisional: String?) {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return
        val previo = peerProfileDao.getPeer(usuarioId)
        val nombreLimpio = nombreProvisional?.trim()?.takeIf { it.isNotEmpty() && it != "Cargando…" }
        val nombreFinal = when {
            previo != null && previo.nombre.isNotBlank() && previo.nombre != "Cargando…" -> {
                if (nombreLimpio != null && nombreLimpio.length > previo.nombre.length) nombreLimpio else previo.nombre
            }
            nombreLimpio != null -> nombreLimpio
            previo != null -> previo.nombre
            else -> "Alguien"
        }

        peerProfileDao.insertOrUpdate(
            PeerProfileEntity(
                usuarioId = usuarioId,
                nombre = nombreFinal,
                descripcion = previo?.descripcion ?: "",
                fotoPath = previo?.fotoPath,
                fotoHash = previo?.fotoHash,
                portadaPath = previo?.portadaPath,
                portadaHash = previo?.portadaHash,
                perfilVer = previo?.perfilVer ?: 0L,
                esAmigo = previo?.esAmigo ?: false,
                ultimaVezVisto = System.currentTimeMillis()
            )
        )
    }

    override suspend fun registrarPerfilRecibido(snapshot: SnapshotPerfil) {
        val cuenta = cachePerfilLocal?.cuentaRecibidosActual()
        if (snapshot.usuarioId.isBlank() || bloqueado(snapshot.usuarioId)) return
        val amigo = esAmigoSeguro(snapshot.usuarioId)
        val ocultarPrivado = snapshot.privado && !amigo
        val previo = peerProfileDao.getPeer(snapshot.usuarioId)
        val usuarioPrevio = cacheUsuariosLocal?.obtener(snapshot.usuarioId)
        val nuevoFotoPath = if (ocultarPrivado) null else {
            snapshot.foto ?: previo?.fotoPath?.takeIf { snapshot.fotoHash != null && snapshot.fotoHash == previo.fotoHash }
        }
        val nuevoPortadaPath = if (ocultarPrivado) null else {
            snapshot.portada ?: previo?.portadaPath?.takeIf { snapshot.portadaHash != null && snapshot.portadaHash == previo.portadaHash }
        }
        val nuevoFotoHash = if (ocultarPrivado) null else snapshot.fotoHash
        val nuevoPortadaHash = if (ocultarPrivado) null else snapshot.portadaHash
        val nuevaDesc = if (ocultarPrivado) "" else snapshot.descripcion

        val entidad = PeerProfileEntity(
            usuarioId = snapshot.usuarioId,
            nombre = snapshot.nombre.ifBlank { previo?.nombre ?: "Alguien" },
            descripcion = nuevaDesc,
            fotoPath = nuevoFotoPath,
            fotoHash = nuevoFotoHash,
            portadaPath = nuevoPortadaPath,
            portadaHash = nuevoPortadaHash,
            perfilVer = snapshot.perfilVer,
            esAmigo = amigo,
            esPrivado = snapshot.privado,
            ultimaVezVisto = System.currentTimeMillis()
        )
        peerProfileDao.insertOrUpdate(entidad)

        peerSectionDao?.let { dao ->
            if (ocultarPrivado || snapshot.intereses == null) dao.deleteGustos(snapshot.usuarioId)
            if (ocultarPrivado || snapshot.estados.isEmpty()) {
                if (cuenta != null) dao.clearBitacora(snapshot.usuarioId, cuenta)
            }
            if (ocultarPrivado || snapshot.obras.isEmpty()) dao.deleteLibreria(snapshot.usuarioId)
        }

        cacheUsuariosLocal?.guardar(
            Usuario(
                id = snapshot.usuarioId,
                nombre = entidad.nombre,
                foto = entidad.fotoPath,
                portada = entidad.portadaPath,
                descripcion = entidad.descripcion,
                hobby = if (ocultarPrivado) null else snapshot.hobby,
                deporte = if (ocultarPrivado) null else snapshot.deporte,
                ritmoMusical = if (ocultarPrivado) null else snapshot.ritmoMusical,
                serieFavorita = if (ocultarPrivado) null else snapshot.serieFavorita,
                libroFavorito = if (ocultarPrivado) null else snapshot.libroFavorito,
                signoZodiacal = if (ocultarPrivado) null else snapshot.signoZodiacal,
                perfilPrivado = snapshot.privado
            )
        )

        limpiarMediaHuerfanaSiCorresponde(previo?.fotoPath, entidad.fotoPath)
        limpiarMediaHuerfanaSiCorresponde(previo?.portadaPath, entidad.portadaPath)
        limpiarMediaHuerfanaSiCorresponde(usuarioPrevio?.foto, entidad.fotoPath)
        limpiarMediaHuerfanaSiCorresponde(usuarioPrevio?.portada, entidad.portadaPath)
    }

    override suspend fun registrarInteraccionMensaje(remitenteId: String, remitenteNombre: String?, remitenteFoto: String?) {
        if (remitenteId.isBlank() || bloqueado(remitenteId)) return
        val previo = peerProfileDao.getPeer(remitenteId)
        val nombre = remitenteNombre?.takeIf { it.isNotBlank() && it != "Alguien" } ?: previo?.nombre ?: "Alguien"
        val amigo = esAmigoSeguro(remitenteId) || previo?.esAmigo == true
        val foto = if (previo?.esPrivado == true && !amigo) {
            null
        } else {
            remitenteFoto?.takeIf { it.isNotBlank() } ?: previo?.fotoPath
        }
        peerProfileDao.insertOrUpdate(
            PeerProfileEntity(
                usuarioId = remitenteId,
                nombre = nombre,
                descripcion = previo?.descripcion ?: "",
                fotoPath = foto,
                fotoHash = previo?.fotoHash,
                portadaPath = previo?.portadaPath,
                portadaHash = previo?.portadaHash,
                perfilVer = previo?.perfilVer ?: 0L,
                esAmigo = amigo,
                esPrivado = previo?.esPrivado ?: false,
                ultimaVezVisto = System.currentTimeMillis()
            )
        )
    }

    override suspend fun actualizarRutaMediaPar(usuarioId: String, hashSha256: String, rutaArchivo: String) {
        if (bloqueado(usuarioId)) return
        val peer = peerProfileDao.getPeer(usuarioId) ?: return
        if (peer.esPrivado && !esAmigoSeguro(usuarioId) && !peer.esAmigo) return
        var nuevoFotoPath = peer.fotoPath
        var nuevoPortadaPath = peer.portadaPath
        var modificado = false

        if (peer.fotoHash == hashSha256) {
            nuevoFotoPath = rutaArchivo
            modificado = true
        } else if (peer.portadaHash == hashSha256) {
            nuevoPortadaPath = rutaArchivo
            modificado = true
        }

        if (modificado) {
            val actualizado = peer.copy(fotoPath = nuevoFotoPath, portadaPath = nuevoPortadaPath)
            peerProfileDao.insertOrUpdate(actualizado)
            val usuarioPrevio = cacheUsuariosLocal?.obtener(peer.usuarioId)
            cacheUsuariosLocal?.guardar(
                Usuario(
                    id = peer.usuarioId,
                    nombre = peer.nombre,
                    foto = nuevoFotoPath,
                    portada = nuevoPortadaPath,
                    descripcion = peer.descripcion,
                    hobby = usuarioPrevio?.hobby,
                    deporte = usuarioPrevio?.deporte,
                    ritmoMusical = usuarioPrevio?.ritmoMusical,
                    serieFavorita = usuarioPrevio?.serieFavorita,
                    libroFavorito = usuarioPrevio?.libroFavorito,
                    signoZodiacal = usuarioPrevio?.signoZodiacal,
                    perfilPrivado = peer.esPrivado
                )
            )
        }
        cachePerfilLocal?.actualizarRutaMedia(usuarioId, hashSha256, rutaArchivo)
    }

    override suspend fun revocarAccesoPerfil(usuarioId: String, mantenerNombre: Boolean) {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return
        revocarAccesoPerfilInterno(usuarioId, mantenerNombre)
    }

    private suspend fun revocarAccesoPerfilInterno(usuarioId: String, mantenerNombre: Boolean) {
        if (usuarioId.isBlank()) return
        val cuenta = cachePerfilLocal?.cuentaRecibidosActual()
        val previo = peerProfileDao.getPeer(usuarioId)
        val usuarioPrevio = cacheUsuariosLocal?.obtener(usuarioId)
        val nombrePrevio = previo?.nombre?.takeIf { it.isNotBlank() && it != "Alguien" }
            ?: usuarioPrevio?.nombre?.takeIf { it.isNotBlank() }
            ?: "Alguien"

        peerSectionDao?.let { dao ->
            dao.deleteGustos(usuarioId)
            if (cuenta != null) dao.clearBitacora(usuarioId, cuenta)
            dao.deleteLibreria(usuarioId)
        }
        cachePerfilLocal?.revocarRecibido(usuarioId, mantenerNombre, cuenta)

        if (mantenerNombre) {
            peerProfileDao.insertOrUpdate(
                PeerProfileEntity(
                    usuarioId = usuarioId,
                    nombre = nombrePrevio,
                    descripcion = "",
                    fotoPath = null,
                    fotoHash = null,
                    portadaPath = null,
                    portadaHash = null,
                    perfilVer = previo?.perfilVer ?: 0L,
                    esAmigo = false,
                    esPrivado = true,
                    ultimaVezVisto = previo?.ultimaVezVisto ?: System.currentTimeMillis()
                )
            )
            cacheUsuariosLocal?.guardar(
                Usuario(
                    id = usuarioId,
                    nombre = nombrePrevio,
                    foto = null,
                    portada = null,
                    descripcion = "",
                    perfilPrivado = true
                )
            )
        } else {
            peerProfileDao.deletePeer(usuarioId)
            cacheUsuariosLocal?.eliminar(usuarioId)
        }

        limpiarMediaHuerfanaSiCorresponde(previo?.fotoPath, null)
        limpiarMediaHuerfanaSiCorresponde(previo?.portadaPath, null)
        limpiarMediaHuerfanaSiCorresponde(usuarioPrevio?.foto, null)
        limpiarMediaHuerfanaSiCorresponde(usuarioPrevio?.portada, null)
    }

    /** Borra de todos los almacenes locales los perfiles y secciones de un usuario bloqueado. */
    suspend fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        val ids = linkedSetOf<String>()
        peerProfileDao.getAllPeers().map { it.usuarioId }.filterTo(ids, esMismoUsuario)
        cacheUsuariosLocal?.idsCoincidentes(esMismoUsuario)?.let(ids::addAll)
        cachePerfilLocal?.idsRecibidosCoincidentes(esMismoUsuario)?.let(ids::addAll)
        var purgados = 0
        val cuenta = cachePerfilLocal?.cuentaRecibidosActual()
        for (id in ids) {
            peerSectionDao?.deleteGustos(id)
            if (cuenta != null) peerSectionDao?.clearBitacora(id, cuenta)
            peerSectionDao?.deleteLibreria(id)
            revocarAccesoPerfilInterno(id, mantenerNombre = false)
            purgados++
        }
        cachePerfilLocal?.purgarRecibidos(esMismoUsuario)
        purgados += cacheUsuariosLocal?.eliminarCoincidentes(esMismoUsuario) ?: 0
        return purgados
    }

    private suspend fun limpiarMediaHuerfanaSiCorresponde(rutaAnterior: String?, rutaActual: String?) {
        if (rutaAnterior.isNullOrBlank() || rutaAnterior == rutaActual) return
        val archivo = AlmacenMediaPerfil.archivoImagenLocal(rutaAnterior) ?: return
        if (esMediaPropiaEnUso(archivo.absolutePath)) return
        val referenciada = peerProfileDao.getAllPeers().any {
            it.fotoPath == archivo.absolutePath || it.portadaPath == archivo.absolutePath
        }
        if (!referenciada) {
            runCatching { archivo.delete() }
        }
    }

    override suspend fun limpiarAlCerrarSesion() {
        val cuenta = cachePerfilLocal?.cuentaRecibidosActual()
        cachePerfilLocal?.limpiarRecibidos(cuenta)
        if (cuenta != null) peerSectionDao?.clearBitacoraCuenta(cuenta)
        val peersPrevios = peerProfileDao.getAllPeers()
        for (p in peersPrevios) {
            peerSectionDao?.let { dao ->
                dao.deleteGustos(p.usuarioId)
                dao.deleteLibreria(p.usuarioId)
            }
            peerProfileDao.deletePeer(p.usuarioId)
        }
        cacheUsuariosLocal?.limpiar()
        for (p in peersPrevios) {
            limpiarMediaHuerfanaSiCorresponde(p.fotoPath, null)
            limpiarMediaHuerfanaSiCorresponde(p.portadaPath, null)
        }
    }

    override suspend fun podarDesconocidos(limiteTimestamp: Long) {
        peerProfileDao.podarDesconocidosAntiguos(limiteTimestamp)
    }
}

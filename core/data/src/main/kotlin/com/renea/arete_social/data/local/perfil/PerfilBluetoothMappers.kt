package com.renea.arete_social.data.local.perfil

import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.model.EstadoPerfilSnapshot
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil

/**
 * Mappers para conversión entre modelos de publicación de perfil y snapshots Bluetooth,
 * resolviendo hashes y almacenamiento de medios en disco mediante [AlmacenMediaPerfil].
 */
fun List<PublicacionPerfil>.aEstadosSnapshot(ahora: Long = System.currentTimeMillis()): List<EstadoPerfilSnapshot> =
    filter { it.estaVigenteSemanal(ahora) }
        .mapNotNull { pub ->
            when (pub.tipo) {
                TipoPublicacionPerfil.TEXTO_RETRO -> {
                    EstadoPerfilSnapshot(id = pub.id, texto = pub.contenido, ts = pub.timestamp, fotoHash = null)
                }
                TipoPublicacionPerfil.FOTO_MATRIX -> {
                    val ruta = AlmacenMediaPerfil.migrarSiEsDataUrl(pub.contenido, esAvatar = false)
                        ?: pub.contenido
                    val hash = if (ruta.startsWith("/") || ruta.startsWith("file:")) {
                        AlmacenMediaPerfil.obtenerOGenerarHashMiniatura(ruta, esAvatar = false)
                    } else null
                    if (hash != null) {
                        EstadoPerfilSnapshot(
                            id = pub.id, texto = "", ts = pub.timestamp, fotoHash = hash,
                            fotoLanHash = AlmacenMediaPerfil.hashFotoBitacoraLan(pub.usuarioId, ruta)
                        )
                    } else null
                }
            }
        }

fun SnapshotPerfil.aPublicaciones(
    ahora: Long = System.currentTimeMillis(),
    resolverFoto: (String) -> String? = { AlmacenMediaPerfil.obtenerArchivoPorHashExacto(it)?.absolutePath },
    resolverFotoLan: (String) -> String? = { null }
): List<PublicacionPerfil> =
    estados
        .map {
            val fotoHash = it.fotoHash
            if (fotoHash != null) {
                val rutaLocal = (it.fotoLanHash?.let(resolverFotoLan) ?: resolverFoto(fotoHash)).orEmpty()
                PublicacionPerfil(
                    id = it.id,
                    usuarioId = usuarioId,
                    autorNombre = nombre,
                    tipo = TipoPublicacionPerfil.FOTO_MATRIX,
                    contenido = rutaLocal,
                    timestamp = it.ts
                )
            } else {
                PublicacionPerfil(
                    id = it.id,
                    usuarioId = usuarioId,
                    autorNombre = nombre,
                    tipo = TipoPublicacionPerfil.TEXTO_RETRO,
                    contenido = it.texto,
                    timestamp = it.ts
                )
            }
        }
        .filter { it.estaVigenteSemanal(ahora) }
        .sortedByDescending { it.timestamp }

package com.renea.arete_social.data.local.mural

import android.content.Context
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.model.CambioFotoPublicacion
import com.renea.arete_social.domain.model.PublicacionMural
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

/**
 * Repositorio de murales comunitarios y globales 100% Local-First.
 * Persiste las publicaciones en disco del dispositivo sin depender de servidores centrales.
 */
class RepositorioMuralesLocal(
    private val context: Context,
    private val comunidades: RepositorioComunidades,
    private val usuarioDeAutor: (String) -> String? = { null }
) {

    suspend fun listar(comunidadId: String? = null): List<PublicacionMural> {
        val publicaciones = if (comunidadId == null) {
            GestorMuroComunidades.inicializar(context)
            GestorMuroComunidades.obtenerPublicaciones(MURAL_GLOBAL)
        } else comunidades.listarPublicacionesMuro(comunidadId)
        return publicaciones.filterNot { it.oficial }.map { convertir(it, comunidadId) }
    }

    fun observar(comunidadId: String?): Flow<List<PublicacionMural>> {
        if (comunidadId != null) {
            return comunidades.observarPublicacionesMuro(comunidadId).map { publicaciones ->
                publicaciones.filterNot { it.oficial }.map { convertir(it, comunidadId) }
            }
        }
        GestorMuroComunidades.inicializar(context)
        return GestorMuroComunidades.observarCambios(MURAL_GLOBAL)
            .map { listar() }
            .flowOn(Dispatchers.IO)
    }

    internal suspend fun editar(
        comunidadId: String, publicacionId: String, autorId: String, texto: String, foto: CambioFotoPublicacion
    ) {
        comunidades.editarPublicacionMuro(comunidadId, publicacionId, autorId, texto, foto)
    }

    internal suspend fun retirar(comunidadId: String, publicacionId: String, autorId: String) {
        comunidades.retirarPublicacionMuro(comunidadId, publicacionId, autorId)
    }

    internal suspend fun descargarFoto(comunidadId: String, publicacionId: String, revision: Long): Boolean =
        comunidades.descargarFotoPublicacion(comunidadId, publicacionId, revision)

    private fun convertir(pm: PublicacionMuro, comunidadId: String?) = PublicacionMural(
        id = pm.id,
        autorId = usuarioDeAutor(pm.autorId) ?: pm.autorId,
        autorNombre = pm.autor,
        contenido = pm.texto,
        imagenUrl = pm.imagenUri,
        comunidadId = comunidadId,
        creadaEn = pm.fechaCreacionMillis(),
        pendiente = pm.pendiente,
        replicada = pm.replicada,
        revisionFotoLanPendiente = pm.revision.takeIf { pm.fotoLan != null && !pm.fotoLanLocal }
    )

    suspend fun publicarTexto(autorId: String, autorNombre: String, texto: String, comunidadId: String?) {
        val limpio = texto.trim().take(2000)
        require(limpio.isNotEmpty()) { "Escribe algo antes de publicar." }
        if (comunidadId != null) {
            comunidades.crearPublicacionMuro(comunidadId, autorId, autorNombre, limpio)
            return
        }
        GestorMuroComunidades.inicializar(context)
        val pm = PublicacionMuro(
            id = UUID.randomUUID().toString(),
            autorId = autorId,
            autor = autorNombre,
            tiempo = Instant.now().toString(),
            texto = limpio
        )
        check(GestorMuroComunidades.guardarPublicacion(MURAL_GLOBAL, pm, confirmarEscritura = true))
    }

    suspend fun publicarFoto(autorId: String, autorNombre: String, jpeg: ByteArray, comunidadId: String?, texto: String = "") {
        require(jpeg.isNotEmpty()) { "La foto está vacía." }
        if (comunidadId != null) {
            comunidades.crearPublicacionMuro(comunidadId, autorId, autorNombre, texto.trim().take(2000), jpeg)
            return
        }
        GestorMuroComunidades.inicializar(context)
        val ruta = AlmacenMediaPerfil.guardarFotoMural(jpeg)
        val pm = PublicacionMuro(
            id = UUID.randomUUID().toString(),
            autorId = autorId,
            autor = autorNombre,
            tiempo = Instant.now().toString(),
            texto = texto.trim().take(2000),
            imagenUri = ruta
        )
        try {
            check(GestorMuroComunidades.guardarPublicacion(MURAL_GLOBAL, pm, confirmarEscritura = true))
        } catch (e: Exception) {
            AlmacenMediaPerfil.borrarFotoMural(ruta)
            throw e
        }
    }

    private companion object {
        const val MURAL_GLOBAL = "mural_global"
    }
}

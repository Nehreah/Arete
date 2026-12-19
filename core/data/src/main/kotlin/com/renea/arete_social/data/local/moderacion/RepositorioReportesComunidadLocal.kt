package com.renea.arete_social.data.local.moderacion

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.ReporteModeracion
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.RepositorioReportesDeEspacio
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Almacén local-first de reportes de miembros en comunidades y eventos.
 *
 * No existe un servicio central de moderación: los reportes se guardan únicamente en el
 * dispositivo (y se propagan por la malla a los moderadores/admin del espacio correspondiente).
 * Cada espacio usa un ámbito independiente, p. ej. `comunidad:<id>` o `evento:<id>`.
 */
class RepositorioReportesComunidadLocal(
    context: Context? = null,
    prefsOverride: SharedPreferences? = null,
    private val reloj: () -> Long = System::currentTimeMillis
) : RepositorioReportesDeEspacio {
    private val prefs: SharedPreferences? =
        prefsOverride ?: context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val flujos = ConcurrentHashMap<String, MutableStateFlow<List<ReporteModeracion>>>()

    @Volatile
    private var esUsuarioBloqueado: (String) -> Boolean = { false }

    fun configurarBloqueo(predicado: (String) -> Boolean) {
        esUsuarioBloqueado = predicado
    }

    private fun bloqueado(usuarioId: String?): Boolean =
        !usuarioId.isNullOrBlank() && runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)

    @Serializable
    private data class ReportePayload(
        val id: String = "",
        val reportadorId: String = "",
        val reportadoId: String? = null,
        val tipo: String = TipoReporte.USUARIO.name,
        val referenciaId: String? = null,
        val motivo: String = MotivoReporte.OTRO.name,
        val descripcion: String? = null,
        val creadoEn: Long = 0L
    )

    private fun clave(ambitoId: String): String = PREFIJO + ambitoId

    private fun ReporteModeracion.aPayload(): ReportePayload = ReportePayload(
        id = id,
        reportadorId = reportadorId,
        reportadoId = reportadoId,
        tipo = tipo.name,
        referenciaId = referenciaId,
        motivo = motivo.name,
        descripcion = descripcion,
        creadoEn = creadoEn
    )

    private fun ReportePayload.aDominio(): ReporteModeracion? {
        val tipoValor = runCatching { TipoReporte.valueOf(tipo) }.getOrNull() ?: return null
        val motivoValor = runCatching { MotivoReporte.valueOf(motivo) }.getOrNull() ?: return null
        return ReporteModeracion(
            id = id,
            reportadorId = reportadorId,
            reportadoId = reportadoId,
            tipo = tipoValor,
            referenciaId = referenciaId,
            motivo = motivoValor,
            descripcion = descripcion,
            creadoEn = if (creadoEn > 0L) creadoEn else reloj()
        )
    }

    private fun cargarDesdePrefs(ambitoId: String): List<ReporteModeracion> {
        val raw = prefs?.getString(clave(ambitoId), null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<ReportePayload>>(raw).mapNotNull { it.aDominio() }
        }.getOrDefault(emptyList())
    }

    private fun visible(reporte: ReporteModeracion): Boolean =
        !bloqueado(reporte.reportadorId) && !bloqueado(reporte.reportadoId)

    private fun flujo(ambitoId: String): MutableStateFlow<List<ReporteModeracion>> =
        flujos.computeIfAbsent(ambitoId) {
            MutableStateFlow(cargarDesdePrefs(ambitoId).filter(::visible))
        }

    private fun escribir(ambitoId: String, lista: List<ReporteModeracion>) {
        val limitada = lista.take(MAX_REPORTES)
        prefs?.edit()?.putString(clave(ambitoId), json.encodeToString(limitada.map { it.aPayload() }))?.apply()
        flujo(ambitoId).value = limitada
    }

    @Synchronized
    override fun listarReportes(ambitoId: String): List<ReporteModeracion> =
        flujo(ambitoId).value.filter(::visible)

    override fun observarReportes(ambitoId: String): Flow<List<ReporteModeracion>> =
        flujo(ambitoId).map { it.filter(::visible) }

    @Synchronized
    override fun guardarReporte(ambitoId: String, reporte: ReporteModeracion): Boolean {
        if (ambitoId.isBlank() || reporte.reportadorId.isBlank()) return false
        val actual = flujo(ambitoId).value.toMutableList()
        if (actual.any { it.id.isNotBlank() && it.id == reporte.id }) return false
        actual.add(0, reporte)
        escribir(ambitoId, actual.filter(::visible))
        return true
    }

    @Synchronized
    override fun eliminarReporte(ambitoId: String, reporteId: String): Boolean {
        val actual = flujo(ambitoId).value
        val restantes = actual.filterNot { it.id == reporteId }
        if (restantes.size == actual.size) return false
        escribir(ambitoId, restantes)
        return true
    }

    /** Borra los reportes asociados (como reportador o reportado) al usuario bloqueado. */
    @Synchronized
    fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        val ambitos = linkedSetOf<String>()
        ambitos.addAll(flujos.keys)
        prefs?.all?.keys?.mapNotNullTo(ambitos) { clave ->
            clave.takeIf { it.startsWith(PREFIJO) }?.removePrefix(PREFIJO)
        }
        var borrados = 0
        for (ambitoId in ambitos) {
            val actual = flujo(ambitoId).value
            val restantes = actual.filterNot { reporte ->
                val reportadoId = reporte.reportadoId
                esMismoUsuario(reporte.reportadorId) ||
                    (!reportadoId.isNullOrBlank() && esMismoUsuario(reportadoId))
            }
            if (restantes.size != actual.size) {
                borrados += actual.size - restantes.size
                escribir(ambitoId, restantes)
            }
        }
        return borrados
    }

    companion object {
        const val PREFS_NAME = "antired_reportes_comunidad_prefs"
        const val PREFIJO = "reportes_"
        const val MAX_REPORTES = 200

        fun ambitoComunidad(comunidadId: String): String = RepositorioReportesDeEspacio.ambitoComunidad(comunidadId)
        fun ambitoEvento(eventoId: String): String = RepositorioReportesDeEspacio.ambitoEvento(eventoId)
    }
}

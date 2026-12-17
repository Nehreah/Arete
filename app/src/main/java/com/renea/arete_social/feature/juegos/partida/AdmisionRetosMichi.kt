package com.renea.arete_social.feature.juegos.partida

/** El coordinador consulta y registra cierres bajo el mismo candado que protege su partida. */
internal class AdmisionRetosMichi(private val relojMonotono: () -> Long) {
    private val cerradas = SesionesCerradas()
    private val ultimaRespuestaOcupado = HashMap<String, Long>()

    fun evaluar(sesionEntrante: String, remitente: String, sesionActiva: String?): Decision {
        if (sesionActiva == null) {
            return if (sesionEntrante in cerradas) Decision.IGNORAR else Decision.PREPARAR_INVITACION
        }
        if (sesionActiva == sesionEntrante) return Decision.IGNORAR

        val ahora = relojMonotono()
        val anterior = ultimaRespuestaOcupado[remitente]
        if (anterior != null && ahora - anterior < 10_000L) return Decision.IGNORAR
        ultimaRespuestaOcupado[remitente] = ahora
        if (ultimaRespuestaOcupado.size > 32) {
            ultimaRespuestaOcupado.keys.take(16).forEach { ultimaRespuestaOcupado.remove(it) }
        }
        return Decision.RESPONDER_OCUPADO
    }

    fun registrarCierre(sesion: String) = cerradas.registrar(sesion)

    enum class Decision { PREPARAR_INVITACION, IGNORAR, RESPONDER_OCUPADO }
}

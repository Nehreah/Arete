package com.renea.arete_social.domain.model

import java.nio.ByteBuffer

/** Un estado público o su baja, con la misma revisión en todos los transportes locales. */
data class EstadoPublicoMichi(val revision: Long, val texto: String, val vence: Long) {
    fun codificarGatt(): ByteArray {
        val bytes = texto.toByteArray(Charsets.UTF_8)
        // Las versiones anteriores escribían primero un vencimiento positivo.
        return ByteBuffer.allocate(16 + bytes.size)
            .putLong(-revision).putLong(vence).put(bytes).array()
    }

    companion object {
        const val DURACION_MS = 24L * 60L * 60L * 1000L

        fun decodificarGatt(datos: ByteArray): EstadoPublicoMichi? {
            if (datos.size !in 16..256) return null
            val buffer = ByteBuffer.wrap(datos)
            val encabezado = buffer.long
            if (encabezado >= 0 || encabezado == Long.MIN_VALUE) return null
            val vence = buffer.long
            val texto = Charsets.UTF_8.newDecoder().runCatching { decode(buffer).toString() }.getOrNull()
                ?: return null
            return EstadoPublicoMichi(-encabezado, texto, vence)
        }
    }
}

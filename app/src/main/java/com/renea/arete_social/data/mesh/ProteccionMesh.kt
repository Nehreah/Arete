package com.renea.arete_social.data.mesh

import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.data.crypto.MAX_SOBRECOSTE_CIFRADO_ANONIMO_BYTES
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager
import com.renea.arete_social.data.mesh.sync.PruebasAltaPrivada
import java.util.Base64

/** Cifra protocolos dirigidos antes de firmarlos. El contenido sigue opaco al retransmitirse. */
internal class ProteccionMesh(private val cifrador: CifradorE2ee) {
    fun requiereSobre(paquete: PaqueteMesh): Boolean {
        val canal = paquete.chatId
        return canal == ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH ||
            canal == ProtocoloCanalesMesh.CANAL_CARTAS_MESH ||
            canal == ProtocoloCanalesMesh.CANAL_PERFIL_MEDIA ||
            canal == ProtocoloCanalesMesh.CANAL_PERFIL_SEC ||
            ProtocoloCanalesMesh.esCanalSoloLan(canal) ||
            (paquete.destinatarioId != null && (
                paquete.contenido.startsWith(RepositorioMensajesHibrido.PREFIX_GRP_MSG) ||
                    paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_CIFRADO) ||
                    tieneSobre(paquete)
                )) ||
            (canal.startsWith(CommunityMeshSyncManager.CHAT_PREFIX) &&
                (paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_CIFRADO) ||
                    (paquete.destinatarioId != null && (
                        paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_PRIVATE_INVITE) ||
                            paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_PRIVATE_JOIN_REQ) ||
                            paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_EPOCH_KEY_SHARE) ||
                             paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_PRIVATE_REVOCATION) ||
                             paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_DELIVERY_RECEIPT) ||
                             paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_POST_RECEIPT) ||
                             paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_PRIVATE_MEMBER_OP) ||
                             paquete.contenido.startsWith(PruebasAltaPrivada.SOLICITUD) ||
                             paquete.contenido.startsWith(PruebasAltaPrivada.PAGINA) ||
                             paquete.contenido.startsWith(CommunityMeshSyncManager.PREFIX_PRIVATE_LEAVE)
                        )) ||
                    tieneSobre(paquete))) ||
            (paquete.destinatarioId != null &&
                (canal == ProtocoloCanalesMesh.CANAL_PERFIL_SYNC || canal == ProtocoloCanalesMesh.CANAL_EVENT_SYNC))
    }

    fun tieneSobre(paquete: PaqueteMesh): Boolean = paquete.contenido.startsWith(PREFIJO)

    fun proteger(paquete: PaqueteMesh): PaqueteMesh? {
        if (!requiereSobre(paquete) || tieneSobre(paquete)) return paquete
        val destino = paquete.destinatarioId ?: return null
        return runCatching {
            val clave = cifrador.obtenerClavePublicaConocida(destino) ?: return null
            val bytes = cifrador.cifrarAnonimo(paquete.contenido.toByteArray(Charsets.UTF_8), clave, contexto(paquete))
            val contenido = PREFIJO + Base64.getEncoder().encodeToString(bytes)
            paquete.copy(contenido = contenido, firma = null, clavePublicaRemitente = null)
                .takeIf { contenido.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS }
        }.getOrNull()
    }

    fun abrir(paquete: PaqueteMesh, usuarioLocal: String): PaqueteMesh? {
        if (!requiereSobre(paquete)) return paquete
        if (!tieneSobre(paquete) || paquete.destinatarioId == null) return null
        return runCatching {
            val bytes = Base64.getDecoder().decode(paquete.contenido.removePrefix(PREFIJO))
            val claro = cifrador.descifrarAnonimo(bytes, listOf(usuarioLocal), contexto(paquete)) ?: return null
            paquete.copy(contenido = claro.toString(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun contexto(paquete: PaqueteMesh): ByteArray =
        paquete.copy(contenido = "").datosFirmados().toByteArray(Charsets.UTF_8)

    companion object {
        internal const val PREFIJO = ProtocoloCanalesMesh.PREFIJO_SOBRE_DIRIGIDO

        /** Base64 usa cuatro caracteres por cada tres bytes, con relleno al final. */
        internal val maxBytesContenidoClaro =
            (PaqueteMesh.MAX_CONTENIDO_MESH_CHARS - PREFIJO.length) / 4 * 3 -
                MAX_SOBRECOSTE_CIFRADO_ANONIMO_BYTES
    }
}

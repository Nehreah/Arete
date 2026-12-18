package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** Claves y confianza del interlocutor, con la misma duración que la conversación visible. */
internal class IdentidadDelChat(
    private val usuarios: RepositorioUsuarios,
    private val cifrador: CifradorE2ee,
    private val resolverIdentidad: ResolverIdentidad?,
    private val router: MessageRouter?,
    private val usuarioId: String,
    private val scope: CoroutineScope
) {
    private val conocidas = mutableMapOf<String, String?>()
    private val _alertaTofu = MutableStateFlow<String?>(null)
    val alertaTofu = _alertaTofu.asStateFlow()

    var destinatario: String? = null
        private set
    var claveDestinatario: String? = null
        private set

    suspend fun cargar(destId: String): Usuario? {
        destinatario = destId
        val usuario = runCatching { usuarios.obtenerPorId(destId) }.getOrNull()
        val remota = usuario?.clavePublicaE2ee
        if (remota != null) cifrador.guardarClavePublicaConocida(destId, remota, "verificado")
        claveDestinatario = remota ?: resolverClaveGuardada(destId)
        if (claveDestinatario == null) solicitarClaveIdent(destId)
        conocidas[destId] = claveDestinatario
        return usuario
    }

    fun observar(alRecibirClave: suspend () -> Unit) {
        val mesh = router ?: return
        scope.launch {
            mesh.alertaClaveTofu.collect { peerId ->
                val destId = destinatario
                if (destId == null || coinciden(peerId, destId)) _alertaTofu.value = destId ?: peerId
            }
        }
        scope.launch {
            mesh.todosLosPaquetesEntrantes().collect { paquete ->
                if (!paquete.contenido.startsWith("[IDENT:v2:")) return@collect
                val destId = destinatario ?: return@collect
                if (!coinciden(paquete.remitenteId, destId)) return@collect
                val partes = paquete.contenido.removePrefix("[IDENT:v2:").removeSuffix("]").split(":")
                if (partes.size != 2 || partes[1].isBlank()) return@collect
                val clave = partes[1]
                claveDestinatario = clave
                conocidas[destId] = clave
                cifrador.guardarClavePublicaConocida(destId, clave, "mesh_no_verificada")
                alRecibirClave()
            }
        }
    }

    fun descartarAlertaTofu() {
        _alertaTofu.value = null
    }

    fun confiarEnNuevaIdentidad(peerId: String) {
        descartarAlertaTofu()
        router?.confiarEnNuevaIdentidad(peerId)
        cifrador.borrarClavePublicaConocida(peerId)
        conocidas.remove(peerId)
        if (destinatario == peerId) claveDestinatario = null
        solicitarClaveIdent(peerId)
    }

    fun recuperarClaveParaRespuestaRapida() {
        completarClave(cifrador::obtenerClavePublicaConocida)
    }

    fun recuperarClaveParaEnvio() {
        completarClave(::resolverClaveGuardada)
    }

    fun intentarEnvioInmediato(): Boolean {
        val destId = destinatario ?: return true
        if (claveDestinatario == null) claveDestinatario = resolverClaveGuardada(destId)
        return claveDestinatario != null
    }

    suspend fun esperarClaveParaEnvio() {
        val destId = destinatario ?: return
        solicitarClaveIdent(destId)
        val inicio = System.currentTimeMillis()
        while (claveDestinatario == null && System.currentTimeMillis() - inicio < 4_500L) {
            delay(100)
            claveDestinatario = resolverClaveGuardada(destId) ?: clavePublicaDe(destId)
        }
    }

    suspend fun clavePublicaDe(peerId: String): String? {
        conocidas[peerId]?.let { return it }
        resolverClaveGuardada(peerId)?.let {
            conocidas[peerId] = it
            return it
        }
        val remota = runCatching { usuarios.obtenerPorId(peerId) }.getOrNull()?.clavePublicaE2ee
        if (remota != null) {
            conocidas[peerId] = remota
            cifrador.guardarClavePublicaConocida(peerId, remota, "verificado")
        }
        return remota
    }

    private fun completarClave(resolver: (String) -> String?) {
        val destId = destinatario ?: return
        if (claveDestinatario != null) return
        val clave = resolver(destId) ?: return
        claveDestinatario = clave
        conocidas[destId] = clave
    }

    private fun resolverClaveGuardada(peerId: String): String? {
        cifrador.obtenerClavePublicaConocida(peerId)?.let { return it }
        val resolver = resolverIdentidad ?: return null
        resolver.ikDe(peerId)?.let { ik -> cifrador.obtenerClavePublicaConocida(ik)?.let { return it } }
        return resolver.usuarioDe(peerId)?.let(cifrador::obtenerClavePublicaConocida)
    }

    private fun coinciden(id1: String, id2: String): Boolean {
        if (id1.trim().equals(id2.trim(), ignoreCase = true)) return true
        val n1 = id1.replace("-", "").trim().lowercase()
        val n2 = id2.replace("-", "").trim().lowercase()
        if (n1.isNotEmpty() && n1 == n2) return true
        val resolver = resolverIdentidad ?: return false
        val ik1 = resolver.ikDe(id1)
        val ik2 = resolver.ikDe(id2)
        if (ik1 != null && ik1.equals(id2, ignoreCase = true)) return true
        if (ik2 != null && ik2.equals(id1, ignoreCase = true)) return true
        val usuario1 = resolver.usuarioDe(id1)
        val usuario2 = resolver.usuarioDe(id2)
        return (usuario1 != null && usuario1.equals(id2, ignoreCase = true)) ||
            (usuario2 != null && usuario2.equals(id1, ignoreCase = true))
    }

    private fun solicitarClaveIdent(destId: String) {
        val mesh = router ?: return
        scope.launch {
            val solicitud = PaqueteMesh(
                id = "ident-req-${UUID.randomUUID()}",
                chatId = ProtocoloCanalesMesh.CANAL_IDENT_SYNC,
                remitenteId = usuarioId,
                destinatarioId = destId,
                contenido = "[IDENT_REQ:$destId:$usuarioId]",
                timestamp = System.currentTimeMillis()
            )
            if (!mesh.enviarADestino(destId, solicitud)) mesh.reenviar(solicitud)
        }
    }
}

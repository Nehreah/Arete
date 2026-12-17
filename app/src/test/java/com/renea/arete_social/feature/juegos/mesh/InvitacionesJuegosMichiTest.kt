package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.data.mesh.RouterFalso
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.integration.mesh.modoInvitacionCoop
import com.renea.arete_social.feature.ahorcado.integration.mesh.modoInvitacionDuelo
import com.renea.arete_social.feature.ahorcado.match.AH_PROTOCOL_VERSION
import com.renea.arete_social.feature.ahorcado.match.AHORCADO_GAME_ID
import com.renea.arete_social.feature.ahorcado.match.AhCodec
import com.renea.arete_social.feature.ahorcado.match.AhEnvelope
import com.renea.arete_social.feature.ahorcado.match.AhType
import com.renea.arete_social.feature.ahorcado.match.CoopConfig
import com.renea.arete_social.feature.ahorcado.match.DueloConfig
import com.renea.arete_social.feature.ahorcado.match.DueloTimings
import com.renea.arete_social.feature.juegos.JuegoMichiId
import com.renea.arete_social.feature.miausnake.integration.mesh.modoInvitacionSnake
import com.renea.arete_social.feature.miausnake.match.LeftReason
import com.renea.arete_social.feature.miausnake.match.MATCH_GAME_ID
import com.renea.arete_social.feature.miausnake.match.MATCH_PROTOCOL_VERSION
import com.renea.arete_social.feature.miausnake.match.MatchCodec
import com.renea.arete_social.feature.miausnake.match.MatchEnvelope
import com.renea.arete_social.feature.miausnake.match.MatchType
import com.renea.arete_social.lectoresInvitacionesMichi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InvitacionesJuegosMichiTest {
    @Test
    fun `los lectores de produccion usan canales registrados en mesh`() {
        assertTrue(lectoresInvitacionesMichi.keys.all(ProtocoloCanalesMesh::esCanalJuegoMichi))
    }

    @Test
    fun `reconoce Snake duelo y cooperativo y descarta avisos vencidos o ajenos`() {
        val ahora = 1_000_000L
        val duelo = ahorcado(ahora, DueloConfig(7, Bolsa.P1, "abcd", "Ana").encode())
        val coop = ahorcado(ahora, CoopConfig(7, Bolsa.F1, "abcd", "Ana").encode())
        fun modo(paquete: PaqueteMesh): ModoInvitacionMichi? {
            val lector = lectoresInvitacionesMichi.getValue(paquete.chatId)
            return (avisoDeJuego(lector, paquete, "yo", ahora) as? AvisoInvitacionMichi.Nueva)?.modo
        }

        assertEquals(modoInvitacionSnake, modo(snake("m1")))
        assertEquals(modoInvitacionDuelo, modo(duelo))
        assertEquals(modoInvitacionCoop, modo(coop))
        assertNull(modo(snake("m2").copy(destinatarioId = "otro")))
        assertNull(modo(snake("m3").copy(firma = null)))
        assertNull(modo(snake("m4").copy(remitenteId = "otro")))
        assertNull(modo(ahorcado(ahora - DueloTimings.INVITE_MAX_AGE_MS - 1, "00000007;P1;abcd;Ana")))
    }

    @Test
    fun `escucha sin pantalla y no repite avisos ni arrastra la cuenta cerrada`() = runTest {
        val router = RouterFalso()
        val avisos = mutableListOf<AvisoInvitacionMichi>()
        var limpiar = 0
        val receptor = ReceptorInvitacionesMichi(
            router, lectoresInvitacionesMichi, backgroundScope, bloqueado = { it == "bloqueada" },
            relojMonotono = { 0L }, avisar = { avisos.add(it) }, retirarTodos = { limpiar++ }
        )
        try {
            receptor.iniciar("yo")
            router.entrantes.emit(snake("m1"))
            router.entrantes.emit(snake("m2"))
            router.entrantes.emit(snake("m3", remitente = "bloqueada", sesion = "otra"))
            runCurrent()
            assertEquals(1, avisos.size)
            val id = requireNotNull((avisos.single() as AvisoInvitacionMichi.Nueva).idApertura)
            assertEquals("m1", receptor.consultar(id, "yo")?.paquete?.id)
            assertNull(receptor.consultar(id, "otro"))

            receptor.detener()
            assertNull(receptor.consultar(id, "yo"))
            router.entrantes.emit(snake("m4", sesion = "nueva"))
            runCurrent()
            assertEquals(1, avisos.size)
            assertEquals(2, limpiar)

            receptor.iniciar("otro")
            router.entrantes.emit(snake("m5"))
            router.entrantes.emit(snake("m6").copy(destinatarioId = "otro"))
            runCurrent()
            assertEquals(2, avisos.size)
        } finally {
            receptor.detener()
        }
    }

    @Test
    fun `un aviso no permite abrir un reto cancelado o vencido`() = runTest {
        val router = RouterFalso()
        val avisos = mutableListOf<AvisoInvitacionMichi>()
        var ahora = 0L
        val receptor = ReceptorInvitacionesMichi(
            router, lectoresInvitacionesMichi, backgroundScope, bloqueado = { false },
            relojMonotono = { ahora }, avisar = { avisos.add(it) }, retirarTodos = {}
        )
        try {
            receptor.iniciar("yo")
            router.entrantes.emit(snake("m1"))
            runCurrent()
            val id = requireNotNull((avisos.single() as AvisoInvitacionMichi.Nueva).idApertura)
            val salida = MatchEnvelope(
                MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, "sesion", "ana", "m2", 1, 0,
                MatchType.PLAYER_LEFT, LeftReason.CANCELLED.wire
            )
            router.entrantes.emit(paquete("m2", "ana", ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH, MatchCodec.encode(salida)))
            runCurrent()
            assertNull(receptor.consultar(id, "yo"))

            router.entrantes.emit(snake("m3", sesion = "otra"))
            runCurrent()
            val idOtra = requireNotNull((avisos.last() as AvisoInvitacionMichi.Nueva).idApertura)
            ahora = DURACION_AVISO_JUEGO_MS
            assertNull(receptor.consultar(idOtra, "yo"))
        } finally {
            receptor.detener()
        }
    }

    @Test
    fun `un juego nuevo recibe y retira avisos con solo registrar su lector`() = runTest {
        val router = RouterFalso()
        val avisos = mutableListOf<AvisoInvitacionMichi>()
        val canal = "juego-prueba"
        val juego = JuegoMichiId(canal)
        var habilitado = true
        val modo = ModoInvitacionMichi(juego, "Juego de prueba") { habilitado }
        val lector = LectorInvitacionMichi { paquete, remitente, _ ->
            val clave = ClaveInvitacionMichi(canal, remitente, "partida")
            when (paquete.contenido) {
                "invitar" -> AvisoInvitacionMichi.Nueva(clave, modo, "Ana")
                "salir" -> AvisoInvitacionMichi.Retirada(clave)
                else -> null
            }
        }
        val receptor = ReceptorInvitacionesMichi(
            router, lectoresInvitacionesMichi + (canal to lector), backgroundScope,
            bloqueado = { false }, relojMonotono = { 0L }, avisar = { avisos.add(it) }, retirarTodos = {}
        )
        receptor.iniciar("yo")
        try {
            val invitacion = paquete("m1", "ana", canal, "invitar")
            router.entrantes.emit(invitacion.copy(firma = null))
            router.entrantes.emit(invitacion.copy(chatId = "sin-registro"))
            router.entrantes.emit(invitacion)
            runCurrent()
            val aviso = avisos.single() as AvisoInvitacionMichi.Nueva
            val id = requireNotNull(aviso.idApertura)
            assertEquals("Juego de prueba", aviso.modo.titulo)
            assertEquals(juego, receptor.consultar(id, "yo")?.modo?.juego)
            assertEquals(invitacion, receptor.consultar(id, "yo")?.paquete)

            habilitado = false
            assertNull(receptor.consultar(id, "yo"))
            router.entrantes.emit(paquete("m2", "ana", canal, "salir"))
            runCurrent()
            assertEquals(AvisoInvitacionMichi.Retirada(aviso.clave), avisos.last())
            habilitado = true
            assertNull(receptor.consultar(id, "yo"))
        } finally {
            receptor.detener()
        }
    }

    private fun snake(id: String, remitente: String = "ana", sesion: String = "sesion"): PaqueteMesh {
        val sobre = MatchEnvelope(
            MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, sesion, remitente, id, 0, 0,
            MatchType.LOBBY_INVITE, "MIAU1-17-M-7F3A9C;Ana"
        )
        return paquete(id, remitente, ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH, MatchCodec.encode(sobre))
    }

    private fun ahorcado(ahora: Long, contenido: String): PaqueteMesh {
        val sobre = AhEnvelope(
            AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, "sesion", "ana", "id", 0, ahora, AhType.INV, contenido
        )
        return paquete("id", "ana", ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH, AhCodec.encode(sobre))
    }

    private fun paquete(id: String, remitente: String, canal: String, contenido: String) = PaqueteMesh(
        id = id, chatId = canal, remitenteId = remitente, destinatarioId = "yo", contenido = contenido,
        ttl = 1, firma = "firma-de-prueba", clavePublicaRemitente = "clave-de-prueba"
    )
}

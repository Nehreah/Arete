package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.feature.ahorcado.integration.mesh.modoInvitacionDuelo
import com.renea.arete_social.feature.miausnake.integration.mesh.modoInvitacionSnake

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificacionesInvitacionesMichiTest {
    @Test
    fun publicaYRetiraUnaNotificacionDeJuegoSinAbrirMichi() = runBlocking {
        val prueba = InstrumentationRegistry.getInstrumentation()
        val contexto = prueba.targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            prueba.uiAutomation.grantRuntimePermission(contexto.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val manager = requireNotNull(contexto.getSystemService(NotificationManager::class.java))
        val clave = ClaveInvitacionMichi("juego", "ana", UUID.randomUUID().toString())
        val otraClave = ClaveInvitacionMichi("juego", "beto", UUID.randomUUID().toString())
        val avisos = NotificacionesInvitacionesMichi(contexto)
        fun presente(reto: ClaveInvitacionMichi) =
            manager.activeNotifications.firstOrNull { it.tag?.endsWith("|${reto.sesion}") == true }

        suspend fun esperar(reto: ClaveInvitacionMichi): Notification =
            withTimeout(5_000) {
                var actual = presente(reto)
                while (actual == null) {
                    delay(50)
                    actual = presente(reto)
                }
                actual.notification
            }

        try {
            avisos.aplicar(AvisoInvitacionMichi.Nueva(clave, modoInvitacionSnake, "Ana", UUID.randomUUID().toString()))
            avisos.aplicar(AvisoInvitacionMichi.Nueva(otraClave, modoInvitacionDuelo, "Beto", UUID.randomUUID().toString()))
            val publicada = esperar(clave)
            val otra = esperar(otraClave)
            assertEquals("Ana te invita a jugar", publicada.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertNotEquals(requireNotNull(publicada.contentIntent), requireNotNull(otra.contentIntent))
            avisos.aplicar(AvisoInvitacionMichi.Retirada(clave))
            withTimeout(5_000) {
                while (presente(clave) != null) delay(50)
            }
            assertEquals(otra.contentIntent, presente(otraClave)?.notification?.contentIntent)
        } finally {
            avisos.aplicar(AvisoInvitacionMichi.Retirada(clave))
            avisos.aplicar(AvisoInvitacionMichi.Retirada(otraClave))
        }
    }
}

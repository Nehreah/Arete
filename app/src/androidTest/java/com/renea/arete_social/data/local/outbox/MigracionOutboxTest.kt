package com.renea.arete_social.data.local.outbox

import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigracionOutboxTest {
    @Test
    fun conservaHistorialYPendientesAlAbrirOutboxV4() = runBlocking {
        val contextoApp = InstrumentationRegistry.getInstrumentation().targetContext
        val nombrePrueba = "outbox-v4-${UUID.randomUUID()}.db"
        val contextoPrueba = object : ContextWrapper(contextoApp) {
            override fun getDatabasePath(name: String) = super.getDatabasePath(nombrePrueba)

            override fun openOrCreateDatabase(
                name: String,
                mode: Int,
                factory: SQLiteDatabase.CursorFactory?
            ) = super.openOrCreateDatabase(nombrePrueba, mode, factory)

            override fun openOrCreateDatabase(
                name: String,
                mode: Int,
                factory: SQLiteDatabase.CursorFactory?,
                errorHandler: DatabaseErrorHandler?
            ) = super.openOrCreateDatabase(nombrePrueba, mode, factory, errorHandler)
        }

        try {
            contextoApp.openOrCreateDatabase(nombrePrueba, 0, null).use { db ->
                crearOutboxV4(db)
                db.execSQL("INSERT INTO mensajes_outbox VALUES ('m1', 'chat', 'ana', 'leo', 'histórico', 1, 'ENVIADO', 1)")
                db.execSQL("INSERT INTO mensajes_outbox VALUES ('m2', 'chat', 'ana', 'leo', 'pendiente', 2, 'PENDIENTE', 3)")
                db.execSQL("INSERT INTO mensajes_outbox VALUES ('m3', 'chat', 'ana', 'leo', 'interrumpido', 3, 'ENVIANDO', 1)")
                db.execSQL("INSERT INTO chats_directos_local VALUES ('chat', 'ana', 'leo', 1)")
                db.execSQL("INSERT INTO paquetes_vistos VALUES ('visto', 1)")
                db.version = 4
            }

            GestorOutboxLocal(contextoPrueba).use { outbox ->
                assertEquals(7, outbox.readableDatabase.version)
                val porId = outbox.obtenerMensajesPorChat("chat").associateBy { it.id }
                assertEquals("histórico", porId.getValue("m1").contenido)
                assertEquals(EstadoEnvioOutbox.ENVIADO, porId.getValue("m1").estado)
                assertEquals(EstadoEnvioOutbox.REQUIERE_ATENCION, porId.getValue("m3").estado)
                val pendiente = outbox.obtenerPendientes("ana", limite = 10).single()
                assertEquals("m2", pendiente.id)
                assertEquals(3, pendiente.intentos)
                assertEquals("leo", outbox.obtenerOtroDeChatDirecto("chat", "ana"))
                assertTrue(outbox.esPaqueteVisto("visto"))

                outbox.guardarMensaje(pendiente.copy(id = "m1", remitenteId = "leo", destinatarioId = "ana"))
                assertEquals("histórico", outbox.obtenerMensajePropio("m1", "ana")?.contenido)
                assertEquals("pendiente", outbox.obtenerMensajePropio("m1", "leo")?.contenido)

                val difusion = MensajeOutbox("m4", "grupo", "paz", contenido = "grupo", timestamp = 4)
                assertTrue(outbox.guardarRecibido(difusion.copy(cuentaLocal = "ana")))
                assertTrue(outbox.guardarRecibido(difusion.copy(cuentaLocal = "leo")))
                assertEquals(1, outbox.obtenerMensajesPorChat("grupo", "ana").size)
                assertTrue(outbox.eliminarConversacion("grupo", null, "ana"))
                assertTrue(outbox.obtenerMensajesPorChat("grupo", "ana").isEmpty())
                assertEquals(1, outbox.obtenerMensajesPorChat("grupo", "leo").size)
            }
        } finally {
            contextoApp.deleteDatabase(nombrePrueba)
        }
    }

    private fun crearOutboxV4(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE mensajes_outbox (
                id TEXT PRIMARY KEY, chat_id TEXT NOT NULL, remitente_id TEXT NOT NULL,
                destinatario_id TEXT, contenido TEXT NOT NULL, timestamp INTEGER NOT NULL,
                estado TEXT NOT NULL DEFAULT 'PENDIENTE', intentos INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_outbox_chat ON mensajes_outbox(chat_id, timestamp)")
        db.execSQL("CREATE INDEX idx_outbox_estado ON mensajes_outbox(estado, timestamp)")
        db.execSQL(
            """
            CREATE TABLE chats_directos_local (
                chat_id TEXT NOT NULL, mi_id TEXT NOT NULL, otro_id TEXT NOT NULL,
                creado_en INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (chat_id, mi_id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE paquetes_vistos (id TEXT PRIMARY KEY, visto_en INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX idx_paquetes_vistos_tiempo ON paquetes_vistos(visto_en)")
    }
}

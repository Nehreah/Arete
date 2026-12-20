package com.renea.arete_social.data.crypto

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.AreteApp
import com.renea.arete_social.data.local.prefs.PreferenciasCifradasFactory
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.FabricaRoomCifrado
import com.renea.arete_social.data.local.room.entity.PeerBitacoraEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MigracionRoomCifradoAndroidTest {
    private val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    private val nombre = "room-prueba-${UUID.randomUUID()}.db"
    private val destino = File(contexto.noBackupFilesDir, nombre)
    private val rutaLegada = contexto.getDatabasePath(nombre)
    private val preferenciasClave
        get() = PreferenciasCifradasFactory.abrir(contexto, "arete_room_clave_v1")

    private fun abrirCifrada(archivo: File = destino) = Room.databaseBuilder(contexto, AppLocalDatabase::class.java, archivo.absolutePath)
        .openHelperFactory(FabricaRoomCifrado(contexto, nombre))
        .build()

    @After
    fun limpiar() {
        contexto.deleteDatabase(nombre)
        contexto.deleteDatabase(destino.absolutePath)
        preferenciasClave.edit().remove(nombre).commit()
    }

    @Test
    fun abreLaBaseDeUnaInstalacionActualizada() = runBlocking<Unit> {
        val texto = InstrumentationRegistry.getArguments().getString("notaMigracion")
        assumeNotNull(texto)
        val app = contexto.applicationContext as AreteApp
        val db = checkNotNull(app.contenedor).localDatabase
        val nota = db.peerSectionDao().getBitacora("par-prueba-actualizacion", "cuenta-prueba-actualizacion").single()
        assertEquals(texto, nota.texto)
        assertFalse(contexto.getDatabasePath(AppLocalDatabase.DB_NAME).exists())
        val copia = File(contexto.noBackupFilesDir, AppLocalDatabase.DB_NAME)
        assertTrue(copia.isFile)
        assertFalse(copia.readText(Charsets.ISO_8859_1).contains(checkNotNull(texto)))
    }

    @Test
    fun reintentaUnaExportacionInterrumpidaYReabreLaCopiaProtegida() = runBlocking<Unit> {
        val datos = PeerBitacoraEntity(
            estadoId = "estado",
            usuarioId = "par",
            texto = "nota-sintetica-${UUID.randomUUID()}",
            cuentaLocal = "cuenta"
        )
        suspend fun comprobarCifrada() {
            val db = abrirCifrada()
            try {
                assertEquals(listOf(datos), db.peerSectionDao().getBitacora("par", "cuenta"))
            } finally {
                db.close()
            }
        }

        val legado = Room.databaseBuilder(contexto, AppLocalDatabase::class.java, nombre)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
        try {
            legado.peerSectionDao().insertOrUpdateBitacora(listOf(datos))
            assertTrue(rutaLegada.exists())
            // Conserva abierta la conexión anterior para que la exportación lea también el WAL.
            assertTrue(contexto.getDatabasePath("$nombre-wal").length() > 32)
            val copiaInterrumpida = File(destino.parentFile, "$nombre.migracion")
            copiaInterrumpida.writeText("exportación incompleta")
            comprobarCifrada()
            assertFalse(copiaInterrumpida.exists())
            assertFalse(rutaLegada.exists())
            assertFalse(destino.readText(Charsets.ISO_8859_1).contains(datos.texto))

            comprobarCifrada()
        } finally {
            legado.close()
        }
    }

    @Test
    fun conservaLaBaseLegadaSiNoCabeLaCopiaCifrada() {
        val ruta = InstrumentationRegistry.getArguments().getString("directorioRoomSinEspacio")
        assumeNotNull(ruta)
        val directorio = File(checkNotNull(ruta)).canonicalFile
        assertEquals(contexto.noBackupFilesDir.canonicalFile, directorio.parentFile)
        val destinoLimitado = File(directorio, nombre)
        val contenido = "prueba de espacio"
        contexto.openOrCreateDatabase(nombre, 0, null).use { db ->
            db.execSQL("CREATE TABLE ejemplo (valor TEXT NOT NULL, relleno BLOB NOT NULL)")
            db.execSQL("INSERT INTO ejemplo VALUES (?, zeroblob(1048576))", arrayOf(contenido))
            db.version = 12
        }
        assertTrue("El volumen de prueba debe ser menor que la base", directorio.usableSpace < rutaLegada.length())

        val cifrada = abrirCifrada(destinoLimitado)
        try {
            val error = assertThrows(SQLiteException::class.java) { cifrada.openHelper.writableDatabase }
            assertTrue(error.message.orEmpty().contains("database or disk is full"))
        } finally {
            cifrada.close()
        }
        assertFalse(destinoLimitado.exists())
        SQLiteDatabase.openDatabase(rutaLegada.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT valor, length(relleno) FROM ejemplo", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(contenido, cursor.getString(0))
                assertEquals(1048576, cursor.getInt(1))
            }
        }
    }

    @Test
    fun conservaLaBaseLegadaSiRoomRechazaElEsquemaExportado() {
        contexto.openOrCreateDatabase(nombre, 0, null).use { db ->
            db.execSQL("CREATE TABLE ejemplo (valor TEXT NOT NULL)")
            db.execSQL("INSERT INTO ejemplo VALUES ('conservar')")
            db.version = 12
        }
        val cifrada = abrirCifrada()
        try {
            assertThrows(IllegalStateException::class.java) { cifrada.openHelper.writableDatabase }
        } finally {
            cifrada.close()
        }
        assertFalse(destino.exists())
        SQLiteDatabase.openDatabase(rutaLegada.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT valor FROM ejemplo", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("conservar", cursor.getString(0))
            }
        }
    }

    @Test
    fun conservaLaBaseCifradaSiFaltaSuClave() {
        val db = abrirCifrada()
        try {
            db.openHelper.writableDatabase
        } finally {
            db.close()
        }
        val clave = checkNotNull(preferenciasClave.getString(nombre, null))
        assertTrue(preferenciasClave.edit().remove(nombre).commit())
        val sinClave = abrirCifrada()
        try {
            assertThrows(IOException::class.java) { sinClave.openHelper.writableDatabase }
            assertTrue(destino.exists())
        } finally {
            sinClave.close()
            assertTrue(preferenciasClave.edit().putString(nombre, clave).commit())
        }
        val recuperada = abrirCifrada()
        try {
            assertTrue(recuperada.openHelper.writableDatabase.isOpen)
        } finally {
            recuperada.close()
        }
    }
}

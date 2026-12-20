package com.renea.arete_social.data.local.room

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.Base64
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.renea.arete_social.data.local.prefs.PreferenciasCifradasFactory
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

class FabricaRoomCifrado(
    private val contexto: Context,
    private val nombreLegado: String
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val ruta = requireNotNull(configuration.name)
        return object : SupportSQLiteOpenHelper {
            private var wal = false
            private var delegado: SQLiteOpenHelper? = null

            override val databaseName: String = ruta

            @Synchronized
            override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
                delegado?.setWriteAheadLoggingEnabled(enabled)
                wal = enabled
            }

            override val writableDatabase: SupportSQLiteDatabase
                @Synchronized get() {
                    delegado?.let { return it.writableDatabase }
                    val destino = File(ruta)
                    System.loadLibrary("sqlcipher")
                    val clave = abrirClave(destino)
                    val exportado = exportarLegado(destino, clave)
                    val helper = crearHelper(configuration, ruta, clave, wal)
                    val db = try {
                        helper.writableDatabase
                    } catch (e: Exception) {
                        helper.close()
                        if (exportado) SQLiteDatabase.deleteDatabase(destino)
                        throw e
                    }
                    delegado = helper
                    if (exportado) retirarLegado()
                    return db
                }

            override val readableDatabase: SupportSQLiteDatabase
                get() = writableDatabase

            @Synchronized
            override fun close() {
                delegado?.close()
                delegado = null
            }
        }
    }

    private fun abrirClave(destino: File): ByteArray {
        val prefs = PreferenciasCifradasFactory.abrir(contexto, "arete_room_clave_v1")
        val clave = prefs.getString(nombreLegado, null) ?: run {
            if (destino.exists()) throw IOException("Falta la clave de la base cifrada.")
            val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
            val codificada = Base64.encodeToString(bytes, Base64.NO_WRAP)
            bytes.fill(0)
            if (!prefs.edit().putString(nombreLegado, codificada).commit()) {
                prefs.edit().remove(nombreLegado).commit()
                throw IOException("No se pudo guardar la clave de la base cifrada.")
            }
            codificada
        }
        return clave.toByteArray(Charsets.US_ASCII)
    }

    private fun exportarLegado(destino: File, clave: ByteArray): Boolean {
        val legado = contexto.getDatabasePath(nombreLegado)
        if (destino.exists() || !legado.exists()) return false
        val temporal = File(destino.parentFile, "${destino.name}.migracion")
        SQLiteDatabase.deleteDatabase(temporal)
        try {
            SQLiteDatabase.openOrCreateDatabase(temporal, clave, null, noBorrarAlFallar).use { db ->
                db.execSQL("ATTACH DATABASE ? AS legado KEY ''", arrayOf(legado.absolutePath))
                val version = db.rawQuery("PRAGMA legado.user_version", emptyArray<String>()).use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getInt(0)
                }
                db.rawQuery("SELECT sqlcipher_export('main', 'legado')", emptyArray<String>()).use { cursor ->
                    check(cursor.moveToFirst())
                }
                db.execSQL("DETACH DATABASE legado")
                db.version = version
            }
            SQLiteDatabase.openDatabase(
                temporal.absolutePath, clave, null, SQLiteDatabase.OPEN_READONLY, noBorrarAlFallar, null
            ).use { db ->
                db.rawQuery("PRAGMA quick_check", emptyArray<String>()).use { cursor ->
                    if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                        throw IOException("La copia cifrada de Room no superó la comprobación de integridad.")
                    }
                }
            }
            RandomAccessFile(temporal, "rw").use { it.fd.sync() }
            Files.move(temporal.toPath(), destino.toPath(), StandardCopyOption.ATOMIC_MOVE)
            val directorio = Os.open(destino.parent, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(directorio)
            } finally {
                Os.close(directorio)
            }
            return true
        } finally {
            SQLiteDatabase.deleteDatabase(temporal)
        }
    }

    private fun crearHelper(
        configuracion: SupportSQLiteOpenHelper.Configuration,
        ruta: String,
        clave: ByteArray,
        wal: Boolean
    ): SQLiteOpenHelper = object : SQLiteOpenHelper(
        contexto, ruta, clave, null, configuracion.callback.version, 0, noBorrarAlFallar, null, wal
    ) {
        override fun onConfigure(db: SQLiteDatabase) = configuracion.callback.onConfigure(db)
        override fun onCreate(db: SQLiteDatabase) = configuracion.callback.onCreate(db)
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
            configuracion.callback.onUpgrade(db, oldVersion, newVersion)
        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
            configuracion.callback.onDowngrade(db, oldVersion, newVersion)
        override fun onOpen(db: SQLiteDatabase) = configuracion.callback.onOpen(db)
    }

    private fun retirarLegado() {
        if (!contexto.deleteDatabase(nombreLegado)) {
            Log.w("FabricaRoomCifrado", "No se pudo retirar la base legada tras verificar la copia.")
        }
    }

    private companion object {
        val noBorrarAlFallar = DatabaseErrorHandler { _, error -> throw error }
    }
}

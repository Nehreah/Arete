package com.renea.arete_social.data.local.outbox

import com.renea.arete_social.domain.repository.CambiosChatsDirectos

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

private const val TAG = "GestorOutboxLocal"
private const val DB_NAME = "antired_outbox.db"
private const val DB_VERSION = 7
private const val TABLA_OUTBOX = "mensajes_outbox"
private const val TABLA_DIRECTOS = "chats_directos_local"
private const val TABLA_PAQUETES_VISTOS = "paquetes_vistos"
private const val TABLA_REPLICAS_GRUPO = "replicas_grupo"

/** Máximo de reintentos hacia la red Mesh antes de dejar de insistir con un mensaje. */
const val MAX_INTENTOS_OUTBOX = 20

/**
 * Cola de salida + historial local de mensajes (SQLite).
 */
class GestorOutboxLocal(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION), CambiosChatsDirectos {

    private val _outboxCambios = MutableStateFlow(System.currentTimeMillis())
    override val outboxCambios: Flow<Long> = _outboxCambios.asStateFlow()
    @Volatile
    private var ultimaPurgaVistosMs: Long = 0L

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLA_OUTBOX (
                id TEXT NOT NULL,
                chat_id TEXT NOT NULL,
                remitente_id TEXT NOT NULL,
                destinatario_id TEXT,
                contenido TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                estado TEXT NOT NULL DEFAULT 'PENDIENTE',
                intentos INTEGER NOT NULL DEFAULT 0,
                proximo_intento INTEGER NOT NULL DEFAULT 0,
                cuenta_local TEXT NOT NULL DEFAULT '',
                PRIMARY KEY (cuenta_local, remitente_id, id)
            )
            """.trimIndent()
        )
        crearIndices(db)
        crearTablaDirectos(db)
        crearTablaPaquetesVistos(db)
        crearTablaReplicasGrupo(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            crearIndices(db)
            crearTablaDirectos(db)
        }
        if (oldVersion < 3) {
            val columnExists = runCatching {
                db.rawQuery("PRAGMA table_info($TABLA_DIRECTOS)", null).use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    var exists = false
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0 && cursor.getString(nameIdx) == "creado_en") {
                            exists = true
                            break
                        }
                    }
                    exists
                }
            }.getOrDefault(false)

            if (!columnExists) {
                db.execSQL("ALTER TABLE $TABLA_DIRECTOS ADD COLUMN creado_en INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE $TABLA_DIRECTOS SET creado_en = ${System.currentTimeMillis()}")
            }
        }
        if (oldVersion < 4) {
            crearTablaPaquetesVistos(db)
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE $TABLA_OUTBOX RENAME TO mensajes_outbox_anterior")
            db.execSQL("DROP INDEX IF EXISTS idx_outbox_chat")
            db.execSQL("DROP INDEX IF EXISTS idx_outbox_estado")
            onCreate(db)
            val proximoIntento = if (oldVersion >= 5) "proximo_intento" else "0"
            // El historial grupal legado no registra a quién pertenecía la copia recibida.
            // Solo se puede atribuir con certeza al autor; no se asigna a la sesión abierta al migrar.
            db.execSQL(
                """INSERT INTO $TABLA_OUTBOX (id, chat_id, remitente_id, destinatario_id, contenido, timestamp, estado, intentos, proximo_intento, cuenta_local)
                    SELECT id, chat_id, remitente_id, destinatario_id, contenido, timestamp, estado, intentos,
                        $proximoIntento, CASE WHEN destinatario_id IS NULL THEN remitente_id ELSE '' END
                    FROM mensajes_outbox_anterior"""
            )
            db.execSQL(
                "UPDATE $TABLA_OUTBOX SET estado = 'REQUIERE_ATENCION' WHERE estado = 'ENVIANDO' OR (estado = 'PENDIENTE' AND intentos >= $MAX_INTENTOS_OUTBOX)"
            )
            db.execSQL("DROP TABLE mensajes_outbox_anterior")
        }
        if (oldVersion == 6) crearTablaReplicasGrupo(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Log.w(TAG, "onDowngrade detectado de v$oldVersion a v$newVersion. Verificando integridad de tablas críticas.")
        crearIndices(db)
        crearTablaDirectos(db)
        crearTablaPaquetesVistos(db)
    }

    private fun crearTablaPaquetesVistos(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLA_PAQUETES_VISTOS (
                id TEXT PRIMARY KEY,
                visto_en INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_paquetes_vistos_tiempo ON $TABLA_PAQUETES_VISTOS(visto_en)")
    }

    private fun crearTablaReplicasGrupo(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLA_REPLICAS_GRUPO (
                cuenta TEXT NOT NULL,
                id_mensaje TEXT NOT NULL,
                destino TEXT NOT NULL,
                pendiente INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (cuenta, id_mensaje, destino),
                FOREIGN KEY (cuenta, cuenta, id_mensaje)
                    REFERENCES $TABLA_OUTBOX (cuenta_local, remitente_id, id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    private fun crearTablaDirectos(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLA_DIRECTOS (
                chat_id TEXT NOT NULL,
                mi_id TEXT NOT NULL,
                otro_id TEXT NOT NULL,
                creado_en INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (chat_id, mi_id)
            )
            """.trimIndent()
        )
    }

    private fun crearIndices(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_outbox_chat ON $TABLA_OUTBOX(chat_id, timestamp)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_outbox_estado ON $TABLA_OUTBOX(estado, timestamp)")
    }

    private fun notificarCambio() {
        _outboxCambios.value = System.nanoTime()
    }

    private fun ContentValues.desde(msg: MensajeOutbox) = apply {
        put("id", msg.id)
        put("chat_id", msg.chatId)
        put("remitente_id", msg.remitenteId)
        put("destinatario_id", msg.destinatarioId)
        put("contenido", msg.contenido)
        put("timestamp", msg.timestamp)
        put("estado", msg.estado.name)
        put("intentos", msg.intentos)
        put("cuenta_local", cuentaDe(msg))
    }

    private fun cuentaDe(msg: MensajeOutbox): String =
        if (msg.destinatarioId == null) msg.cuentaLocal.ifBlank { msg.remitenteId } else ""

    private fun Cursor.aMensaje() = MensajeOutbox(
        id = getString(getColumnIndexOrThrow("id")),
        chatId = getString(getColumnIndexOrThrow("chat_id")),
        remitenteId = getString(getColumnIndexOrThrow("remitente_id")),
        destinatarioId = getString(getColumnIndexOrThrow("destinatario_id")),
        contenido = getString(getColumnIndexOrThrow("contenido")),
        timestamp = getLong(getColumnIndexOrThrow("timestamp")),
        estado = runCatching { EstadoEnvioOutbox.valueOf(getString(getColumnIndexOrThrow("estado"))) }
            .getOrDefault(EstadoEnvioOutbox.PENDIENTE),
        intentos = getInt(getColumnIndexOrThrow("intentos")),
        cuentaLocal = getString(getColumnIndexOrThrow("cuenta_local"))
    )

    private fun consultar(
        seleccion: String?,
        args: Array<String>?,
        orden: String = "timestamp ASC",
        limite: String? = null
    ): List<MensajeOutbox> {
        val lista = mutableListOf<MensajeOutbox>()
        try {
            readableDatabase.query(TABLA_OUTBOX, null, seleccion, args, null, null, orden, limite).use { c ->
                while (c.moveToNext()) lista.add(c.aMensaje())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo outbox ($seleccion): ${e.message}", e)
        }
        return lista
    }

    /** Guarda un mensaje propio antes de permitir que salga por cualquier transporte. */
    suspend fun guardarMensaje(msg: MensajeOutbox): Unit = withContext(Dispatchers.IO) {
        writableDatabase.insertOrThrow(TABLA_OUTBOX, null, ContentValues().desde(msg))
        notificarCambio()
    }

    /**
     * Guarda un mensaje RECIBIDO (Mesh / Wi-Fi). Si el id ya existe NO lo toca.
     * @return true si se insertó una fila nueva.
     */
    suspend fun guardarRecibido(msg: MensajeOutbox): Boolean = withContext(Dispatchers.IO) {
        val fila = writableDatabase.insertWithOnConflict(
            TABLA_OUTBOX, null,
            ContentValues().desde(msg.copy(estado = EstadoEnvioOutbox.ENVIADO)),
            SQLiteDatabase.CONFLICT_IGNORE
        )
        if (fila != -1L) notificarCambio()
        fila != -1L
    }

    internal suspend fun coincideGrupoGuardado(msg: MensajeOutbox): Boolean = withContext(Dispatchers.IO) {
        readableDatabase.query(
            TABLA_OUTBOX, arrayOf("id"),
            "cuenta_local = ? AND remitente_id = ? AND id = ? AND chat_id = ? AND destinatario_id IS NULL AND contenido = ?",
            arrayOf(cuentaDe(msg), msg.remitenteId, msg.id, msg.chatId, msg.contenido),
            null, null, null, "1"
        ).use { it.moveToFirst() }
    }

    private val replicaPendiente = """
        EXISTS (SELECT 1 FROM $TABLA_REPLICAS_GRUPO r
            WHERE r.cuenta = $TABLA_OUTBOX.cuenta_local AND r.cuenta = $TABLA_OUTBOX.remitente_id
            AND r.id_mensaje = $TABLA_OUTBOX.id AND r.pendiente = 1)
        """.trimIndent()

    suspend fun obtenerPendientes(miId: String, limite: Int, destinatario: String? = null): List<MensajeOutbox> =
        withContext(Dispatchers.IO) {
            val filtroDestinatario = if (destinatario == null) "" else "AND destinatario_id = ? COLLATE NOCASE"
            consultar(
                """
                remitente_id = ? AND cuenta_local IN ('', ?) AND proximo_intento <= ? AND (
                    estado IN ('PENDIENTE', 'ACEPTADO_POR_ENLACE', 'PUBLICADO_POR_ENLACE')
                    OR (estado = 'REPLICADO' AND $replicaPendiente)
                )
                $filtroDestinatario
                """.trimIndent(),
                (listOf(miId, miId, System.currentTimeMillis().toString()) + listOfNotNull(destinatario)).toTypedArray(),
                orden = "proximo_intento ASC, timestamp ASC, id ASC",
                limite = limite.toString()
            )
        }

    /**
     * Devuelve el menor `proximo_intento` de los mensajes aún pendientes de salida, o `null`
     * si no hay nada que reintentar. Permite despertar al drenador justo en la fecha debida
     * en lugar de sondear cada pocos segundos.
     */
    suspend fun proximoVencimientoOutbox(miId: String): Long? = withContext(Dispatchers.IO) {
        try {
            readableDatabase.rawQuery(
                """
                SELECT MIN(proximo_intento) FROM $TABLA_OUTBOX
                WHERE remitente_id = ? AND cuenta_local IN ('', ?) AND (
                    estado IN ('PENDIENTE', 'ACEPTADO_POR_ENLACE', 'PUBLICADO_POR_ENLACE')
                    OR (estado = 'REPLICADO' AND $replicaPendiente)
                )
                """.trimIndent(),
                arrayOf(miId, miId)
            ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
        } catch (e: Exception) {
            Log.e(TAG, "Error consultando próximo vencimiento del outbox: ${e.message}", e)
            null
        }
    }

    internal suspend fun prepararDestinosGrupo(miId: String, id: String, destinos: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                if (leerDestinosGrupo(db, miId, id, soloPendientes = false).isEmpty()) {
                    for (destino in destinos) {
                        db.insertOrThrow(TABLA_REPLICAS_GRUPO, null, ContentValues().apply {
                            put("cuenta", miId)
                            put("id_mensaje", id)
                            put("destino", destino)
                        })
                    }
                }
                val pendientes = leerDestinosGrupo(db, miId, id, soloPendientes = true)
                db.setTransactionSuccessful()
                pendientes
            } finally {
                db.endTransaction()
            }
        }

    private fun leerDestinosGrupo(db: SQLiteDatabase, miId: String, id: String, soloPendientes: Boolean): List<String> {
        val filtro = "cuenta = ? AND id_mensaje = ?" + if (soloPendientes) " AND pendiente = 1" else ""
        return db.query(TABLA_REPLICAS_GRUPO, arrayOf("destino"), filtro, arrayOf(miId, id), null, null, null)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    internal suspend fun cerrarDestinoGrupo(miId: String, id: String, destino: String, chatId: String?) =
        withContext(Dispatchers.IO) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                val cambio = db.update(
                    TABLA_REPLICAS_GRUPO, ContentValues().apply { put("pendiente", 0) },
                    "cuenta = ? AND id_mensaje = ? AND destino = ? AND pendiente = 1", arrayOf(miId, id, destino)
                ) > 0
                if (chatId != null && cambio) confirmarReplicacionGrupo(db, id, miId, chatId)
                db.setTransactionSuccessful()
                cambio
            } finally {
                db.endTransaction()
                notificarCambio()
            }
        }

    /** El mensaje y su clave única se confirman en la misma fila, antes del recibo de aplicación. */
    enum class RecepcionDirecta { NUEVO, YA_GUARDADO, CONFLICTO }

    suspend fun confirmarRecepcionDirecta(msg: MensajeOutbox, miId: String): RecepcionDirecta = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        val resultado = try {
            val insertado = db.insertWithOnConflict(
                TABLA_OUTBOX, null, ContentValues().desde(msg.copy(estado = EstadoEnvioOutbox.ENTREGADO)),
                SQLiteDatabase.CONFLICT_IGNORE
            ) != -1L
            val coincide = insertado || db.query(
                TABLA_OUTBOX, arrayOf("id"),
                "remitente_id = ? AND id = ? AND destinatario_id = ? AND contenido = ?",
                arrayOf(msg.remitenteId, msg.id, requireNotNull(msg.destinatarioId), msg.contenido),
                null, null, null, "1"
            ).use { it.moveToFirst() }
            if (coincide) {
                val chat = ContentValues().apply {
                    put("chat_id", msg.chatId)
                    put("mi_id", miId)
                    put("otro_id", msg.remitenteId)
                    put("creado_en", System.currentTimeMillis())
                }
                db.insertWithOnConflict(TABLA_DIRECTOS, null, chat, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
            when {
                insertado -> RecepcionDirecta.NUEVO
                coincide -> RecepcionDirecta.YA_GUARDADO
                else -> RecepcionDirecta.CONFLICTO
            }
        } finally {
            db.endTransaction()
        }
        if (resultado == RecepcionDirecta.NUEVO) notificarCambio()
        resultado
    }

    suspend fun obtenerMensajePropio(id: String, miId: String): MensajeOutbox? = withContext(Dispatchers.IO) {
        consultar("id = ? AND remitente_id = ?", arrayOf(id, miId), limite = "1").firstOrNull()
    }

    suspend fun confirmarEntrega(id: String, miId: String, destino: String): Boolean = withContext(Dispatchers.IO) {
        val cambios = writableDatabase.update(
            TABLA_OUTBOX, ContentValues().apply { put("estado", EstadoEnvioOutbox.ENTREGADO.name) },
            "id = ? AND remitente_id = ? AND destinatario_id = ?",
            arrayOf(id, miId, destino)
        )
        if (cambios > 0) notificarCambio()
        cambios > 0
    }

    /** Marca un mensaje grupal propio como replicado al recibir confirmación duradera de al menos un par. */
    suspend fun confirmarReplicacionGrupo(id: String, miId: String, chatId: String): Boolean = withContext(Dispatchers.IO) {
        val cambios = confirmarReplicacionGrupo(writableDatabase, id, miId, chatId)
        if (cambios) notificarCambio()
        cambios
    }

    private fun confirmarReplicacionGrupo(db: SQLiteDatabase, id: String, miId: String, chatId: String): Boolean =
        db.update(
            TABLA_OUTBOX, ContentValues().apply { put("estado", EstadoEnvioOutbox.REPLICADO.name) },
            "id = ? AND remitente_id = ? AND chat_id = ? AND destinatario_id IS NULL AND estado IN (?, ?, ?)",
            arrayOf(
                id,
                miId,
                chatId,
                EstadoEnvioOutbox.PENDIENTE.name,
                EstadoEnvioOutbox.ACEPTADO_POR_ENLACE.name,
                EstadoEnvioOutbox.PUBLICADO_POR_ENLACE.name
            )
        ) > 0

    suspend fun registrarIntento(msg: MensajeOutbox, aceptado: Boolean, grupoRestringido: Boolean = false): Unit = withContext(Dispatchers.IO) {
        val intentos = msg.intentos + 1
        val baseMs = minOf(2_000L shl msg.intentos.coerceIn(0, 8), 5 * 60_000L)
        val esperaMs = baseMs - kotlin.random.Random.nextLong(baseMs / 4)
        val estado = when {
            msg.estado == EstadoEnvioOutbox.REPLICADO -> EstadoEnvioOutbox.REPLICADO
            !grupoRestringido && intentos >= MAX_INTENTOS_OUTBOX -> EstadoEnvioOutbox.REQUIERE_ATENCION
            msg.destinatarioId == null && (aceptado || msg.estado == EstadoEnvioOutbox.PUBLICADO_POR_ENLACE) ->
                EstadoEnvioOutbox.PUBLICADO_POR_ENLACE
            aceptado || msg.estado == EstadoEnvioOutbox.ACEPTADO_POR_ENLACE -> EstadoEnvioOutbox.ACEPTADO_POR_ENLACE
            else -> EstadoEnvioOutbox.PENDIENTE
        }
        val cambios = writableDatabase.update(
            TABLA_OUTBOX, ContentValues().apply {
                put("estado", estado.name)
                put("intentos", intentos)
                put("proximo_intento", System.currentTimeMillis() + esperaMs)
            },
            "id = ? AND remitente_id = ? AND cuenta_local = ? AND estado = ? AND intentos = ?",
            arrayOf(msg.id, msg.remitenteId, cuentaDe(msg), msg.estado.name, msg.intentos.toString())
        )
        if (cambios > 0 && estado != msg.estado) notificarCambio()
    }

    suspend fun marcarIncompatible(msg: MensajeOutbox): Unit = withContext(Dispatchers.IO) {
        val cambios = writableDatabase.update(
            TABLA_OUTBOX, ContentValues().apply { put("estado", EstadoEnvioOutbox.REQUIERE_ATENCION.name) },
            "id = ? AND remitente_id = ? AND cuenta_local = ? AND estado IN ('PENDIENTE', 'ACEPTADO_POR_ENLACE', 'PUBLICADO_POR_ENLACE')",
            arrayOf(msg.id, msg.remitenteId, cuentaDe(msg))
        )
        if (cambios > 0) notificarCambio()
    }

    suspend fun obtenerMensajesPorChat(chatId: String): List<MensajeOutbox> =
        withContext(Dispatchers.IO) { consultar("chat_id = ?", arrayOf(chatId)) }

    suspend fun obtenerMensajesPorChat(chatId: String, miId: String): List<MensajeOutbox> =
        withContext(Dispatchers.IO) {
            consultar(
                "chat_id = ? AND (destinatario_id IS NOT NULL OR cuenta_local = ?)",
                arrayOf(chatId, miId)
            )
        }

    suspend fun obtenerMensajesDirectosDeUsuario(miId: String): List<MensajeOutbox> =
        withContext(Dispatchers.IO) {
            consultar(
                "destinatario_id IS NOT NULL AND (remitente_id = ? OR destinatario_id = ?) AND cuenta_local IN ('', ?)",
                arrayOf(miId, miId, miId)
            )
        }

    suspend fun obtenerTodosLosMensajes(): List<MensajeOutbox> =
        withContext(Dispatchers.IO) { consultar(null, null) }

    /**
     * Devuelve el "otro" participante de un chat directo a partir del historial local.
     * Solo mira filas con destinatario_id != null: los mensajes de grupo/sala se guardan con
     * destinatario NULL, así que un chat grupal NUNCA se confunde con un DM.
     */
    suspend fun obtenerDestinatarioDirecto(chatId: String, miId: String): String? =
        withContext(Dispatchers.IO) {
            consultar("chat_id = ? AND destinatario_id IS NOT NULL", arrayOf(chatId))
                .firstNotNullOfOrNull { m ->
                    if (m.remitenteId == miId) m.destinatarioId?.takeIf { it != miId }
                    else m.remitenteId.takeIf { m.destinatarioId == miId }
                }
        }

    /**
     * Registra la asociación chatId → otroId para un chat directo.
     *
     * H-04: si ya existe un mapeo distinto para ese (chatId, miId), lo conserva
     * y descarta el nuevo. Solo se reemplaza cuando el llamador lo indica
     * explícitamente (p.ej. flujos locales de confianza como abrir un DM propio).
     */
    suspend fun registrarChatDirecto(
        chatId: String,
        miId: String,
        otroId: String,
        permitirReemplazo: Boolean = false   // H-04: false por defecto; solo true en flujos locales
    ): Unit = withContext(Dispatchers.IO) {
            if (chatId.isBlank() || miId.isBlank() || otroId.isBlank() || miId == otroId) return@withContext
            try {
                val db = writableDatabase
                val previo = db.query(
                    TABLA_DIRECTOS, arrayOf("otro_id"), "chat_id = ? AND mi_id = ?",
                    arrayOf(chatId, miId), null, null, null, "1"
                ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

                if (previo == otroId) return@withContext      // ya correcto, nada que hacer
                if (previo != null && !permitirReemplazo) {   // H-04: proteger mapeo existente
                    Log.w(TAG, "H-04: Intento de reasignar chat $chatId de '$previo' a '$otroId' rechazado.")
                    return@withContext
                }

                val cv = ContentValues().apply {
                    put("chat_id", chatId)
                    put("mi_id", miId)
                    put("otro_id", otroId)
                    put("creado_en", System.currentTimeMillis())
                }
                db.insertWithOnConflict(
                    TABLA_DIRECTOS, null, cv,
                    if (permitirReemplazo) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE
                )
                // Un chat nuevo debe aparecer en "Activos" sin esperar a que llegue un mensaje.
                notificarCambio()
            } catch (e: Exception) {
                Log.e(TAG, "Error registrando chat directo $chatId: ${e.message}", e)
            }
        }


    suspend fun obtenerOtroDeChatDirecto(chatId: String, miId: String): String? =
        withContext(Dispatchers.IO) {
            try {
                readableDatabase.query(
                    TABLA_DIRECTOS, arrayOf("otro_id"), "chat_id = ? AND mi_id = ?",
                    arrayOf(chatId, miId), null, null, null, "1"
                ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            } catch (e: Exception) {
                Log.e(TAG, "Error leyendo chat directo $chatId: ${e.message}", e)
                null
            }
        }

    /** chatId -> otroId para todos los DMs conocidos localmente de [miId]. */
    suspend fun obtenerChatsDirectosLocales(miId: String): Map<String, String> =
        withContext(Dispatchers.IO) {
            val mapa = mutableMapOf<String, String>()
            try {
                readableDatabase.query(
                    TABLA_DIRECTOS, arrayOf("chat_id", "otro_id"), "mi_id = ?",
                    arrayOf(miId), null, null, null
                ).use { c -> while (c.moveToNext()) mapa[c.getString(0)] = c.getString(1) }
            } catch (e: Exception) {
                Log.e(TAG, "Error listando chats directos: ${e.message}", e)
            }
            mapa
        }

    /** chatId -> timestamp de creación de DMs conocidos localmente de [miId]. */
    override suspend fun obtenerChatsDirectosConTimestamp(miId: String): Map<String, Long> =
        withContext(Dispatchers.IO) {
            val mapa = mutableMapOf<String, Long>()
            try {
                readableDatabase.query(
                    TABLA_DIRECTOS, arrayOf("chat_id", "creado_en"), "mi_id = ?",
                    arrayOf(miId), null, null, null
                ).use { c -> while (c.moveToNext()) mapa[c.getString(0)] = c.getLong(1) }
            } catch (e: Exception) {
                Log.e(TAG, "Error listando timestamps de chats directos: ${e.message}", e)
            }
            mapa
        }

    suspend fun purgarAntiguos(maxHoras: Long = 48): Unit = withContext(Dispatchers.IO) {
        aplicarRetencionYCuotas(maxHorasConfirmados = maxHoras, maxPorChat = Int.MAX_VALUE, maxTotal = Int.MAX_VALUE)
    }

    /**
     * Aplica retención temporal y cuotas de almacenamiento al historial confirmado sin perder
     * nunca mensajes offline todavía pendientes de entrega (`PENDIENTE`, `ACEPTADO_POR_ENLACE`).
     */
    suspend fun aplicarRetencionYCuotas(
        ahoraMs: Long = System.currentTimeMillis(),
        maxHorasConfirmados: Long = 168L,
        maxPorChat: Int = 500,
        maxTotal: Int = 5_000
    ): Int = withContext(Dispatchers.IO) {
        var totalBorradas = 0
        try {
            val db = writableDatabase
            val historialPurgable = "estado IN ('ENVIADO', 'ENTREGADO', 'REPLICADO', 'REQUIERE_ATENCION') AND NOT ($replicaPendiente)"
            val limiteMs = ahoraMs - (maxHorasConfirmados * 3_600_000L)
            db.beginTransaction()
            try {
                totalBorradas += db.delete(
                    TABLA_OUTBOX,
                    "timestamp < ? AND $historialPurgable",
                    arrayOf(limiteMs.toString())
                )
                if (maxPorChat in 1 until Int.MAX_VALUE) {
                    val excedidos = mutableListOf<Pair<String, String>>()
                    db.rawQuery(
                        """
                        SELECT cuenta_local, chat_id FROM $TABLA_OUTBOX
                        WHERE $historialPurgable
                        GROUP BY cuenta_local, chat_id
                        HAVING COUNT(*) > ?
                        """.trimIndent(),
                        arrayOf(maxPorChat.toString())
                    ).use { c ->
                        while (c.moveToNext()) {
                            excedidos += c.getString(0) to c.getString(1)
                        }
                    }
                    for ((cuenta, chat) in excedidos) {
                        totalBorradas += db.delete(
                            TABLA_OUTBOX,
                            """
                            cuenta_local = ? AND chat_id = ? AND $historialPurgable
                            AND rowid NOT IN (
                                SELECT rowid FROM $TABLA_OUTBOX
                                WHERE cuenta_local = ? AND chat_id = ? AND $historialPurgable
                                ORDER BY timestamp DESC, rowid DESC LIMIT $maxPorChat
                            )
                            """.trimIndent(),
                            arrayOf(cuenta, chat, cuenta, chat)
                        )
                    }
                }
                if (maxTotal in 1 until Int.MAX_VALUE) {
                    totalBorradas += db.delete(
                        TABLA_OUTBOX,
                        """
                        $historialPurgable
                        AND rowid NOT IN (
                            SELECT rowid FROM $TABLA_OUTBOX
                            WHERE $historialPurgable
                            ORDER BY timestamp DESC, rowid DESC LIMIT $maxTotal
                        )
                        """.trimIndent(),
                        null
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (totalBorradas > 0) notificarCambio()
        } catch (e: Exception) {
            Log.e(TAG, "Error aplicando retención y cuotas en outbox: ${e.message}", e)
        }
        totalBorradas
    }

    /** Elimina un mensaje específico de la outbox local por su id. */
    suspend fun eliminarMensaje(id: String, miId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val borradas = writableDatabase.delete(
                TABLA_OUTBOX, "id = ? AND remitente_id = ? AND cuenta_local IN ('', ?)", arrayOf(id, miId, miId)
            )
            if (borradas > 0) notificarCambio()
            borradas > 0
        } catch (e: Exception) {
            Log.e(TAG, "Error eliminando mensaje $id de outbox: ${e.message}", e)
            false
        }
    }

    /** Elimina todos los mensajes e historial de un chat o conversación local. */
    suspend fun eliminarConversacion(chatId: String, chatIdAlternativo: String?, miId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val db = writableDatabase
            val chatsABorrar = listOfNotNull(chatId, chatIdAlternativo).distinct()
            var borradas = 0
            db.beginTransaction()
            try {
                for (c in chatsABorrar) {
                    borradas += db.delete(
                        TABLA_OUTBOX,
                        "chat_id = ? AND (cuenta_local = ? OR (cuenta_local = '' AND (remitente_id = ? OR destinatario_id = ?)))",
                        arrayOf(c, miId, miId, miId)
                    )
                    borradas += db.delete(TABLA_DIRECTOS, "chat_id = ? AND mi_id = ?", arrayOf(c, miId))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (borradas > 0) notificarCambio()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error eliminando conversación $chatId: ${e.message}", e)
            false
        }
    }

    /**
     * Borra localmente todo rastro de un usuario bloqueado: mensajes enviados/recibidos,
     * conversaciones directas asociadas y destinos de réplica pendientes.
     */
    suspend fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int = withContext(Dispatchers.IO) {
        val db = writableDatabase
        var borradas = 0
        try {
            val filasOutbox = mutableListOf<Long>()
            db.query(
                TABLA_OUTBOX,
                arrayOf("rowid", "remitente_id", "destinatario_id", "cuenta_local"),
                null, null, null, null, null
            ).use { c ->
                while (c.moveToNext()) {
                    val remitente = c.getString(1)
                    val destinatario = if (c.isNull(2)) null else c.getString(2)
                    val cuenta = c.getString(3)
                    if (esMismoUsuario(remitente) || destinatario?.let(esMismoUsuario) == true ||
                        cuenta.isNotBlank() && esMismoUsuario(cuenta)
                    ) {
                        filasOutbox += c.getLong(0)
                    }
                }
            }
            val chatsDirectos = mutableListOf<Pair<String, String>>()
            db.query(
                TABLA_DIRECTOS,
                arrayOf("chat_id", "mi_id", "otro_id"),
                null, null, null, null, null
            ).use { c ->
                while (c.moveToNext()) {
                    val mi = c.getString(1)
                    val otro = c.getString(2)
                    if (esMismoUsuario(mi) || esMismoUsuario(otro)) {
                        chatsDirectos += c.getString(0) to mi
                    }
                }
            }
            val destinosReplica = mutableListOf<Pair<String, String>>()
            db.query(
                TABLA_REPLICAS_GRUPO,
                arrayOf("cuenta", "id_mensaje", "destino"),
                null, null, null, null, null
            ).use { c ->
                while (c.moveToNext()) {
                    if (esMismoUsuario(c.getString(2))) {
                        destinosReplica += c.getString(0) to c.getString(1)
                    }
                }
            }
            db.beginTransaction()
            try {
                for (fila in filasOutbox) {
                    borradas += db.delete(TABLA_OUTBOX, "rowid = ?", arrayOf(fila.toString()))
                }
                for ((chatId, miId) in chatsDirectos) {
                    borradas += db.delete(TABLA_DIRECTOS, "chat_id = ? AND mi_id = ?", arrayOf(chatId, miId))
                }
                for ((cuenta, idMensaje) in destinosReplica) {
                    borradas += db.delete(TABLA_REPLICAS_GRUPO, "cuenta = ? AND id_mensaje = ?", arrayOf(cuenta, idMensaje))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (borradas > 0) notificarCambio()
        } catch (e: Exception) {
            Log.e(TAG, "Error purgando datos del usuario bloqueado: ${e.message}", e)
        }
        borradas
    }

    suspend fun purgarTodo(): Unit = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLA_OUTBOX, null, null)
            db.delete(TABLA_DIRECTOS, null, null)
            db.delete(TABLA_PAQUETES_VISTOS, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notificarCambio()
    }

    // ── Deduplicación persistente de paquetes Mesh (anti-replay 24h) ──────────

    suspend fun esPaqueteVisto(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            readableDatabase.rawQuery(
                "SELECT 1 FROM $TABLA_PAQUETES_VISTOS WHERE id = ? LIMIT 1",
                arrayOf(id)
            ).use { cursor ->
                cursor.moveToFirst()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error consultando paquete visto en SQLite: ${e.message}", e)
            false
        }
    }

    suspend fun marcarPaqueteVisto(id: String, vistoEn: Long = System.currentTimeMillis()): Unit = withContext(Dispatchers.IO) {
        try {
            val cv = ContentValues().apply {
                put("id", id)
                put("visto_en", vistoEn)
            }
            writableDatabase.insertWithOnConflict(
                TABLA_PAQUETES_VISTOS,
                null,
                cv,
                SQLiteDatabase.CONFLICT_IGNORE
            )
            // Purgar periódicamente paquetes más viejos de 24 horas y limitar el tamaño a 5000 registros
            if (vistoEn - ultimaPurgaVistosMs >= 300_000L) {
                ultimaPurgaVistosMs = vistoEn
                purgarPaquetesVistosExpirados(limiteMs = vistoEn - (24 * 3600 * 1000L))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error marcando paquete visto en SQLite: ${e.message}", e)
        }
    }

    suspend fun purgarPaquetesVistosExpirados(limiteMs: Long, maxFilas: Int = 5000): Unit = withContext(Dispatchers.IO) {
        try {
            writableDatabase.delete(TABLA_PAQUETES_VISTOS, "visto_en < ?", arrayOf(limiteMs.toString()))
            writableDatabase.execSQL(
                """
                DELETE FROM $TABLA_PAQUETES_VISTOS
                WHERE id NOT IN (
                    SELECT id FROM $TABLA_PAQUETES_VISTOS ORDER BY visto_en DESC LIMIT $maxFilas
                )
                """.trimIndent()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error purgando paquetes vistos expirados: ${e.message}", e)
        }
    }
}

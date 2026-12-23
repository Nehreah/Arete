package com.renea.arete_social.data.local.room

import android.content.Context
import java.io.File
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.renea.arete_social.data.local.room.dao.CommunityDao
import com.renea.arete_social.data.local.room.dao.EventDao
import com.renea.arete_social.data.local.room.dao.IdentityDao
import com.renea.arete_social.data.local.room.dao.LedgerDao
import com.renea.arete_social.data.local.room.dao.PeerProfileDao
import com.renea.arete_social.data.local.room.dao.PeerSectionDao
import com.renea.arete_social.data.local.room.dao.SavedEventDao
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityDeliveryEntity
import com.renea.arete_social.data.local.room.entity.CommunityMemberEntity
import com.renea.arete_social.data.local.room.entity.EpochKeyEntity
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.local.room.entity.LedgerOperationEntity
import com.renea.arete_social.data.local.room.dao.EventParticipantDao
import com.renea.arete_social.data.local.room.dao.EventRsvpDao
import com.renea.arete_social.data.local.room.entity.EventParticipantEntity
import com.renea.arete_social.data.local.room.entity.EventRsvpEntity
import com.renea.arete_social.data.local.room.entity.LocalIdentityEntity
import com.renea.arete_social.data.local.room.entity.PeerBitacoraEntity
import com.renea.arete_social.data.local.room.entity.PeerGustosEntity
import com.renea.arete_social.data.local.room.entity.PeerLibreriaEntity
import com.renea.arete_social.data.local.room.entity.PeerProfileEntity
import com.renea.arete_social.data.local.room.entity.SavedEventEntity

/**
 * Base de datos Room local-first para el subsistema descentralizado de Aréte (Auditoría v3).
 *
 * Convive con el SQLite directo existente (outbox, descubrimientos) sin migración.
 * Este es el motor de persistencia exclusivo para el protocolo P2P local-first.
 */
@Database(
    entities = [
        LocalIdentityEntity::class,
        CommunityEntity::class,
        CommunityMemberEntity::class,
        CommunityDeliveryEntity::class,
        LedgerOperationEntity::class,
        EpochKeyEntity::class,
        EventEntity::class,
        EventParticipantEntity::class,
        EventRsvpEntity::class,
        PeerProfileEntity::class,
        PeerGustosEntity::class,
        PeerBitacoraEntity::class,
        PeerLibreriaEntity::class,
        SavedEventEntity::class
    ],
    version = 13,
    exportSchema = true
)
abstract class AppLocalDatabase : RoomDatabase() {

    abstract fun identityDao(): IdentityDao
    abstract fun communityDao(): CommunityDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun eventDao(): EventDao
    abstract fun eventParticipantDao(): EventParticipantDao
    abstract fun eventRsvpDao(): EventRsvpDao
    abstract fun peerProfileDao(): PeerProfileDao
    abstract fun peerSectionDao(): PeerSectionDao
    abstract fun savedEventDao(): SavedEventDao

    companion object {
        const val DB_NAME = "arete_local_p2p.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `peer_profile` (
                        `usuario_id` TEXT NOT NULL,
                        `nombre` TEXT NOT NULL,
                        `descripcion` TEXT NOT NULL DEFAULT '',
                        `foto_path` TEXT,
                        `foto_hash` TEXT,
                        `portada_path` TEXT,
                        `portada_hash` TEXT,
                        `perfil_ver` INTEGER NOT NULL DEFAULT 0,
                        `es_amigo` INTEGER NOT NULL DEFAULT 0,
                        `ultima_vez_visto` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`usuario_id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `community` ADD COLUMN `tipo` TEXT NOT NULL DEFAULT 'PRIVADA'")
                db.execSQL("ALTER TABLE `community` ADD COLUMN `foto_url` TEXT")
                db.execSQL("ALTER TABLE `community` ADD COLUMN `portada_url` TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `peer_profile` ADD COLUMN `es_privado` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `peer_gustos` (
                        `usuario_id` TEXT NOT NULL,
                        `intereses_json` TEXT NOT NULL,
                        `categorias_json` TEXT NOT NULL DEFAULT '[]',
                        `actualizado_en` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`usuario_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `peer_bitacora` (
                        `estado_id` TEXT NOT NULL,
                        `usuario_id` TEXT NOT NULL,
                        `texto` TEXT NOT NULL,
                        `foto_url` TEXT,
                        `foto_hash` TEXT,
                        `fecha` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`estado_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_peer_bitacora_usuario_id` ON `peer_bitacora` (`usuario_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_peer_bitacora_fecha` ON `peer_bitacora` (`fecha`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `peer_libreria` (
                        `obra_id` TEXT NOT NULL,
                        `usuario_id` TEXT NOT NULL,
                        `titulo` TEXT NOT NULL,
                        `sinopsis` TEXT NOT NULL DEFAULT '',
                        `tipo` TEXT NOT NULL DEFAULT 'CUENTO',
                        `caracteres_total` INTEGER NOT NULL DEFAULT 0,
                        `contenido` TEXT,
                        `actualizado_en` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`obra_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_peer_libreria_usuario_id` ON `peer_libreria` (`usuario_id`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `local_event` ADD COLUMN `firma_organizador` TEXT")
                db.execSQL("ALTER TABLE `local_event` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_event_participant` (
                        `evento_id` TEXT NOT NULL,
                        `usuario_id` TEXT NOT NULL,
                        `rol` TEXT NOT NULL DEFAULT 'ASISTENTE',
                        `updated_at_ms` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`evento_id`, `usuario_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_event_participant_evento_id` ON `local_event_participant` (`evento_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_event_participant_usuario_id` ON `local_event_participant` (`usuario_id`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `local_event` ADD COLUMN `foto_url` TEXT")
                db.execSQL("ALTER TABLE `local_event` ADD COLUMN `foto_hash` TEXT")
                db.execSQL("ALTER TABLE `community` ADD COLUMN `foto_hash` TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE community ADD COLUMN categoria TEXT")
                // Antes el formulario guardaba la categoría en tipo. Preservar la audiencia
                // efectiva de esos registros: no se vuelven públicos como efecto de actualizar.
                db.execSQL(
                    """
                    UPDATE community
                    SET categoria = NULLIF(TRIM(tipo), ''), tipo = 'PRIVADA'
                    WHERE UPPER(REPLACE(TRIM(tipo, CHAR(9, 10, 11, 12, 13, 32)), 'ú', 'Ú')) NOT IN
                        ('ABIERTA', 'PUBLICA', 'PÚBLICA', 'PUBLIC', 'PRIVADA', 'CERRADA')
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_event_participant ADD COLUMN rsvp_revision INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE local_event_rsvp (
                        cuenta_local TEXT NOT NULL,
                        evento_id TEXT NOT NULL,
                        solicitud_id TEXT NOT NULL,
                        asistir INTEGER NOT NULL,
                        revision INTEGER NOT NULL,
                        aceptada INTEGER,
                        version_confirmada INTEGER,
                        PRIMARY KEY(cuenta_local, evento_id)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE community_delivery (
                        op_id TEXT NOT NULL,
                        recipient_ik TEXT NOT NULL,
                        community_id TEXT NOT NULL,
                        sender_ik TEXT NOT NULL,
                        epoch_id TEXT,
                        preceding_op_id TEXT,
                        next_attempt_ms INTEGER NOT NULL,
                        control_payload TEXT,
                        PRIMARY KEY(op_id, recipient_ik)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // La caché anterior no registraba qué cuenta recibió cada entrada.
                db.execSQL("DROP TABLE peer_bitacora")
                db.execSQL(
                    """
                    CREATE TABLE peer_bitacora (
                        estado_id TEXT NOT NULL,
                        usuario_id TEXT NOT NULL,
                        texto TEXT NOT NULL,
                        foto_url TEXT,
                        foto_hash TEXT,
                        fecha INTEGER NOT NULL,
                        cuenta_local TEXT NOT NULL,
                        PRIMARY KEY(cuenta_local, usuario_id, estado_id)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX index_peer_bitacora_cuenta_local_usuario_id ON peer_bitacora (cuenta_local, usuario_id)")
                db.execSQL("CREATE INDEX index_peer_bitacora_fecha ON peer_bitacora (fecha)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_event` (
                        `usuario_id` TEXT NOT NULL,
                        `evento_id` TEXT NOT NULL,
                        `origen_chat_id` TEXT,
                        `guardado_en` INTEGER NOT NULL,
                        PRIMARY KEY(`usuario_id`, `evento_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_event_usuario_id_guardado_en` ON `saved_event` (`usuario_id`, `guardado_en`)")
            }
        }

        @Volatile
        private var INSTANCE: AppLocalDatabase? = null

        fun getInstance(context: Context): AppLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                val app = context.applicationContext
                INSTANCE ?: Room.databaseBuilder(
                    app,
                    AppLocalDatabase::class.java,
                    File(app.noBackupFilesDir, DB_NAME).absolutePath
                )
                    .openHelperFactory(FabricaRoomCifrado(app, DB_NAME))
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                        MIGRATION_11_12, MIGRATION_12_13
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

package com.renea.arete_social.domain.model

/**
 * Flags de activación progresiva para las fases de sincronización P2P local.
 * Permiten habilitar o deshabilitar subsistemas para pruebas de latencia o mitigación de regresiones.
 */
object FeatureFlags {
    /** Fase 2: Protocolo de perfil por secciones y manifiesto v2. */
    var SYNC_V2: Boolean = true

    /** Fase 3: Recolección proactiva de perfiles de pares cercanos por BLE. */
    var SYNC_AUTO: Boolean = true

    /** Fase 1: Despacho dirigido de trozos a un único peer destino en el router mesh. */
    var SYNC_ENVIO_DIRIGIDO: Boolean = true

    /** Fase 5: Operación y reconciliación de comunidades 100% P2P local. */
    var COMUNIDADES_LOCAL: Boolean = true

    /** Fase 6: Reconciliación y almacenamiento de eventos 100% P2P local. */
    var EVENTOS_LOCAL: Boolean = true

    /**
     * Miau Snake · duelo cercano por Bluetooth (BLE GATT) y Wi‑Fi local (NSD/TCP).
     */
    var MIAUSNAKE_CERCANIA: Boolean = true

    /**
     * Ahorcado de Michi · duelo cercano por Bluetooth (BLE GATT) y Wi‑Fi local.
     */
    var AHORCADO_DUELO: Boolean = true

    /**
     * Ahorcado de Michi · cooperativo cercano por Bluetooth (BLE GATT) y Wi‑Fi local.
     */
    var AHORCADO_COOP: Boolean = true

    /** Fase 1–2: Selector de emojis Unicode y tarjetas v2 en el chat. */
    var CHAT_SELECTOR_EMOJI: Boolean = true
    var CHAT_TARJETAS_V2: Boolean = true

    /** Pendiente de validar la entrega LAN entre dispositivos y la privacidad de las salas. */
    var CHAT_FOTOS: Boolean = false

    /** Fase 6: Vídeo por LAN bajo demanda (streaming cifrado por bloques). */
    var CHAT_VIDEO_LAN: Boolean = false
}

/**
 * Canales dedicados al plano de control y sincronización de datos P2P.
 * La mensajería y llamadas deben ignorar estos canales de forma temprana para evitar
 * contaminación en la base de datos de chat y falsas notificaciones.
 */
object ProtocoloCanalesMesh {
    const val CANAL_PERFIL_SYNC = "perfil-sync"
    const val CANAL_PERFIL_MEDIA = "perfil-media"
    const val CANAL_PERFIL_SEC = "perfil-sec"
    const val CANAL_EVENT_SYNC = "event-sync"
    const val CANAL_CARTAS_MESH = "cartas-mesh"
    const val CANAL_PASE_DESCUBRIMIENTO = "pase-descubrimiento"
    const val CANAL_IDENT_SYNC = "ident-sync"
    const val CANAL_RECIBO_DM = "recibo-dm"
    const val CANAL_GATT_AUTH = "gatt-auth"

    /** Miau Snake · duelo cercano. Plano de control del juego: nunca es un chat. */
    const val CANAL_MIAUSNAKE_MATCH = "miausnake-match"

    /** Ahorcado de Michi · duelo y cooperativo cercano. Plano de control del juego: nunca es un chat. */
    const val CANAL_AHORCADO_MATCH = "ahorcado-match"

    private val canalesJuegoMichi = setOf(CANAL_MIAUSNAKE_MATCH, CANAL_AHORCADO_MATCH)

    /** Registro exacto de canales de juego: solo los inscritos reciben trato efímero y de baja latencia. */
    fun esCanalJuegoMichi(chatId: String): Boolean = chatId in canalesJuegoMichi

    /** Canal técnico de señales de llamadas y alertas: nunca es un chat. */
    const val CANAL_SENALES_MESH = "senales-mesh"

    /** Canal técnico de encuentros cercanos: nunca es un chat. */
    const val CANAL_ENCUENTROS_MESH = "encuentros-mesh"
    const val PREFIJO_SOBRE_DIRIGIDO = "PRIV:1:"

    /** Canal técnico de visitas entre casas de mascotas: nunca es un chat. */
    const val CANAL_VISITA_SYNC = "visita-sync"

    /** Canal técnico de sincronización de ambiente compartido: nunca es un chat. */
    const val CANAL_AMBIENTE_SYNC = "ambiente-sync"

    /**
     * Prefijo de los canales de sincronización de comunidades P2P (community:sync:<communityIdHex>).
     * Son canales dinámicos — no se pueden añadir a un Set fijo.
     */
    const val CANAL_COMMUNITY_SYNC_PREFIX = "community:sync:"

    /** Prefijo de transferencia de archivos de comunidad por Wi-Fi LAN. */
    const val CANAL_ARCHIVOS_LAN_PREFIX = "com-files-lan:"
    const val CANAL_FOTOS_MURO_LAN_PREFIX = "${CANAL_ARCHIVOS_LAN_PREFIX}foto:"
    const val CANAL_CHAT_MEDIA_LAN_PREFIX = "chat-media-lan:"
    const val CANAL_FOTOS_BITACORA_LAN = "bitacora-fotos-lan"

    fun esCanalSoloLan(chatId: String): Boolean =
        chatId == CANAL_FOTOS_BITACORA_LAN ||
            chatId.startsWith(CANAL_ARCHIVOS_LAN_PREFIX) ||
            chatId.startsWith(CANAL_CHAT_MEDIA_LAN_PREFIX)

    /** Conjunto de canales de control P2P que no son mensajes de chat. */
    val CANALES_CONTROL_P2P = setOf(
        CANAL_PERFIL_SYNC,
        CANAL_PERFIL_MEDIA,
        CANAL_PERFIL_SEC,
        CANAL_FOTOS_BITACORA_LAN,
        CANAL_EVENT_SYNC,
        CANAL_CARTAS_MESH,
        CANAL_PASE_DESCUBRIMIENTO,
        CANAL_IDENT_SYNC,
        CANAL_RECIBO_DM,
        CANAL_GATT_AUTH,
        CANAL_SENALES_MESH,
        CANAL_ENCUENTROS_MESH,
        CANAL_VISITA_SYNC,
        CANAL_AMBIENTE_SYNC,
        com.renea.arete_social.domain.mesh.MichiPrivateChannel.ID
    ) + canalesJuegoMichi

    /**
     * Devuelve true si el chatId corresponde a un canal de control P2P (nunca chat visible).
     * Incluye canales fijos y los prefijos dinámicos de sincronización de comunidades y archivos LAN.
     */
    fun esCanalP2P(chatId: String): Boolean =
        chatId in CANALES_CONTROL_P2P ||
            chatId.startsWith(CANAL_COMMUNITY_SYNC_PREFIX) ||
            chatId.startsWith(CANAL_ARCHIVOS_LAN_PREFIX) ||
            chatId.startsWith(CANAL_CHAT_MEDIA_LAN_PREFIX)
}


package com.renea.arete_social.feature.llamadas

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.renea.arete_social.R
import com.renea.arete_social.domain.model.NotificacionTactica
import com.renea.arete_social.domain.model.TipoNotificacionTactica
import com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Gestor especializado en notificaciones tácticas en UI (banner superior) y
 * notificaciones locales en la barra de estado de Android.
 *
 * Garantiza:
 * - Deduplicación por clave explícita y por cooldown semántico (evita ráfagas y repetidos).
 * - IDs deterministas por conversación/categoría para actualizar y agrupar en vez de acumular.
 * - Supresión cuando el usuario ya está viendo el chat correspondiente.
 * - Separación entre primer plano (banner + feedback único) y segundo plano (notificación de sistema).
 */
class TacticalNotificationManager(
    private val context: Context?,
    private val onSonarTono: ((tipo: Int, duracionMs: Int) -> Unit)? = null,
    private val ahoraMs: () -> Long = System::currentTimeMillis,
    private val ahoraElapsedMs: () -> Long = {
        runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.currentTimeMillis() }
    },
    private val esAppEnPrimerPlano: () -> Boolean = { detectarAppEnPrimerPlano(context) }
) {
    private val _notificacionActiva = MutableStateFlow<NotificacionTactica?>(null)
    val notificacionActiva: StateFlow<NotificacionTactica?> = _notificacionActiva.asStateFlow()

    @Volatile
    var chatVisibleId: String? = null
        set(value) {
            field = value
            if (!value.isNullOrBlank()) {
                cancelarNotificacionesDeChat(value, interlocutorVisibleId)
            }
        }

    @Volatile
    var interlocutorVisibleId: String? = null
        set(value) {
            field = value
            if (!value.isNullOrBlank() && !chatVisibleId.isNullOrBlank()) {
                cancelarNotificacionesDeChat(chatVisibleId, value)
            }
        }

    private val lock = Any()
    private var ultimaAlertaPrimerPlanoMs = -COOLDOWN_ALERTA_MS
    private var ultimaAlertaSistemaMs = -COOLDOWN_ALERTA_MS

    // Claves exactas ya notificadas (LRU acotado).
    private val clavesVistas = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_CLAVES_VISTAS
    }

    // Cooldowns semánticos para evitar repetidos entre canales distintos (BLE / UDP / Relay).
    private val marcasSemanticas = object : LinkedHashMap<String, Long>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_MARCAS_SEMANTICAS
    }

    // Acumulador por grupo para mostrar InboxStyle en una única tarjeta por chat.
    private val lineasPendientesPorGrupo = LinkedHashMap<String, MutableList<String>>()
    private val conteoPorGrupo = LinkedHashMap<String, Int>()

    private val vibrator: Vibrator? by lazy {
        context?.let { ctx ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }
    }

    fun mostrarNotificacion(notif: NotificacionTactica) {
        if (notif.tipo == TipoNotificacionTactica.MENSAJE && esChatVisible(notif.chatId, notif.remitenteId)) {
            return
        }

        val ahora = ahoraMs()
        val maxEdadMs = when (notif.tipo) {
            TipoNotificacionTactica.LLAMADA -> 120_000L
            else -> MAX_EDAD_NOTIFICACION_MS
        }
        if (ahora - notif.timestamp > maxEdadMs) return

        val enPrimerPlano = esAppEnPrimerPlano()
        val ahoraElapsed = ahoraElapsedMs()

        val debeAlertarConSonido: Boolean
        val grupoClave: String
        val lineasGrupo: List<String>
        val totalGrupo: Int

        synchronized(lock) {
            if (_notificacionActiva.value?.id == notif.id) return

            val claveDedupe = notif.claveDedupe
            if (!claveDedupe.isNullOrBlank()) {
                if (clavesVistas.containsKey(claveDedupe)) return
                clavesVistas[claveDedupe] = ahora
            }

            if (esDuplicadoSemanticoLocked(notif, ahora)) return

            grupoClave = calcularClaveAgrupacion(notif)
            if (!enPrimerPlano && notif.tipo == TipoNotificacionTactica.MENSAJE) {
                val lista = lineasPendientesPorGrupo.getOrPut(grupoClave) { mutableListOf() }
                val linea = if (notif.chatId == ID_CHAT_GENERAL) {
                    "${notif.remitenteNombre}: ${notif.subtitulo}"
                } else {
                    notif.subtitulo
                }
                lista.add(linea)
                if (lista.size > MAX_LINEAS_INBOX) {
                    lista.removeAt(0)
                }
                val nuevoConteo = (conteoPorGrupo[grupoClave] ?: 0) + 1
                conteoPorGrupo[grupoClave] = nuevoConteo
                lineasGrupo = lista.toList()
                totalGrupo = nuevoConteo
            } else {
                lineasGrupo = emptyList()
                totalGrupo = 1
            }

            debeAlertarConSonido = if (enPrimerPlano) {
                (ahoraElapsed - ultimaAlertaPrimerPlanoMs) >= COOLDOWN_ALERTA_MS
            } else {
                (ahoraElapsed - ultimaAlertaSistemaMs) >= COOLDOWN_ALERTA_MS
            }
            if (debeAlertarConSonido) {
                if (enPrimerPlano) ultimaAlertaPrimerPlanoMs = ahoraElapsed
                else ultimaAlertaSistemaMs = ahoraElapsed
            }
        }

        if (enPrimerPlano) {
            _notificacionActiva.value = notif
            if (debeAlertarConSonido) {
                val audio = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audio == null || audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                    onSonarTono?.invoke(ToneGenerator.TONE_PROP_BEEP, 120)
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator?.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator?.vibrate(180)
                    }
                }
            }
        } else {
            context?.let { ctx ->
                lanzarNotificacionSistema(
                    ctx = ctx,
                    notif = notif,
                    notificationId = notificationIdParaGrupo(grupoClave),
                    lineasGrupo = lineasGrupo,
                    totalGrupo = totalGrupo,
                    soloAlertarUnaVez = !debeAlertarConSonido
                )
            }
        }
    }

    private fun esChatVisible(chatId: String?, remitenteId: String): Boolean {
        val visible = chatVisibleId
        val interlocutor = interlocutorVisibleId
        if (!visible.isNullOrBlank()) {
            if (chatId != null && chatId == visible) return true
            if (remitenteId.isNotBlank() && remitenteId == visible && chatId != ID_CHAT_GENERAL) return true
        }
        if (!interlocutor.isNullOrBlank() && remitenteId.isNotBlank() && remitenteId == interlocutor && chatId != ID_CHAT_GENERAL) {
            return true
        }
        return false
    }

    private fun esDuplicadoSemanticoLocked(notif: NotificacionTactica, ahora: Long): Boolean {
        return when (notif.tipo) {
            TipoNotificacionTactica.SOLICITUD_AMISTAD,
            TipoNotificacionTactica.AMIGO_AGREGADO,
            TipoNotificacionTactica.AMISTAD_ACEPTADA -> {
                val clave = "sem:${notif.tipo.name}:${notif.remitenteId}"
                val previa = marcasSemanticas[clave]
                if (previa != null && ahora - previa < COOLDOWN_SOCIAL_MS) return true
                marcasSemanticas[clave] = ahora
                false
            }
            TipoNotificacionTactica.AVISO_ACTUALIZACION -> {
                val clave = "sem:aviso:${notif.titulo}"
                val previa = marcasSemanticas[clave]
                if (previa != null && ahora - previa < COOLDOWN_AVISO_MS) return true
                marcasSemanticas[clave] = ahora
                false
            }
            TipoNotificacionTactica.REGALO_MASCOTA -> {
                val clave = "sem:regalo:${notif.remitenteId}:${notif.subtitulo}"
                val previa = marcasSemanticas[clave]
                if (previa != null && ahora - previa < COOLDOWN_REGALO_MS) return true
                marcasSemanticas[clave] = ahora
                false
            }
            TipoNotificacionTactica.MENSAJE -> {
                val scopeChat = "${notif.remitenteId}:${notif.chatId.orEmpty()}"
                if (notif.subtitulo == "Nuevo mensaje") {
                    val ultimoReal = marcasSemanticas["msg_real:$scopeChat"]
                    if (ultimoReal != null && ahora - ultimoReal < COOLDOWN_MENSAJE_GENERICO_MS) {
                        return true
                    }
                    val ultimoGen = marcasSemanticas["msg_gen:$scopeChat"]
                    if (ultimoGen != null && ahora - ultimoGen < COOLDOWN_MENSAJE_GENERICO_MS) {
                        return true
                    }
                    marcasSemanticas["msg_gen:$scopeChat"] = ahora
                    false
                } else {
                    marcasSemanticas["msg_real:$scopeChat"] = ahora
                    if (notif.claveDedupe.isNullOrBlank()) {
                        val claveSinId = "msg_noid:$scopeChat:${notif.subtitulo}"
                        val previa = marcasSemanticas[claveSinId]
                        if (previa != null && ahora - previa < COOLDOWN_MENSAJE_SIN_ID_MS) {
                            return true
                        }
                        marcasSemanticas[claveSinId] = ahora
                    }
                    false
                }
            }
            TipoNotificacionTactica.LLAMADA -> false
        }
    }

    @SuppressLint("MissingPermission")
    private fun lanzarNotificacionSistema(
        ctx: Context,
        notif: NotificacionTactica,
        notificationId: Int,
        lineasGrupo: List<String>,
        totalGrupo: Int,
        soloAlertarUnaVez: Boolean
    ) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(
                        ctx,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    return@runCatching
                }
            }

            val channelId = "antired_tactico"
            val notificationManager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notificationManager != null) {
                val channel = NotificationChannel(
                    channelId,
                    "Mensajes y Notificaciones Aréte",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Avisos de nuevos mensajes y solicitudes de la red táctica"
                    enableVibration(true)
                    enableLights(true)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val launchIntent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = launchIntent?.let {
                PendingIntent.getActivity(
                    ctx,
                    notificationId,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            val titulo = when (notif.tipo) {
                TipoNotificacionTactica.MENSAJE -> {
                    val base = if (notif.chatId == ID_CHAT_GENERAL) "Chat Aréte" else "Mensaje de ${notif.remitenteNombre}"
                    if (totalGrupo > 1) "$base ($totalGrupo)" else base
                }
                TipoNotificacionTactica.SOLICITUD_AMISTAD -> "Solicitud de amistad"
                TipoNotificacionTactica.AMIGO_AGREGADO -> "¡Nuevo amigo!"
                TipoNotificacionTactica.AMISTAD_ACEPTADA -> "¡Solicitud aceptada!"
                TipoNotificacionTactica.REGALO_MASCOTA -> "Regalo para tu mascota"
                TipoNotificacionTactica.LLAMADA -> "Llamada entrante"
                TipoNotificacionTactica.AVISO_ACTUALIZACION -> notif.titulo
            }

            val builder = NotificationCompat.Builder(ctx, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(titulo)
                .setContentText(notif.subtitulo)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat.Builder(ctx, channelId)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle("Notificación de Aréte")
                        .build()
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOnlyAlertOnce(soloAlertarUnaVez)
                .setAutoCancel(true)

            if (notif.tipo == TipoNotificacionTactica.MENSAJE && lineasGrupo.size > 1) {
                val inbox = NotificationCompat.InboxStyle()
                    .setBigContentTitle(titulo)
                    .setSummaryText("$totalGrupo mensajes sin leer")
                lineasGrupo.forEach { inbox.addLine(it) }
                builder.setStyle(inbox)
                builder.setNumber(totalGrupo)
            } else {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(notif.subtitulo))
            }

            if (pendingIntent != null) {
                builder.setContentIntent(pendingIntent)
            }

            NotificationManagerCompat.from(ctx).notify(
                notificationId,
                builder.build()
            )
        }.onFailure {
            android.util.Log.w("TacticalNotification", "No se pudo emitir notificación de sistema: ${it.message}")
        }
    }

    fun cancelarNotificacionesDeChat(chatId: String?, interlocutorId: String? = null) {
        val claves = buildSet {
            if (!chatId.isNullOrBlank()) add("msg:$chatId")
            if (!interlocutorId.isNullOrBlank()) add("msg:$interlocutorId")
        }
        if (claves.isEmpty()) return

        synchronized(lock) {
            for (clave in claves) {
                lineasPendientesPorGrupo.remove(clave)
                conteoPorGrupo.remove(clave)
            }
        }

        val activa = _notificacionActiva.value
        if (activa != null && activa.tipo == TipoNotificacionTactica.MENSAJE) {
            val coincideChat = !chatId.isNullOrBlank() && activa.chatId == chatId
            val coincideInterlocutor = !interlocutorId.isNullOrBlank() &&
                activa.remitenteId == interlocutorId &&
                activa.chatId != ID_CHAT_GENERAL
            if (coincideChat || coincideInterlocutor) {
                _notificacionActiva.value = null
            }
        }

        context?.let { ctx ->
            runCatching {
                val nm = NotificationManagerCompat.from(ctx)
                for (clave in claves) {
                    nm.cancel(notificationIdParaGrupo(clave))
                }
            }
        }
    }

    fun descartarNotificacion() {
        _notificacionActiva.value = null
    }

    fun limpiarTodo() {
        _notificacionActiva.value = null
        synchronized(lock) {
            clavesVistas.clear()
            marcasSemanticas.clear()
            lineasPendientesPorGrupo.clear()
            conteoPorGrupo.clear()
            ultimaAlertaPrimerPlanoMs = -COOLDOWN_ALERTA_MS
            ultimaAlertaSistemaMs = -COOLDOWN_ALERTA_MS
        }
        context?.let { ctx ->
            runCatching { NotificationManagerCompat.from(ctx).cancelAll() }
        }
    }

    internal fun calcularClaveAgrupacion(notif: NotificacionTactica): String = when (notif.tipo) {
        TipoNotificacionTactica.MENSAJE ->
            "msg:${notif.chatId?.takeIf { it.isNotBlank() } ?: notif.remitenteId}"
        TipoNotificacionTactica.SOLICITUD_AMISTAD,
        TipoNotificacionTactica.AMIGO_AGREGADO,
        TipoNotificacionTactica.AMISTAD_ACEPTADA ->
            "amistad:${notif.tipo.name}:${notif.remitenteId}"
        TipoNotificacionTactica.REGALO_MASCOTA ->
            "regalo:${notif.remitenteId}"
        TipoNotificacionTactica.AVISO_ACTUALIZACION ->
            "aviso:${notif.titulo}"
        TipoNotificacionTactica.LLAMADA ->
            "llamada:${notif.remitenteId}"
    }

    internal fun notificationIdPara(notif: NotificacionTactica): Int =
        notificationIdParaGrupo(calcularClaveAgrupacion(notif))

    private fun notificationIdParaGrupo(clave: String): Int =
        10_000 + (clave.hashCode() and 0x7FFFFFFF) % 1_000_000

    private companion object {
        const val COOLDOWN_ALERTA_MS = 4_000L
        const val COOLDOWN_SOCIAL_MS = 120_000L
        const val COOLDOWN_AVISO_MS = 600_000L
        const val COOLDOWN_REGALO_MS = 10_000L
        const val COOLDOWN_MENSAJE_GENERICO_MS = 15_000L
        const val COOLDOWN_MENSAJE_SIN_ID_MS = 5_000L
        const val MAX_EDAD_NOTIFICACION_MS = 15 * 60_000L
        const val MAX_CLAVES_VISTAS = 500
        const val MAX_MARCAS_SEMANTICAS = 256
        const val MAX_LINEAS_INBOX = 5

        fun detectarAppEnPrimerPlano(context: Context?): Boolean {
            if (context == null) return true
            return runCatching {
                ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }.getOrDefault(true)
        }
    }
}

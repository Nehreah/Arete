package com.renea.arete_social.feature.tamagotchi.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.renea.arete_social.MainActivity
import com.renea.arete_social.R
import com.renea.arete_social.feature.tamagotchi.model.PetBalance

/**
 * Notificaciones locales de la mascota. Avisa cuando detecta:
 *  1. Un amigo cerca de ti.
 *  2. Un evento que coincide con tus gustos.
 *  3. Súper poderes activados, lecturas y obras compartidas.
 *
 * Persiste marcas de tiempo en SharedPreferences para evitar repeticiones al
 * recrear ViewModels o reabrir pantallas.
 */
@SuppressLint("MissingPermission")
object PetNotificationHelper {

    private const val CHANNEL_ID = "antired_mimi_radar_channel"
    private const val CHANNEL_NAME = "Avisos de tu mascota"
    private const val CHANNEL_DESC = "Tu mascota te avisa cuando hay amigos o eventos de tu interés cerca"

    private const val PREFS_DEDUP = "arete_pet_notif_dedup"
    private const val COOLDOWN_EVENTO_MS = 24 * 3_600_000L
    private const val COOLDOWN_SUPER_MS = 3_600_000L
    private const val COOLDOWN_LECTURA_MS = 5 * 60_000L
    private const val COOLDOWN_OBRA_MS = 24 * 3_600_000L
    private const val MAX_ENTRADAS_DEDUP = 200

    private const val NOTIFICATION_ID_AMIGO = 7001
    private const val NOTIFICATION_ID_EVENTO = 7002
    private const val NOTIFICATION_ID_SUPER = 7003
    private const val NOTIFICATION_ID_LECTURA = 7004
    private const val NOTIFICATION_ID_OBRA_COMPARTIDA = 7005

    @Volatile
    private var channelCreated = false
    private val lock = Any()

    fun asegurarCanal(context: Context) {
        if (channelCreated) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = CHANNEL_DESC
                enableLights(true)
                enableVibration(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
        channelCreated = true
    }

    /** Texto del aviso de amigo cercano (lo comparten la notificación y el globo de la pantalla). */
    fun textoAmigoCercano(mascota: String, amigoNombre: String, distanciaMetros: Int?): String =
        if (distanciaMetros != null) {
            "$mascota encontró a $amigoNombre a unos ${distanciaMetros} m. ¡Salúdalo!"
        } else {
            "$mascota encontró a $amigoNombre cerca de ti. ¡Salúdalo!"
        }

    @SuppressLint("MissingPermission")
    fun notificarAmigoCercano(
        context: Context,
        mascota: String,
        amigoNombre: String,
        distanciaMetros: Int? = null,
        amigoId: String = amigoNombre
    ) {
        if (!debeNotificar(prefs(context), "amigo:$amigoId", PetBalance.FRIEND_SPARK_COOLDOWN_MILLIS)) return
        asegurarCanal(context)
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_AMIGO,
            titulo = "$mascota encontró a un amigo",
            mensaje = textoAmigoCercano(mascota, amigoNombre, distanciaMetros)
        )
    }

    @SuppressLint("MissingPermission")
    fun notificarEventoInteres(
        context: Context,
        mascota: String,
        eventoTitulo: String,
        detalle: String,
        eventoId: String = eventoTitulo
    ) {
        if (!debeNotificar(prefs(context), "evento:$eventoId", COOLDOWN_EVENTO_MS)) return
        asegurarCanal(context)
        val extra = if (detalle.isBlank()) "" else " $detalle"
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_EVENTO,
            titulo = "$mascota encontró un plan para ti",
            mensaje = "«$eventoTitulo» va con tus gustos.$extra"
        )
    }

    fun limpiarEventosNotificados(context: Context) {
        synchronized(lock) {
            val p = prefs(context)
            val ed = p.edit()
            p.all.keys.filter { it.startsWith("evento:") }.forEach { ed.remove(it) }
            ed.apply()
        }
    }

    /** Aviso de que el Modo Súper se activó (se usa cuando la app no está a la vista). */
    @SuppressLint("MissingPermission")
    fun notificarSuperPoderes(context: Context, mascota: String, superDesdeMillis: Long = 0L) {
        val clave = if (superDesdeMillis > 0L) "super:$superDesdeMillis" else "super:general"
        if (!debeNotificar(prefs(context), clave, COOLDOWN_SUPER_MS)) return
        asegurarCanal(context)
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_SUPER,
            titulo = "¡$mascota despertó sus súper poderes!",
            mensaje = "Durante unas horas ves los lugares y eventos públicos de tu zona regional, aunque estén lejos."
        )
    }

    @SuppressLint("MissingPermission")
    fun notificarAlguienLeyendo(
        context: Context,
        mascota: String,
        titulo: String? = null,
        obraId: String = titulo ?: "general"
    ) {
        if (!debeNotificar(prefs(context), "lectura:$obraId", COOLDOWN_LECTURA_MS)) return
        asegurarCanal(context)
        val detalle = if (!titulo.isNullOrBlank()) " tu obra «$titulo» en el mapa 📖" else " lo que compartiste en el mapa 📖"
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_LECTURA,
            titulo = "Alguien está leyendo",
            mensaje = "$mascota te avisa: Alguien está leyendo$detalle"
        )
    }

    fun yaNotificadaObra(context: Context, obraId: String, ahoraMs: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            val ultimo = prefs(context).getLong("obra:$obraId", 0L)
            return ultimo > 0L && (ahoraMs - ultimo) < COOLDOWN_OBRA_MS
        }
    }

    fun marcarObrasNotificadas(context: Context, obraIds: List<String>, ahoraMs: Long = System.currentTimeMillis()) {
        if (obraIds.isEmpty()) return
        synchronized(lock) {
            val p = prefs(context)
            val ed = p.edit()
            obraIds.forEach { ed.putLong("obra:$it", ahoraMs) }
            podarAntiguasLocked(p, ed, ahoraMs)
            ed.apply()
        }
    }

    @SuppressLint("MissingPermission")
    fun notificarAlguienCompartioObra(
        context: Context,
        mascota: String,
        titulo: String,
        autor: String? = null,
        obraId: String = "$titulo:${autor.orEmpty()}"
    ) {
        if (!debeNotificar(prefs(context), "obra:$obraId", COOLDOWN_OBRA_MS)) return
        asegurarCanal(context)
        val por = if (!autor.isNullOrBlank()) " de $autor" else ""
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_OBRA_COMPARTIDA,
            titulo = "Alguien compartió una obra",
            mensaje = "$mascota te avisa: Alguien compartió una obra$por: «$titulo» 📜"
        )
    }

    @SuppressLint("MissingPermission")
    fun notificarAlguienCompartioObrasResumen(
        context: Context,
        mascota: String,
        cantidad: Int,
        primerTitulo: String
    ) {
        if (cantidad <= 0) return
        asegurarCanal(context)
        despacharNotificacion(
            context = context,
            notificationId = NOTIFICATION_ID_OBRA_COMPARTIDA,
            titulo = "Nuevas obras cerca ($cantidad)",
            mensaje = "$mascota te avisa: Compartieron $cantidad obras cerca de ti, incluyendo «$primerTitulo» 📜"
        )
    }

    internal fun debeNotificar(
        prefs: SharedPreferences,
        clave: String,
        cooldownMs: Long,
        ahoraMs: Long = System.currentTimeMillis()
    ): Boolean = synchronized(lock) {
        val ultimo = prefs.getLong(clave, 0L)
        if (ultimo > 0L && (ahoraMs - ultimo) < cooldownMs) {
            return false
        }
        val ed = prefs.edit().putLong(clave, ahoraMs)
        podarAntiguasLocked(prefs, ed, ahoraMs)
        ed.apply()
        true
    }

    private fun podarAntiguasLocked(prefs: SharedPreferences, ed: SharedPreferences.Editor, ahoraMs: Long) {
        val todas = prefs.all
        if (todas.size <= MAX_ENTRADAS_DEDUP) return
        val expiradas = todas.entries
            .filter { (_, v) -> v is Long && (ahoraMs - v) >= COOLDOWN_OBRA_MS }
            .map { it.key }
        expiradas.forEach { ed.remove(it) }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_DEDUP, Context.MODE_PRIVATE)

    @SuppressLint("MissingPermission")
    private fun despacharNotificacion(
        context: Context,
        notificationId: Int,
        titulo: String,
        mensaje: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val concedido = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!concedido) return
        }

        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(titulo)
                .setContentText(mensaje)
                .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            try {
                NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            } catch (e: SecurityException) {
                // Permiso de notificaciones denegado en tiempo de ejecución
            }
        }
    }
}

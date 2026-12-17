package com.renea.arete_social.feature.juegos.mesh

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.renea.arete_social.MainActivity
import com.renea.arete_social.R

private const val CANAL = "arete_michi_invitaciones"
private const val PREFIJO = "michi-invitacion:"
private const val ID = 1
internal const val ACCION_ABRIR_INVITACION_MICHI = "com.renea.arete_social.ABRIR_INVITACION_MICHI"

internal class NotificacionesInvitacionesMichi(private val context: Context) {
    fun aplicar(aviso: AvisoInvitacionMichi) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val clave = aviso.clave
        val tag = "$PREFIJO${clave.canal}|${clave.par}|${clave.sesion}"
        when (aviso) {
            is AvisoInvitacionMichi.Retirada -> manager.cancel(tag, ID)
            is AvisoInvitacionMichi.Nueva -> mostrar(manager, tag, aviso)
        }
    }

    private fun mostrar(manager: NotificationManager, tag: String, aviso: AvisoInvitacionMichi.Nueva) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        manager.createNotificationChannel(
            NotificationChannel(CANAL, "Invitaciones de juegos de Michi", NotificationManager.IMPORTANCE_HIGH)
        )
        val titulo = "${aviso.nombre.ifBlank { "Alguien cercano" }} te invita a jugar"
        val cuerpo = "${aviso.modo.titulo} · Toca para ver la invitación"
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            aviso.idApertura?.let {
                action = ACCION_ABRIR_INVITACION_MICHI
                data = Uri.Builder().scheme("arete").authority("invitacion-michi").appendPath(it).build()
            }
        }
        val abrirArete = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )
        val notificacion = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cuerpo))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setTimeoutAfter(DURACION_AVISO_JUEGO_MS)
            .setContentIntent(abrirArete)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(tag, ID, notificacion)
        } catch (_: SecurityException) {
            // Android puede revocar el permiso entre la comprobación y el envío.
        }
    }

    fun retirarTodas() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        for (notificacion in manager.activeNotifications) {
            if (notificacion.tag?.startsWith(PREFIJO) == true) manager.cancel(notificacion.tag, notificacion.id)
        }
    }
}

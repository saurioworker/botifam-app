package es.botifam.avisos

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import es.botifam.MainActivity
import es.botifam.R
import es.botifam.dominio.avisos.ContenidoAviso
import es.botifam.dominio.avisos.NotificacionToma
import es.botifam.dominio.avisos.TipoAviso

/** Canales y notificaciones de recordatorio y de toma vencida (F010, ADR-004). */
object Notificaciones {
    const val CANAL_RECORDATORIOS = "recordatorios"
    /** Con sonido de alarma y vibración (D-045). Sustituye al canal «alarma» de la primera entrega, que no vibraba. */
    const val CANAL_ALARMA = "alarma_toma"
    const val CANAL_VENCIDAS = "vencidas"
    const val CANAL_BOTIQUIN = "botiquin"

    /** Petición desde una notificación: abrir la hoja de esa toma en Hoy (D-088). */
    const val EXTRA_TOMA = "toma"
    const val EXTRA_ACCION = "accion"
    const val ACCION_REALIZAR = "realizar"
    const val ACCION_OMITIR = "omitir"
    const val ACCION_POSPONER = "posponer"

    /** Los cuatro canales de ADR-004; el usuario puede silenciar cada uno por separado. */
    fun crearCanales(context: Context) {
        val gestor = context.getSystemService(NotificationManager::class.java)
        gestor.deleteNotificationChannel("alarma")
        val alarma = NotificationChannel(CANAL_ALARMA, context.getString(R.string.canal_alarma), NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
        }
        gestor.createNotificationChannels(
            listOf(
                NotificationChannel(CANAL_RECORDATORIOS, context.getString(R.string.canal_recordatorios), NotificationManager.IMPORTANCE_HIGH),
                alarma,
                NotificationChannel(CANAL_VENCIDAS, context.getString(R.string.canal_vencidas), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CANAL_BOTIQUIN, context.getString(R.string.canal_botiquin), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** Una notificación por toma (BR-090b). Sin permiso no se muestra nada y la app sigue funcionando (BR-093). */
    fun mostrar(context: Context, avisos: List<ContenidoAviso>) {
        val gestor = NotificationManagerCompat.from(context)
        if (!gestor.areNotificationsEnabled()) {
            Log.i(TAG, "Notificaciones desactivadas: ${avisos.size} avisos sin mostrar")
            return
        }
        avisos.forEach { a ->
            val tomaId = a.aviso.tomaId
            val vencida = a.aviso.tipo == TipoAviso.Vencida
            val constructor = NotificationCompat.Builder(context, if (vencida) CANAL_VENCIDAS else CANAL_RECORDATORIOS)
                .setSmallIcon(R.drawable.ic_notificacion)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // Fija: tocarla o pulsar una acción no la retira; se retira al registrar la toma (D-168, BR-090c).
                .setOngoing(true)
                .setContentIntent(abrir(context, null, null))
                .addAction(0, context.getString(R.string.accion_realizada), abrir(context, tomaId, ACCION_REALIZAR))
                .addAction(0, context.getString(R.string.accion_omitida), abrir(context, tomaId, ACCION_OMITIR))
            if (vencida) {
                // El aviso de toma vencida sustituye al recordatorio y no ofrece «Posponer» (D-161, BR-090c).
                gestor.cancel(id(tomaId, false))
                constructor.setContentTitle(context.getString(R.string.aviso_vencida_titulo, a.miembro, a.medicamento))
                    .setContentText(context.getString(R.string.aviso_vencida_texto, a.dosis, a.hora))
            } else {
                constructor.setContentTitle(context.getString(R.string.aviso_titulo, a.miembro, a.medicamento))
                    .setContentText(context.getString(R.string.aviso_recordatorio, a.dosis, a.hora))
                    .addAction(0, context.getString(R.string.accion_posponer), abrir(context, tomaId, ACCION_POSPONER))
            }
            // La toma y el tipo permiten leerla después de la bandeja para retirarla (D-168).
            constructor.addExtras(
                Bundle().apply {
                    putString(EXTRA_NOTIF_TOMA, tomaId)
                    putString(EXTRA_NOTIF_TIPO, a.aviso.tipo.name)
                },
            )
            try {
                gestor.notify(id(tomaId, vencida), constructor.build())
            } catch (e: SecurityException) {
                Log.w(TAG, "Permiso de notificaciones retirado", e)
            }
        }
    }

    /** Recordatorios y avisos de toma vencida de BotiFam que siguen en la bandeja (leídos de sus extras, D-168). */
    fun visibles(context: Context): List<NotificacionToma> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.mapNotNull { n ->
            val extras = n.notification.extras
            val tomaId = extras.getString(EXTRA_NOTIF_TOMA) ?: return@mapNotNull null
            val tipo = when (extras.getString(EXTRA_NOTIF_TIPO)) {
                TipoAviso.Recordatorio.name -> TipoAviso.Recordatorio
                TipoAviso.Vencida.name -> TipoAviso.Vencida
                else -> return@mapNotNull null
            }
            NotificacionToma(tomaId, tipo)
        }

    /** Retira esas notificaciones (D-168). */
    fun retirar(context: Context, notificaciones: List<NotificacionToma>) {
        val gestor = NotificationManagerCompat.from(context)
        notificaciones.forEach { gestor.cancel(id(it.tomaId, it.tipo == TipoAviso.Vencida)) }
    }

    private const val EXTRA_NOTIF_TOMA = "es.botifam.toma"
    private const val EXTRA_NOTIF_TIPO = "es.botifam.tipo"

    /** Identificador estable por toma y tipo (ADR-004). */
    private fun id(tomaId: String, vencida: Boolean) = ((if (vencida) "v" else "r") + tomaId).hashCode()

    /** Abre la app: en Hoy, o en la hoja de confirmación de la toma (D-088). */
    private fun abrir(context: Context, tomaId: String?, accion: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (tomaId != null && accion != null) {
            intent.setData("botifam://toma/$tomaId/$accion".toUri()).putExtra(EXTRA_TOMA, tomaId).putExtra(EXTRA_ACCION, accion)
        }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

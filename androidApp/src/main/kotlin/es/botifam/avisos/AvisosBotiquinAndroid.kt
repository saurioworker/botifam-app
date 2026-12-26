package es.botifam.avisos

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import es.botifam.MainActivity
import es.botifam.R
import es.botifam.botiFam
import es.botifam.dominio.botiquin.AvisoBotiquin
import es.botifam.dominio.botiquin.cantidadConUnidad
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Notificaciones de stock y caducidad, una vez cuando aparecen (D-089, BR-066b, D-115). */
object AvisosBotiquinAndroid {
    const val EXTRA_MEDICAMENTO = "medicamento"
    private const val TAG_BOTIQUIN = "botiquin"
    private val cerrojo = Mutex()

    suspend fun revisar(context: Context) = cerrojo.withLock {
        val app = context.botiFam
        val r = app.gestionAvisosBotiquin.revisar(appVisible = app.enPrimerPlano)
        val gestor = NotificationManagerCompat.from(context)
        r.retirar.forEach { gestor.cancel(TAG_BOTIQUIN, it.hashCode()) }
        if (r.notificar.isNotEmpty()) Log.i(TAG, "Avisos del botiquín: ${r.notificar.map { it.clave }}")
        if (!gestor.areNotificationsEnabled()) return@withLock
        r.notificar.forEach { n ->
            val m = n.medicamento
            val unidad = m.datos.unidad
            val (titulo, texto) = when (val a = n.aviso) {
                is AvisoBotiquin.StockBajo -> R.string.botiquin_stock_titulo to context.getString(R.string.botiquin_stock_texto, cantidadConUnidad(a.utilizables, unidad))
                is AvisoBotiquin.CaducaPronto -> R.string.botiquin_pronto_titulo to context.getString(R.string.botiquin_pronto_texto, mesAnio(a.envase.caducidad))
                is AvisoBotiquin.Caducado -> R.string.botiquin_caducado_titulo to context.getString(R.string.botiquin_caducado_texto, cantidadConUnidad(a.envase.cantidad, unidad))
            }
            val abrir = PendingIntent.getActivity(
                context, n.clave.hashCode(),
                Intent(context, MainActivity::class.java).setData("botifam://medicamento/${m.id}".toUri()).putExtra(EXTRA_MEDICAMENTO, m.id)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notificacion = NotificationCompat.Builder(context, Notificaciones.CANAL_BOTIQUIN)
                .setSmallIcon(R.drawable.ic_notificacion)
                .setContentTitle(context.getString(titulo, m.nombreCompleto))
                .setContentText(texto)
                .setContentIntent(abrir)
                .setAutoCancel(true)
                .build()
            try {
                gestor.notify(TAG_BOTIQUIN, n.clave.hashCode(), notificacion)
            } catch (e: SecurityException) {
                Log.w(TAG, "Permiso de notificaciones retirado", e)
            }
        }
    }

    private fun mesAnio(m: kotlinx.datetime.YearMonth?) = m?.let { "${(it.month.ordinal + 1).toString().padStart(2, '0')}/${it.year}" }.orEmpty()
}

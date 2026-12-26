package es.botifam.avisos

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import es.botifam.dominio.avisos.PlanAvisos
import es.botifam.dominio.avisos.TipoAviso
import androidx.core.net.toUri
import es.botifam.botiFam
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val TAG = "BotiFam"

/**
 * Reconciliación de las alarmas del sistema con el plan de avisos (ADR-004): una alarma por instante
 * con avisos; exacta si hay permiso y aproximada si no. Se cancela lo futuro que sobra (no un instante ya
 * llegado, D-177) y se programa lo que falta. Los instantes programados se recuerdan para poder cancelarlos.
 */
object Avisos {
    private const val ACCION_AVISO = "es.botifam.AVISO"
    private const val MARGEN_APROXIMADO_MS = 10 * 60 * 1000L
    private const val PREFERENCIAS = "avisos"
    private const val CLAVE_INSTANTES = "instantes"
    private const val CLAVE_ALARMAS = "alarmas"
    private val cerrojo = Mutex()

    fun alarmasExactas(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** La alarma de toma necesita alarmas exactas y notificaciones; si no, recordatorio normal (BR-098, D-099). */
    fun alarmaDisponible(context: Context): Boolean =
        alarmasExactas(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    suspend fun reconciliar(context: Context) = cerrojo.withLock {
        val app = context.botiFam
        val disponible = alarmaDisponible(context)
        val plan = app.gestionAvisos.plan(disponible)
        val (alarmas, normales) = plan.partition { it.tipo == TipoAviso.Alarma }
        val nuevos = normales.map { it.instante.toEpochMilliseconds() }.toSet()
        val nuevasAlarmas = alarmas.map { it.instante.toEpochMilliseconds() }.toSet()
        val preferencias = context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
        fun leer(clave: String) = preferencias.getStringSet(clave, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        val anteriores = leer(CLAVE_INSTANTES)
        val alarmasAnteriores = leer(CLAVE_ALARMAS)
        // Solo se cancela lo futuro que sale del plan: un instante ya llegado que el sistema aún no ha emitido
        // se deja, y al emitirse `dePara` recalcula qué notificar (D-177, BR-092). `ahora` se lee tras el plan.
        val ahora = app.reloj.ahora()
        PlanAvisos.instantesACancelar(anteriores.ms(), nuevos.ms(), ahora).forEach { cancelar(context, it.toEpochMilliseconds()) }
        (alarmasAnteriores - nuevasAlarmas).forEach { AlarmaToma.cancelar(context, it) }
        val exactas = alarmasExactas(context)
        nuevos.forEach { programar(context, it, exactas) }
        nuevasAlarmas.forEach { AlarmaToma.programar(context, it) }
        preferencias.edit {
            putStringSet(CLAVE_INSTANTES, nuevos.map { it.toString() }.toSet())
            putStringSet(CLAVE_ALARMAS, nuevasAlarmas.map { it.toString() }.toSet())
        }
        // Se retiran las notificaciones de tomas resueltas o eliminadas y el recordatorio de una pospuesta (D-168, D-161).
        Notificaciones.retirar(context, app.gestionAvisos.aRetirar(Notificaciones.visibles(context)))
        // La alarma que suena o sigue en la bandeja: lista, silenciado y retirada (D-178(6)–(8)).
        AlarmaToma.revisar(context)
        Log.i(
            TAG,
            "Reconciliación: ${nuevos.size} instantes y ${nuevasAlarmas.size} alarmas de toma (${plan.size} avisos), " +
                "exactas=$exactas, alarma disponible=$disponible",
        )
    }

    private fun Set<Long>.ms(): Set<Instant> = mapTo(mutableSetOf()) { Instant.fromEpochMilliseconds(it) }

    fun instante(intent: Intent): Instant? = intent.data?.lastPathSegment?.toLongOrNull()?.let { Instant.fromEpochMilliseconds(it) }

    private fun programar(context: Context, ms: Long, exacta: Boolean) {
        val alarmas = context.getSystemService(AlarmManager::class.java)
        val pendiente = PendingIntent.getBroadcast(context, 0, intent(context, ms), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (exacta) alarmas.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pendiente)
        else alarmas.setWindow(AlarmManager.RTC_WAKEUP, ms, MARGEN_APROXIMADO_MS, pendiente)
    }

    private fun cancelar(context: Context, ms: Long) {
        val pendiente = PendingIntent.getBroadcast(context, 0, intent(context, ms), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pendiente)
        pendiente.cancel()
    }

    // El URI distingue un PendingIntent por instante.
    private fun intent(context: Context, ms: Long) =
        Intent(context, AvisoReceiver::class.java).setAction(ACCION_AVISO).setData("botifam://aviso/$ms".toUri())
}

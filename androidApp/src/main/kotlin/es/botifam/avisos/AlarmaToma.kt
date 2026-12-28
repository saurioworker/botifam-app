package es.botifam.avisos

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.service.notification.StatusBarNotification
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
import es.botifam.dominio.avisos.ContenidoAviso
import es.botifam.dominio.avisos.TipoAviso
import es.botifam.dominio.avisos.TomaEnAlarma
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime

/**
 * Alarma de toma (F010; D-044, D-045, D-047, D-165, D-178, BR-094..099): una alarma de reloj por instante, con
 * sonido continuo y pantalla completa sobre el bloqueo. La notificación solo ofrece «Silenciar» y guarda en sus
 * extras las tomas que lista (id y hora prevista con que se listó) y si está silenciada (ADR-004).
 */
object AlarmaToma {
    private const val ACCION_SONAR = "es.botifam.ALARMA_TOMA"
    private const val ACCION_ATENDER = "es.botifam.ATENDER_ALARMA"
    private const val EXTRA_ACCION = "accion"
    const val EXTRA_INSTANTE = "instante"

    /** Única acción de la notificación mientras suena (D-178(1)); sustituye a «Realizada», «Omitida» y «Detener». */
    const val SILENCIAR = "silenciar"

    /** Serializa la lectura y la publicación de la notificación entre `silenciar` y `revisar` (D-178(2)). */
    private val cerrojo = Any()

    private val _silenciadas = MutableStateFlow<Set<Long>>(emptySet())

    /** Instantes de alarma silenciados mientras vive el proceso; la pantalla los observa. */
    val silenciadas: StateFlow<Set<Long>> = _silenciadas.asStateFlow()

    /** Notificación de alarma visible con lista: su instante, las tomas que lista y si está silenciada. */
    data class AlarmaVisible(val instante: Long, val listadas: List<TomaEnAlarma>, val silenciada: Boolean)

    private val _llegadas = MutableSharedFlow<AlarmaVisible>(extraBufferCapacity = 64)

    /**
     * Cada alarma que suena en el proceso, con su instante y las tomas que lista; `sonar` la emite tras publicar
     * (D-234(1), (4)). La pantalla abierta la añade sin leer la bandeja, donde `notify` deja la notificación de forma
     * asíncrona. Sin reproducción: quien se suscribe después vuelve a leer la bandeja. Con búfer, para que dos llegadas
     * seguidas no se fundan en una.
     */
    val llegadas: SharedFlow<AlarmaVisible> = _llegadas.asSharedFlow()

    /**
     * Notificaciones de alarma visibles con lista, por instante ascendente. Anota las silenciadas en [silenciadas]
     * (#15) y retira las de la versión anterior, sin lista.
     */
    fun leerTodas(context: Context): List<AlarmaVisible> {
        val gestor = context.getSystemService(NotificationManager::class.java)
        val todas = gestor.activeNotifications.filter { it.tag == TAG_ALARMA }.mapNotNull { n ->
            val listadas = listadas(n)
            if (listadas == null) {
                // Versión anterior, sin lista de tomas: no hay nada que mostrar.
                gestor.cancel(TAG_ALARMA, n.id)
                return@mapNotNull null
            }
            val ms = n.notification.extras.getLong(EXTRA_INSTANTE_NOTIF, -1L).takeIf { it > 0 } ?: return@mapNotNull null
            AlarmaVisible(ms, listadas, n.notification.extras.getBoolean(EXTRA_SILENCIADA, false))
        }.sortedBy { it.instante }
        val silenciadasVisibles = todas.filter { it.silenciada }.map { it.instante }
        if (silenciadasVisibles.isNotEmpty()) _silenciadas.update { it + silenciadasVisibles }
        return todas
    }

    /** Anota en [silenciadas] los `instantes` cuya notificación ya no está en la bandeja; las visibles mandan (#15). */
    fun recordarSilenciadas(context: Context, instantes: Collection<Long>) {
        val visibles = context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.tag == TAG_ALARMA }
            .map { it.notification.extras.getLong(EXTRA_INSTANTE_NOTIF, -1L) }
            .toSet()
        val retiradas = instantes.filter { it !in visibles }
        if (retiradas.isNotEmpty()) _silenciadas.update { it + retiradas }
    }

    /** Programa la alarma de reloj del instante (como en la PoC, C12). */
    fun programar(context: Context, ms: Long) {
        val mostrar = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(ms, mostrar), sonar(context, ms, PendingIntent.FLAG_UPDATE_CURRENT)!!)
    }

    fun cancelar(context: Context, ms: Long) {
        val p = sonar(context, ms, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(p)
        p.cancel()
    }

    fun instante(intent: Intent): Long? = intent.data?.lastPathSegment?.toLongOrNull()

    /** «03:00» en la zona actual. */
    fun horaDe(context: Context, ms: Long): String {
        val t = Instant.fromEpochMilliseconds(ms).toLocalDateTime(context.botiFam.reloj.zona()).time
        return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }

    fun accion(intent: Intent): String? = intent.getStringExtra(EXTRA_ACCION)

    /** Tomas pendientes de la alarma del instante según el plan; vacío si ya se resolvieron todas. */
    suspend fun tomas(context: Context, ms: Long): List<ContenidoAviso> =
        context.botiFam.gestionAvisos.dePara(Instant.fromEpochMilliseconds(ms), Avisos.alarmaDisponible(context))
            .filter { it.aviso.tipo == TipoAviso.Alarma }

    /**
     * Suena: notificación de alarma con pantalla completa, o aviso destacado si el sistema no lo permite
     * (BR-098). Lista las tomas del instante con la hora prevista con que se listan (D-178(6)).
     */
    suspend fun sonar(context: Context, ms: Long) {
        val tomas = tomas(context, ms)
        Log.i(TAG, "Alarma de toma de ${Instant.fromEpochMilliseconds(ms)}: ${tomas.size} tomas")
        if (tomas.isEmpty()) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val previsto = context.botiFam.gestionTomas.observar().first().associate { it.id to it.previsto }
        val listadas = tomas.mapNotNull { c -> previsto[c.aviso.tomaId]?.let { TomaEnAlarma(c.aviso.tomaId, it) } }
        if (listadas.isEmpty()) return
        _silenciadas.update { it - ms }
        publicar(context, ms, listadas, contenido(context, listadas), silenciada = false, soloUnaVez = false)
        // Avisa a la pantalla de alarma abierta con los datos de la alarma, que añade su tarjeta sin esperar a que la
        // notificación figure en la bandeja (D-234(1), (4)).
        _llegadas.emit(AlarmaVisible(ms, listadas, silenciada = false))
    }

    /**
     * Silencia la alarma del instante (BR-096, D-178(2)). Si su notificación está en la bandeja y aún suena, la
     * cancela (es lo que corta el sonido insistente) y la publica de nuevo con la misma lista, sin sonido, sin
     * pantalla completa, sin acciones y fija. Una notificación de la versión anterior, sin lista, se retira.
     */
    fun silenciar(context: Context, ms: Long) {
        _silenciadas.update { it + ms }
        synchronized(cerrojo) {
            val n = visible(context, ms) ?: return
            val gestor = NotificationManagerCompat.from(context)
            val listadas = listadas(n)
            if (listadas == null) {
                gestor.cancel(TAG_ALARMA, n.id)
                return
            }
            if (n.notification.extras.getBoolean(EXTRA_SILENCIADA, false)) return
            gestor.cancel(TAG_ALARMA, n.id)
            publicar(context, ms, listadas, Contenido.de(n.notification), silenciada = true, soloUnaVez = false)
        }
        Log.i(TAG, "Alarma de toma de ${Instant.fromEpochMilliseconds(ms)} silenciada")
    }

    /**
     * Aplica `GestionAvisos.revisarAlarma` a cada notificación de alarma visible (D-178(6)–(8), (12)): sin
     * pendientes, la retira; si alguna toma salió por resolverse, posponerse o eliminarse, la silencia con la
     * lista nueva; si solo cambió la lista (una toma venció), la publica de nuevo conservando su estado. Las
     * que no están en la bandeja no se tocan: una alarma deslizada no vuelve, tampoco silenciada (#14, D-234(13)).
     */
    suspend fun revisar(context: Context) {
        val gestor = context.getSystemService(NotificationManager::class.java)
        gestor.activeNotifications.filter { it.tag == TAG_ALARMA }.forEach { n ->
            val ms = n.notification.extras.getLong(EXTRA_INSTANTE_NOTIF, -1L).takeIf { it > 0 } ?: return@forEach
            val listadas = listadas(n) ?: return@forEach
            val silenciada = n.notification.extras.getBoolean(EXTRA_SILENCIADA, false)
            val r = context.botiFam.gestionAvisos.revisarAlarma(listadas)
            when {
                r.pendientes.isEmpty() -> {
                    // Si la última toma salió por resolverse, posponerse o eliminarse, la alarma queda silenciada
                    // (BR-096, D-178(6), (8)); si solo venció, no (D-178(13)).
                    if (r.silenciar) _silenciadas.update { it + ms }
                    gestor.cancel(TAG_ALARMA, n.id)
                    Log.i(TAG, "Alarma de toma de ${Instant.fromEpochMilliseconds(ms)} retirada: sin tomas pendientes")
                }
                (r.silenciar && !silenciada) || r.pendientes != listadas -> {
                    // Silenciada por otra vía (D-178(6), (8)) o con la lista nueva. El contenido se calcula antes del
                    // cerrojo, que no admite suspender.
                    if (r.silenciar) _silenciadas.update { it + ms }
                    val nuevo = contenido(context, r.pendientes)
                    // Si se silenció mientras se leía la base, se respeta (BR-096, D-178(2)); si ya no está en la
                    // bandeja (deslizada), no se repone (#14, D-178(12), D-234(13)). El cerrojo impide que
                    // `silenciar` se cuele entre la comprobación y la publicación.
                    synchronized(cerrojo) {
                        val actual = visible(context, ms) ?: return@forEach
                        val visibleSilenciada = actual.notification.extras.getBoolean(EXTRA_SILENCIADA, false)
                        val yaSilenciada = silenciada || visibleSilenciada || ms in _silenciadas.value
                        // Aún suena pero ya se pidió silenciar: se cancela, que es lo que corta el sonido insistente.
                        if (yaSilenciada && !visibleSilenciada) gestor.cancel(TAG_ALARMA, n.id)
                        publicar(context, ms, r.pendientes, nuevo, silenciada = yaSilenciada, soloUnaVez = true)
                    }
                    if (r.silenciar) Log.i(TAG, "Alarma de toma de ${Instant.fromEpochMilliseconds(ms)} silenciada por otra vía")
                }
            }
        }
    }

    const val TAG_ALARMA = "alarma"
    private const val EXTRA_INSTANTE_NOTIF = "es.botifam.instante"
    private const val EXTRA_IDS = "es.botifam.alarma.ids"
    private const val EXTRA_PREVISTOS = "es.botifam.alarma.previstos"
    private const val EXTRA_SILENCIADA = "es.botifam.alarma.silenciada"

    /** Título y textos de la notificación. */
    private data class Contenido(val titulo: CharSequence?, val texto: CharSequence?, val largo: CharSequence?) {
        companion object {
            fun de(n: Notification) = Contenido(
                n.extras.getCharSequence(Notification.EXTRA_TITLE),
                n.extras.getCharSequence(Notification.EXTRA_TEXT),
                n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            )
        }
    }

    /** Solo las tomas listadas, con miembro, medicamento y dosis (BR-097); el estado se entiende «Pendiente» (UX-03). */
    private suspend fun contenido(context: Context, listadas: List<TomaEnAlarma>): Contenido {
        val tarjetas = context.botiFam.gestionAvisos.tarjetasAlarma(listadas)
        val primera = listadas.first().previsto.toLocalDateTime(context.botiFam.reloj.zona()).time
        val hora = "${primera.hour.toString().padStart(2, '0')}:${primera.minute.toString().padStart(2, '0')}"
        return Contenido(
            context.getString(R.string.alarma_titulo, hora),
            tarjetas.joinToString(" · ") { "${it.miembro}: ${it.medicamento}, ${it.dosis}" },
            tarjetas.joinToString("\n") { "${it.miembro} · ${it.medicamento} · ${it.dosis}" },
        )
    }

    private fun visible(context: Context, ms: Long): StatusBarNotification? =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.tag == TAG_ALARMA && it.id == ms.toInt() }

    private fun listadas(n: StatusBarNotification): List<TomaEnAlarma>? {
        val ids = n.notification.extras.getStringArray(EXTRA_IDS) ?: return null
        val previstos = n.notification.extras.getLongArray(EXTRA_PREVISTOS) ?: return null
        if (ids.size != previstos.size) return null
        return ids.indices.map { TomaEnAlarma(ids[it], Instant.fromEpochMilliseconds(previstos[it])) }
    }

    /**
     * Publica la notificación de alarma del instante. Sonando: pantalla completa, «Silenciar» y `FLAG_INSISTENT`;
     * con `soloUnaVez` (actualización de la lista) no vuelve a alertar. Silenciada: `setSilent`, sin pantalla
     * completa ni acciones (D-178(1), (2)). Siempre fija (D-168, UX-39) y al tocarla abre la pantalla de alarma.
     */
    private fun publicar(context: Context, ms: Long, listadas: List<TomaEnAlarma>, contenido: Contenido, silenciada: Boolean, soloUnaVez: Boolean) {
        val gestor = NotificationManagerCompat.from(context)
        if (!gestor.areNotificationsEnabled()) return
        val pantalla = PendingIntent.getActivity(
            context, ms.toInt(),
            Intent(context, AlarmaActivity::class.java).setData("botifam://alarma/$ms".toUri()).putExtra(EXTRA_INSTANTE, ms)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val constructor = NotificationCompat.Builder(context, Notificaciones.CANAL_ALARMA)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(contenido.titulo)
            .setContentText(contenido.texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contenido.largo))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pantalla)
        if (silenciada) {
            constructor.setSilent(true)
        } else {
            constructor.setFullScreenIntent(pantalla, true)
                .setOnlyAlertOnce(soloUnaVez)
                .addAction(0, context.getString(R.string.accion_silenciar), accionPendiente(context, ms, SILENCIAR))
        }
        val notificacion = constructor.build()
        if (!silenciada) notificacion.flags = notificacion.flags or Notification.FLAG_INSISTENT
        notificacion.extras.putLong(EXTRA_INSTANTE_NOTIF, ms)
        notificacion.extras.putStringArray(EXTRA_IDS, listadas.map { it.tomaId }.toTypedArray())
        notificacion.extras.putLongArray(EXTRA_PREVISTOS, listadas.map { it.previsto.toEpochMilliseconds() }.toLongArray())
        notificacion.extras.putBoolean(EXTRA_SILENCIADA, silenciada)
        try {
            gestor.notify(TAG_ALARMA, ms.toInt(), notificacion)
        } catch (e: SecurityException) {
            Log.w(TAG, "Permiso de notificaciones retirado", e)
        }
    }

    private fun sonar(context: Context, ms: Long, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, AlarmaReceiver::class.java).setAction(ACCION_SONAR).setData("botifam://alarma/$ms".toUri()),
        flags or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun accionPendiente(context: Context, ms: Long, accion: String): PendingIntent = PendingIntent.getBroadcast(
        context, (ms.toString() + accion).hashCode(),
        Intent(context, AccionAlarmaReceiver::class.java).setAction(ACCION_ATENDER).setData("botifam://alarma/$ms".toUri())
            .putExtra(EXTRA_ACCION, accion),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

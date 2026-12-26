package es.botifam.dominio.avisos

import es.botifam.dominio.grupo.Escalado
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Recordatorio normal, aviso de toma vencida o alarma de toma (D-044, D-047). */
enum class TipoAviso { Recordatorio, Vencida, Alarma }

/** Un aviso programable: a qué hora y de qué toma (ADR-004). */
data class Aviso(val instante: Instant, val tipo: TipoAviso, val tomaId: String)

/**
 * Notificación de toma que sigue en la bandeja: de qué toma y de qué tipo (D-168, ADR-004).
 * `tipo` es `Recordatorio` o `Vencida`; la alarma de toma se retira por su cuenta (`AlarmaToma`).
 */
data class NotificacionToma(val tomaId: String, val tipo: TipoAviso)

/**
 * Ajustes que deciden la alarma de toma: la franja de cada miembro (D-146) y el escalado del grupo (D-047).
 * `franja` se aplica a los miembros que no figuran en `franjas`.
 */
data class AjustesAlarma(
    val franja: FranjaAlarma,
    val escalado: Escalado,
    val franjas: Map<String, FranjaAlarma> = emptyMap(),
) {
    fun franjaDe(miembroId: String): FranjaAlarma = franjas[miembroId] ?: franja
}

/**
 * Plan de avisos (ADR-004): función pura que decide qué avisar y cuándo a partir de las tomas guardadas.
 * - A la hora prevista de cada toma pendiente: alarma si su tratamiento está marcado, la franja está
 *   activada y la hora local cae dentro (D-044, BR-094, BR-095); si no, recordatorio normal (BR-090b).
 * - Escalado: una toma de un tratamiento marcado avisada con recordatorio suena como alarma a su hora
 *   prevista más el tiempo de escalado, si no ha vencido antes (D-047, BR-094a).
 * - Aviso de toma vencida al vencer una pendiente (D-042, BR-046a); nunca usa alarma (BR-099).
 * - Sin alarma disponible (permisos), todo es recordatorio normal (BR-098, D-099).
 * - Los avisos cuya hora ya pasó no se emiten (D-099); tampoco, por tanto, una alarma ya detenida.
 */
object PlanAvisos {
    fun calcular(
        tomas: List<Toma>,
        tratamientos: List<Tratamiento>,
        ahora: Instant,
        zona: TimeZone,
        ajustes: AjustesAlarma? = null,
        alarmaDisponible: Boolean = false,
    ): List<Aviso> {
        val porTratamiento = tomas.groupBy { it.tratamientoId }
        val tratamiento = tratamientos.associateBy { it.id }
        return tomas.filter { it.estado == EstadoToma.Pendiente }.flatMap { t ->
            val tr = tratamiento[t.tratamientoId] ?: return@flatMap emptyList()
            val vence = vencimiento(t, tr, porTratamiento[tr.id].orEmpty(), zona)
            val marcada = alarmaDisponible && ajustes != null && tr.conAlarma
            val franja = ajustes?.franjaDe(tr.miembroId)
            val enFranja = marcada && franja!!.activa && franja.contiene(t.previsto.toLocalDateTime(zona).time)
            val escalado = if (marcada && !enFranja && ajustes.escalado.activo) {
                (t.previsto + ajustes.escalado.minutos.minutes).takeIf { it < vence }
            } else {
                null
            }
            listOfNotNull(
                Aviso(t.previsto, if (enFranja) TipoAviso.Alarma else TipoAviso.Recordatorio, t.id),
                escalado?.let { Aviso(it, TipoAviso.Alarma, t.id) },
                Aviso(vence, TipoAviso.Vencida, t.id),
            ).filter { it.instante > ahora }
        }.sortedBy { it.instante }
    }

    /**
     * Vencimiento de una toma pendiente (D-042, D-093, D-113, D-160):
     * - intervalo: su hora prevista actual más el intervalo;
     * - otras modalidades: la hora de la pauta (`horaPauta`) de la siguiente toma del tratamiento tras la hora
     *   de la pauta de esta, de modo que posponer la siguiente no cambia el vencimiento de la anterior; o la
     *   siguiente según la pauta si aún no existe;
     * - sin toma siguiente (fin del tratamiento o suspensión): 24 horas después de su hora de la pauta; la
     *   última toma de la última fecha marcada de un calendario, después de su hora prevista actual, que avanza
     *   al posponer (D-093).
     */
    fun vencimiento(toma: Toma, t: Tratamiento, delTratamiento: List<Toma>, zona: TimeZone): Instant {
        val pauta = t.pauta
        if (pauta is Pauta.Intervalo) return toma.previsto + pauta.minutos.minutes
        val desde = toma.horaPauta
        delTratamiento.filter { it.id != toma.id && it.horaPauta > desde }.minByOrNull { it.horaPauta }?.let { return it.horaPauta }
        return siguienteSegunPauta(desde, t, zona) ?: ((if (ultimaDelCalendario(desde, pauta, zona)) toma.previsto else desde) + 24.hours)
    }

    /**
     * Avisos que se notifican al emitirse el instante `instante` en el momento `ahora` (D-177, BR-092):
     * los de `calcular(tomas, tratamientos, Instant.DISTANT_PAST, zona, ajustes, alarmaDisponible)` con ese
     * instante, es decir, solo de tomas que siguen pendientes y cuya hora o vencimiento sigue siendo ese,
     * quitando los `Recordatorio` de tomas ya vencidas en `ahora` (`vencimiento(...) <= ahora`), que cubre el
     * aviso de toma vencida (D-161). No filtra `Vencida` ni `Alarma`.
     */
    fun alEmitir(
        instante: Instant,
        tomas: List<Toma>,
        tratamientos: List<Tratamiento>,
        ahora: Instant,
        zona: TimeZone,
        ajustes: AjustesAlarma? = null,
        alarmaDisponible: Boolean = false,
    ): List<Aviso> {
        val todos = calcular(tomas, tratamientos, Instant.DISTANT_PAST, zona, ajustes, alarmaDisponible)
        // El vencimiento de cada toma pendiente es el instante de su aviso de toma vencida.
        val vence = todos.filter { it.tipo == TipoAviso.Vencida }.associate { it.tomaId to it.instante }
        return todos.filter { a ->
            a.instante == instante && !(a.tipo == TipoAviso.Recordatorio && vence[a.tomaId]?.let { it <= ahora } == true)
        }
    }

    /**
     * Instantes de recordatorio o aviso de toma vencida que la reconciliación cancela (D-177, ADR-004
     * punto 4): los de `anteriores` que no están en `nuevos` y son posteriores a `ahora`. Un instante que ya
     * llegó (`<= ahora`) no se cancela aunque el sistema no lo haya emitido. `ahora` debe leerse después de
     * calcular `nuevos`, para que un instante que pasa entre ambas lecturas no se cancele.
     */
    fun instantesACancelar(anteriores: Set<Instant>, nuevos: Set<Instant>, ahora: Instant): Set<Instant> =
        (anteriores - nuevos).filter { it > ahora }.toSet()

    /**
     * Notificaciones de `visibles` que hay que retirar (D-168, BR-090c, D-161), en el orden de `visibles`:
     * - la toma no está en `tomas` (eliminada, D-132, F011): las dos clases;
     * - la toma está realizada u omitida, sea cual sea su fecha: las dos clases;
     * - `Recordatorio` de una pendiente cuya hora prevista es posterior a `ahora` (pospuesta).
     * Una pendiente atrasada conserva su recordatorio y su aviso de vencida. Nunca devuelve `Alarma`.
     */
    fun aRetirar(visibles: List<NotificacionToma>, tomas: List<Toma>, ahora: Instant): List<NotificacionToma> {
        val toma = tomas.associateBy { it.id }
        return visibles.filter { n ->
            if (n.tipo == TipoAviso.Alarma) return@filter false
            val t = toma[n.tomaId] ?: return@filter true
            t.estado != EstadoToma.Pendiente || (n.tipo == TipoAviso.Recordatorio && t.previsto > ahora)
        }
    }

    /** Si `desde` es la última toma de la última fecha marcada de un calendario: su pauta no prevé nada después (D-093). */
    private fun ultimaDelCalendario(desde: Instant, pauta: Pauta, zona: TimeZone): Boolean {
        if (pauta !is Pauta.Calendario) return false
        val ultima = pauta.fechas.maxOrNull() ?: return true
        val dia = desde.toLocalDateTime(zona).date
        if (dia != ultima) return dia > ultima
        return pauta.horarios.none { ultima.atTime(it.hora).toInstant(zona) > desde }
    }

    /** Siguiente instante que corresponde según la pauta tras `desde`, dentro de la vigencia. */
    private fun siguienteSegunPauta(desde: Instant, t: Tratamiento, zona: TimeZone): Instant? {
        val dia = desde.toLocalDateTime(zona).date
        for (i in 0..BUSQUEDA_DIAS) {
            val d = dia.plus(DatePeriod(days = i))
            if (t.fin != null && d > t.fin) return null
            val horarios = t.pauta.horariosEn(d) ?: return null
            val siguiente = horarios.map { d.atTime(it.hora).toInstant(zona) }.filter { it > desde }.minOrNull()
            if (siguiente != null) return siguiente.takeIf { (t.finalizadoEn == null || it < t.finalizadoEn) && !t.suspendidoEn(it, zona) }
        }
        return null
    }

    private const val BUSQUEDA_DIAS = 62
}

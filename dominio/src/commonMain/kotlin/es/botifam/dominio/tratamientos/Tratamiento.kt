package es.botifam.dominio.tratamientos

import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Uso de un medicamento por un miembro durante un periodo (F004). */
data class Tratamiento(
    val id: String,
    val miembroId: String,
    val medicamentoId: String,
    val inicio: LocalDate,
    val fin: LocalDate? = null,
    /** Instante de «Finalizar» o de la retirada de su miembro o medicamento (D-102, BR-026). */
    val finalizadoEn: Instant? = null,
    val motivo: String? = null,
    val observaciones: String? = null,
    /** «Avisar con alarma», desmarcada por defecto (D-044, BR-094). */
    val conAlarma: Boolean = false,
    val pauta: Pauta,
    /** Cambio de pauta programado, como máximo uno (D-095, BR-033c). */
    val programada: PautaProgramada? = null,
    /** Suspensiones, incluidas las pasadas (ADR-007, BR-028a). */
    val suspensiones: List<Suspension> = emptyList(),
    /**
     * Tratamiento implícito «a demanda» de un miembro y un medicamento, que agrupa sus tomas no pautadas
     * (D-152): no genera tomas ni avisos y no figura entre los tratamientos.
     */
    val aDemanda: Boolean = false,
) {
    /** La suspensión vigente o programada, como máximo una (D-034): la que aún no ha terminado. */
    fun suspensionActual(ahora: Instant, zona: TimeZone): Suspension? = suspensiones.firstOrNull { !it.terminada(ahora, zona) }

    /** Hay una suspensión en curso en ese instante (BR-028). */
    fun suspendidoEn(instante: Instant, zona: TimeZone): Boolean = suspensiones.any { it.cubre(instante, zona) }

    /** Pauta que corresponde a un instante: la programada desde que entra en vigor (BR-033). */
    fun pautaEn(instante: Instant): Pauta = programada?.takeIf { instante >= it.desde }?.pauta ?: pauta

    /** El estado no se guarda: se calcula (D-102). La suspensión se consulta aparte, con el instante (suspendidoEn). */
    fun estado(hoy: LocalDate): Estado = when {
        finalizadoEn != null -> Estado.Finalizado
        fin != null && fin < hoy -> Estado.Finalizado
        inicio > hoy -> Estado.PendienteDeInicio
        else -> Estado.Activo
    }

    /** Activos en sentido amplio: los que empiezan en el futuro también figuran entre los activos (D-057). */
    fun noFinalizado(hoy: LocalDate) = estado(hoy) != Estado.Finalizado

    /**
     * Último día del periodo que se muestra al identificar el tratamiento (D-188(3), D-188(4)). Si se finalizó
     * (a mano o por retirada), el día de `finalizadoEn` en `zona` cuando es anterior a la fecha de fin o no la
     * hay; si no, la fecha de fin; nulo si no tiene ninguna de las dos («sin fin»). Si se finalizó antes de
     * empezar, devuelve ese día, anterior a `inicio`: quien muestra el periodo lo usa también como inicio.
     */
    fun finDelPeriodo(zona: TimeZone): LocalDate? {
        val finalizado = finalizadoEn?.toLocalDateTime(zona)?.date
        return if (finalizado != null && (fin == null || finalizado < fin)) finalizado else fin
    }

    enum class Estado { Activo, PendienteDeInicio, Finalizado }
}

/** Si un tratamiento puede eliminarse y qué se borraría (F009, BR-027a, D-186, D-187). */
sealed interface EliminacionTratamiento {
    /** Finalizado, sin tomas sin resolver: se puede eliminar. `registros`: sus realizadas y omitidas (≥ 0). */
    data class Posible(val registros: Int) : EliminacionTratamiento

    /** Activo, suspendido o pendiente de inicio: «Solo se puede eliminar un tratamiento finalizado.» */
    data object NoFinalizado : EliminacionTratamiento

    /** Finalizado con tomas pendientes o atrasadas: «Resuelve antes sus tomas pendientes.» */
    data object TomasSinResolver : EliminacionTratamiento

    /** Tratamiento implícito «a demanda» de las tomas no pautadas (D-152): no se elimina así. */
    data object ADemanda : EliminacionTratamiento

    companion object {
        /**
         * Evalúa `tratamiento` con sus tomas (las de otros tratamientos se ignoran) el día `hoy`. «Finalizado»
         * es `tratamiento.estado(hoy) == Finalizado` (a mano o con fecha de fin pasada, D-187). Precedencia:
         * ADemanda, NoFinalizado, TomasSinResolver (alguna toma `Pendiente`) y Posible.
         */
        fun de(tratamiento: Tratamiento, tomas: List<Toma>, hoy: LocalDate): EliminacionTratamiento {
            if (tratamiento.aDemanda) return ADemanda
            if (tratamiento.estado(hoy) != Tratamiento.Estado.Finalizado) return NoFinalizado
            val suyas = tomas.filter { it.tratamientoId == tratamiento.id }
            if (suyas.any { it.estado == EstadoToma.Pendiente }) return TomasSinResolver
            return Posible(suyas.size)
        }
    }
}

/**
 * Periodo sin tomas (F009, BR-028). Empieza en `desde` (D-118) y termina a las 00:00 del día siguiente a
 * `hasta` (D-117), al reanudar (`reanudadaEn`, D-120) o nunca, si no tiene fecha final ni se ha reanudado.
 * `primeraToma`: en intervalos, la primera toma tras la suspensión (D-031, BR-029a).
 */
data class Suspension(
    val id: String,
    val desde: Instant,
    val hasta: LocalDate? = null,
    val primeraToma: Instant? = null,
    val reanudadaEn: Instant? = null,
) {
    /** Instante en que termina; nulo si sigue hasta nuevo aviso. */
    fun finEn(zona: TimeZone): Instant? = reanudadaEn ?: hasta?.plus(DatePeriod(days = 1))?.atStartOfDayIn(zona)

    fun cubre(instante: Instant, zona: TimeZone): Boolean = instante >= desde && finEn(zona)?.let { instante < it } != false

    fun terminada(ahora: Instant, zona: TimeZone): Boolean = finEn(zona)?.let { it <= ahora } == true

    fun programada(ahora: Instant): Boolean = desde > ahora
}

/** Pauta que entra en vigor en un instante posterior (D-061, D-095). */
data class PautaProgramada(val pauta: Pauta, val desde: Instant)

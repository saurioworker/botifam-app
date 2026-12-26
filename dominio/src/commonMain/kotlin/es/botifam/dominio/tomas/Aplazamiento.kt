package es.botifam.dominio.tomas

import es.botifam.dominio.avisos.PlanAvisos
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Por qué una toma no se puede posponer (BR-046b, D-160, D-161). Se comprueba en este orden. */
enum class MotivoNoPosponible {
    /** No existe: se eliminó o nunca existió (D-161). Lo usa `GestionTomas`. */
    NoExiste,

    /** Está realizada u omitida (incluidas las no pautadas, D-152). */
    Resuelta,

    /** Su tratamiento está finalizado (`finalizadoEn` o fecha de fin pasada). */
    Finalizado,

    /** Su tratamiento está suspendido en este momento (BR-028). Una suspensión programada no impide: limita. */
    Suspendido,

    /** Su hora prevista no es de hoy: de días anteriores o de mañana (BR-078, BR-071a). */
    NoEsDeHoy,

    /** `ahora` ha llegado a su vencimiento (BR-046a). */
    Vencida,
}

/** Atajo ofrecido: cuánto se pospone y el instante resultante (D-160). */
data class Atajo(val duracion: Duration, val instante: Instant)

/** Si una toma se puede posponer y con qué opciones (BR-046b, D-160). */
sealed interface OpcionesPosponer {
    /**
     * @property limite instante exclusivo: la nueva hora debe ser anterior.
     * @property atajos los de [Aplazamiento.ATAJOS] cuyo instante es anterior a `limite`, en ese orden; puede
     *   estar vacía y entonces solo queda «Elegir hora».
     */
    data class Posible(val limite: Instant, val atajos: List<Atajo>) : OpcionesPosponer

    data class NoPosible(val motivo: MotivoNoPosponible) : OpcionesPosponer
}

/** Cálculo puro de posponer una toma (BR-046b, BR-036a, D-160). `zona` es la zona actual (ADR-005). */
object Aplazamiento {
    /** +30 min, +1 h, +2 h y +3 h, en este orden (D-160). */
    val ATAJOS: List<Duration> = listOf(30.minutes, 1.hours, 2.hours, 3.hours)

    /**
     * `NoPosible` con el primer motivo de [MotivoNoPosponible] que se cumpla (salvo `NoExiste`); si no hay
     * ninguno, `Posible` con [limite] y los atajos contados desde [baseAtajos]. `delTratamiento` son las
     * tomas guardadas del tratamiento de `toma`, incluida ella.
     */
    fun opciones(toma: Toma, t: Tratamiento, delTratamiento: List<Toma>, ahora: Instant, zona: TimeZone): OpcionesPosponer {
        val hoy = ahora.toLocalDateTime(zona).date
        val motivo = when {
            toma.estado != EstadoToma.Pendiente -> MotivoNoPosponible.Resuelta
            t.estado(hoy) == Tratamiento.Estado.Finalizado -> MotivoNoPosponible.Finalizado
            t.suspendidoEn(ahora, zona) -> MotivoNoPosponible.Suspendido
            toma.previsto.toLocalDateTime(zona).date != hoy -> MotivoNoPosponible.NoEsDeHoy
            ahora >= PlanAvisos.vencimiento(toma, t, delTratamiento, zona) -> MotivoNoPosponible.Vencida
            else -> null
        }
        if (motivo != null) return OpcionesPosponer.NoPosible(motivo)
        val limite = limite(toma, t, delTratamiento, ahora, zona)
        val base = baseAtajos(toma, ahora)
        return OpcionesPosponer.Posible(limite, ATAJOS.map { Atajo(it, base + it) }.filter { it.instante < limite })
    }

    /**
     * Límite exclusivo de la nueva hora (BR-046b, D-160): el menor de
     * - su vencimiento, `PlanAvisos.vencimiento(toma, t, delTratamiento, zona)`. Con horario fijo, días de la
     *   semana, ciclo o calendario no final, es la hora que la pauta da a la siguiente. En un intervalo es la
     *   hora prevista actual más el intervalo, y en la última toma de la última fecha de un calendario, la hora
     *   prevista actual más 24 h; en estos dos casos avanza con cada aplazamiento;
     * - el inicio de la primera suspensión programada (`desde > ahora`);
     * - las 00:00 del día siguiente a `t.fin`, si tiene fecha de fin;
     * - `t.programada?.desde`, si hay un cambio de pauta programado.
     */
    fun limite(toma: Toma, t: Tratamiento, delTratamiento: List<Toma>, ahora: Instant, zona: TimeZone): Instant =
        listOfNotNull(
            PlanAvisos.vencimiento(toma, t, delTratamiento, zona),
            t.suspensiones.filter { it.desde > ahora }.minOfOrNull { it.desde },
            t.fin?.plus(DatePeriod(days = 1))?.atStartOfDayIn(zona),
            t.programada?.desde,
        ).min()

    /**
     * Desde dónde cuentan los atajos: la hora prevista actual o, si ya pasó, `ahora` truncado al minuto
     * (D-160). Así, «+1 h» a las 12:05:37 da las 13:05:00.
     */
    fun baseAtajos(toma: Toma, ahora: Instant): Instant {
        if (toma.previsto > ahora) return toma.previsto
        val ms = ahora.toEpochMilliseconds()
        return Instant.fromEpochMilliseconds(ms - ms.mod(MINUTO_MS))
    }

    private const val MINUTO_MS = 60_000L

    /**
     * «Elegir hora» (D-160, BR-036a): la primera vez que llega la hora local `hora` estrictamente después de
     * max(hora prevista actual, ahora). Una hora inexistente se desplaza la duración del salto y una repetida
     * cuenta en su primera ocurrencia (`LocalDateTime.toInstant(zona)`, como `GeneradorVentana`). No comprueba
     * el límite.
     */
    fun horaElegida(hora: LocalTime, toma: Toma, ahora: Instant, zona: TimeZone): Instant {
        val desde = maxOf(toma.previsto, ahora)
        val dia = desde.toLocalDateTime(zona).date
        val mismoDia = LocalDateTime(dia, hora).toInstant(zona)
        return if (mismoDia > desde) mismoDia else LocalDateTime(dia.plus(DatePeriod(days = 1)), hora).toInstant(zona)
    }

    /**
     * Error de una nueva hora, o nulo si es válida: `HoraPosponerNoPosterior` si no es posterior a
     * max(hora prevista actual, ahora); `HoraPosponerFueraDeLimite` si no es anterior a `limite`.
     */
    fun validar(nueva: Instant, toma: Toma, limite: Instant, ahora: Instant): ErrorValidacion? = when {
        nueva <= maxOf(toma.previsto, ahora) -> ErrorValidacion.HoraPosponerNoPosterior
        nueva >= limite -> ErrorValidacion.HoraPosponerFueraDeLimite
        else -> null
    }
}

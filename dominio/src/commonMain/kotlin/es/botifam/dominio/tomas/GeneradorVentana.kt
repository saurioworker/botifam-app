package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Toma a crear: instante previsto y dosis. La identidad la asigna quien la guarda. */
data class TomaPrevista(val previsto: Instant, val dosis: Cantidad)

/**
 * Ventana deslizante de 3 días naturales (ADR-002, D-041): qué tomas corresponden a un tratamiento.
 * Función pura; la idempotencia la garantiza además la base de datos (UNIQUE tratamiento y previsto).
 */
object GeneradorVentana {
    const val DIAS = 3

    /**
     * Tomas que deben existir y aún no existen. `existentes` son las tomas guardadas del tratamiento.
     * - Horarios, días de la semana, ciclos y calendario: todas las de la ventana, en hora local (D-028, D-032).
     * - Intervalo: solo la siguiente, si la anterior está resuelta (BR-038a, D-030).
     * Nada antes del inicio, después del fin, desde la finalización ni durante una suspensión (BR-023a,
     * BR-026, BR-028). `ahora` indica qué suspensiones han empezado (D-122); sin él no cortan la serie.
     * Una toma existente ocupa su `previsto` y también su `previstoPauta`: una toma pospuesta no vuelve a
     * generarse en la hora de la pauta (D-160, BR-046b), ni el horario de una toma desplazada por un cambio de
     * zona en su hora local de la nueva zona (D-231). Esa hora es la del horario en la nueva zona, también si en
     * la zona anterior se desplazó por el adelanto estacional ([horarioEnZona], D-235).
     */
    fun faltan(t: Tratamiento, existentes: List<Toma>, hoy: LocalDate, zona: TimeZone, ahora: Instant? = null): List<TomaPrevista> {
        // Una toma pospuesta ocupa también la hora de la pauta: no vuelve a generarse allí (D-160, BR-046b).
        val ya = existentes.flatMap { listOfNotNull(it.previsto, it.previstoPauta) }.toSet()
        return previstas(t, existentes, hoy, zona, ahora).filter { it.previsto !in ya && vigente(t, it.previsto, zona) }
    }

    internal fun vigente(t: Tratamiento, instante: Instant, zona: TimeZone): Boolean {
        val dia = instante.toLocalDateTime(zona).date
        return dia >= t.inicio && (t.fin == null || dia <= t.fin) && (t.finalizadoEn == null || instante < t.finalizadoEn) &&
            !t.suspendidoEn(instante, zona)
    }

    /**
     * Con un cambio de pauta programado, la vigente rige antes de su entrada en vigor y la programada
     * desde entonces (BR-033, D-095).
     */
    private fun previstas(t: Tratamiento, existentes: List<Toma>, hoy: LocalDate, zona: TimeZone, ahora: Instant?): List<TomaPrevista> {
        val prog = t.programada ?: return previstasDe(t, t.pauta, existentes, hoy, zona, ahora)
        return previstasDe(t, t.pauta, existentes, hoy, zona, ahora).filter { it.previsto < prog.desde } +
            previstasDe(t, prog.pauta, existentes.filter { it.previsto >= prog.desde }, hoy, zona, ahora).filter { it.previsto >= prog.desde }
    }

    private fun previstasDe(t: Tratamiento, pauta: Pauta, existentes: List<Toma>, hoy: LocalDate, zona: TimeZone, ahora: Instant?): List<TomaPrevista> {
        val dias = (0 until DIAS).map { hoy.plus(DatePeriod(days = it)) }
        fun enDias(horariosDe: (LocalDate) -> List<Horario>) = dias.flatMap { d ->
            horariosDe(d).map { h -> TomaPrevista(d.atTime(h.hora).toInstant(zona), h.dosis) }
        }
        return when (val p = pauta) {
            is Pauta.Intervalo -> siguienteIntervalo(t, p, existentes, zona, ahora)?.let(::listOf).orEmpty()
            else -> enDias { d -> p.horariosEn(d).orEmpty() }
        }
    }

    /**
     * Siguiente toma de un intervalo. La última suspensión ya empezada corta la serie (D-122): las tomas
     * anteriores, aunque sigan pendientes (D-119), no retienen la primera toma tras reanudar (BR-029a).
     */
    private fun siguienteIntervalo(t: Tratamiento, p: Pauta.Intervalo, existentes: List<Toma>, zona: TimeZone, ahora: Instant?): TomaPrevista? {
        val corte = ahora?.let { a -> t.suspensiones.filter { it.desde <= a }.maxByOrNull { it.desde } }
        val tramo = corte?.let { s -> existentes.filter { it.previsto >= s.desde } } ?: existentes
        if (corte != null && tramo.isEmpty()) {
            val reinicio = corte.primeraToma ?: corte.finEn(zona) ?: return null
            return TomaPrevista(reinicio, p.dosis)
        }
        return siguienteDeIntervalo(p, tramo)?.let { trasSuspensiones(t, it, tramo, zona) }
    }

    /**
     * Una suspensión que empieza entre la última toma y la siguiente prevista corta la serie del intervalo:
     * la serie se retoma en la primera toma indicada para ella o, si no se indicó, en su fin (D-031, BR-029a).
     * Mientras siga hasta nuevo aviso no hay siguiente.
     */
    private fun trasSuspensiones(t: Tratamiento, prevista: TomaPrevista, existentes: List<Toma>, zona: TimeZone): TomaPrevista? {
        val ultima = existentes.maxOfOrNull { it.previsto }
        var actual = prevista
        for (s in t.suspensiones.sortedBy { it.desde }) {
            val corta = (ultima == null || s.desde > ultima) && s.desde <= actual.previsto
            if (!corta && !s.cubre(actual.previsto, zona)) continue
            val reinicio = s.primeraToma ?: s.finEn(zona) ?: return null
            actual = TomaPrevista(maxOf(reinicio, s.finEn(zona) ?: reinicio), prevista.dosis)
        }
        return actual
    }

    /** Día del ciclo (1..N) de una fecha; el día de referencia es el 1 (BR-039). */
    fun diaDelCiclo(p: Pauta.Ciclo, d: LocalDate): Int = p.referencia.daysUntil(d).mod(p.dias) + 1

    /** La primera toma o la siguiente a la última resuelta; ninguna si hay una pendiente (BR-038a). */
    fun siguienteDeIntervalo(p: Pauta.Intervalo, existentes: List<Toma>): TomaPrevista? {
        if (existentes.any { it.estado == EstadoToma.Pendiente }) return null
        val ultima = existentes.maxByOrNull { it.previsto } ?: return TomaPrevista(p.primeraToma, p.dosis)
        val ancla = ultima.anclaIntervalo ?: return null
        return TomaPrevista(ancla + p.minutos.minutes, p.dosis)
    }

    /**
     * Instante en la zona `a` del horario de la pauta de `t` que en la zona `de` da `instante` (D-231(1), D-235).
     * Busca, en la pauta que rige en `instante` (la programada desde su entrada en vigor, BR-033), el primer
     * horario de su fecha local en `de` cuya hora, en esa fecha y en `de`, da `instante` aplicando D-032
     * (BR-036a): las 02:30 inexistentes dan las 03:30 y una hora repetida, su primera ocurrencia. Devuelve esa
     * fecha y hora del horario en `a`, también con D-032, como la generaría la ventana. Si ningún horario da
     * `instante`, o la pauta es de intervalo, devuelve la misma fecha y hora local de `instante` en `a`.
     */
    fun horarioEnZona(t: Tratamiento, instante: Instant, de: TimeZone, a: TimeZone): Instant {
        val local = instante.toLocalDateTime(de)
        val d = local.date
        // La misma pauta que generaría la toma: la programada desde su entrada en vigor (BR-033).
        val pauta = t.programada?.takeIf { instante >= it.desde }?.pauta ?: t.pauta
        val horario = pauta.horariosEn(d).orEmpty().sortedBy { it.hora }.firstOrNull { d.atTime(it.hora).toInstant(de) == instante }
        return horario?.let { d.atTime(it.hora).toInstant(a) } ?: local.toInstant(a)
    }
}

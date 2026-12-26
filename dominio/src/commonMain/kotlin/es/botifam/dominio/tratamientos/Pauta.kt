package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.ErrorValidacion
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** Hora local de reloj con su dosis (D-026, BR-035). */
data class Horario(val hora: LocalTime, val dosis: Cantidad)

/** Regla temporal y cuantitativa de un tratamiento, con una única modalidad (D-025, F005). */
sealed interface Pauta {
    /** Uno o varios horarios cada día. */
    data class HorariosDiarios(val horarios: List<Horario>) : Pauta

    /** Días concretos, todos con los mismos horarios y dosis (D-058). */
    data class DiasSemana(val dias: Set<DayOfWeek>, val horarios: List<Horario>) : Pauta

    /** Separación en tiempo real desde una primera toma (D-029, D-030). */
    data class Intervalo(val minutos: Int, val dosis: Cantidad, val primeraToma: Instant) : Pauta

    /** Ciclo de N días desde una fecha de referencia; cada día con sus horarios, o ninguno (BR-039). */
    data class Ciclo(val dias: Int, val referencia: LocalDate, val porDia: Map<Int, List<Horario>>) : Pauta

    /**
     * Fechas concretas marcadas en el calendario, todas con los mismos horarios y dosis (D-148). Pasada la
     * última fecha no hay más tomas, pero el tratamiento sigue activo.
     */
    data class Calendario(val fechas: Set<LocalDate>, val horarios: List<Horario>) : Pauta

    /** Sin tomas previstas: la de un tratamiento «a demanda», que solo tiene tomas no pautadas (D-152). */
    data object ADemanda : Pauta

    /** Horarios que corresponden a una fecha; nulo en un intervalo, que no depende del día. */
    fun horariosEn(d: LocalDate): List<Horario>? = when (this) {
        is HorariosDiarios -> horarios
        is DiasSemana -> if (d.dayOfWeek in dias) horarios else emptyList()
        is Ciclo -> porDia[referencia.daysUntil(d).mod(dias) + 1].orEmpty()
        is Calendario -> if (d in fechas) horarios else emptyList()
        is ADemanda -> emptyList()
        is Intervalo -> null
    }

    companion object {
        val LIMITES_CICLO = 1..31

        /** Hasta cuántos meses por delante de hoy se pueden marcar fechas (D-148). */
        const val MESES_CALENDARIO = 12

        /**
         * Errores de la pauta; vacío si es válida (F005). `inicio` es el inicio del tratamiento, que
         * acota la primera toma de un intervalo (D-110). En un calendario, `primerDia` es el primer día en
         * que regirá la pauta (hoy o después), que debe tener alguna fecha marcada a partir de él, y `hoy`
         * fija el límite de fechas por delante (D-148).
         */
        fun validar(pauta: Pauta, inicio: Instant?, hoy: LocalDate? = null, primerDia: LocalDate? = hoy): List<ErrorValidacion> = buildList {
            fun horarios(lista: List<Horario>) {
                if (lista.any { it.dosis.milesimas <= 0 }) add(ErrorValidacion.DosisInvalida)
                if (lista.map { it.hora }.toSet().size != lista.size) add(ErrorValidacion.HorarioRepetido)
            }
            when (pauta) {
                is HorariosDiarios -> {
                    if (pauta.horarios.isEmpty()) add(ErrorValidacion.SinHorarios)
                    horarios(pauta.horarios)
                }
                is DiasSemana -> {
                    if (pauta.dias.isEmpty()) add(ErrorValidacion.SinDias)
                    if (pauta.horarios.isEmpty()) add(ErrorValidacion.SinHorarios)
                    horarios(pauta.horarios)
                }
                is Intervalo -> {
                    if (pauta.minutos <= 0) add(ErrorValidacion.IntervaloNulo)
                    if (pauta.dosis.milesimas <= 0) add(ErrorValidacion.DosisInvalida)
                    if (inicio != null && pauta.primeraToma < inicio) add(ErrorValidacion.PrimeraTomaAnteriorAlInicio)
                }
                is Ciclo -> {
                    if (pauta.dias !in LIMITES_CICLO) add(ErrorValidacion.CicloFueraDeLimites)
                    val enCiclo = pauta.porDia.filterKeys { it in 1..pauta.dias }
                    if (enCiclo.values.all { it.isEmpty() }) add(ErrorValidacion.SinHorarios)
                    enCiclo.values.forEach { horarios(it) }
                }
                is ADemanda -> Unit
                is Calendario -> {
                    if (pauta.fechas.isEmpty() || (primerDia != null && pauta.fechas.none { it >= primerDia })) {
                        add(ErrorValidacion.CalendarioSinDiasFuturos)
                    }
                    if (hoy != null && pauta.fechas.any { it > hoy.plus(DatePeriod(months = MESES_CALENDARIO)) }) {
                        add(ErrorValidacion.CalendarioDemasiadoLejano)
                    }
                    if (pauta.horarios.isEmpty()) add(ErrorValidacion.SinHorarios)
                    horarios(pauta.horarios)
                }
            }
        }.distinct()
    }
}

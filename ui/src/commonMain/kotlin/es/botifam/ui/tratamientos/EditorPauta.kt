package es.botifam.ui.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

enum class Modalidad { Diaria, Semanal, Intervalo, Ciclo, Calendario }

/** Horario en edición: la dosis se guarda como texto hasta aceptar. */
data class FilaHorario(val hora: LocalTime, val dosis: String)

/** Estado del editor de pauta (P08). Se convierte en [Pauta] al aceptar. */
data class EditorPautaEstado(
    val modalidad: Modalidad = Modalidad.Diaria,
    val horarios: List<FilaHorario> = listOf(FilaHorario(LocalTime(8, 0), "1")),
    val dias: Set<DayOfWeek> = emptySet(),
    val horas: String = "8",
    val minutos: String = "0",
    val dosisIntervalo: String = "1",
    val primeraFecha: LocalDate,
    val primeraHora: LocalTime,
    val cicloDias: String = "2",
    val referencia: LocalDate,
    val porDia: Map<Int, List<FilaHorario>> = mapOf(1 to listOf(FilaHorario(LocalTime(8, 0), "1"))),
    /** Días marcados en el calendario (D-148); comparten los `horarios` de arriba. */
    val fechas: Set<LocalDate> = emptySet(),
    /** Hoy, para no cambiar días pasados y limitar los futuros (D-148). */
    val hoy: LocalDate,
    val errores: List<ErrorValidacion> = emptyList(),
) {
    /** Construye la pauta o devuelve los errores (F005). `inicio` acota la primera toma (D-110). */
    fun construir(zona: TimeZone, inicio: Instant): Pair<Pauta?, List<ErrorValidacion>> {
        fun dosis(t: String): Cantidad? = (Cantidad.leer(t) as? Validacion.Valido)?.valor
        fun lista(filas: List<FilaHorario>): List<Horario>? =
            filas.map { f -> Horario(f.hora, dosis(f.dosis) ?: return null) }
        val pauta = when (modalidad) {
            Modalidad.Diaria -> lista(horarios)?.let { Pauta.HorariosDiarios(it) }
            Modalidad.Semanal -> lista(horarios)?.let { Pauta.DiasSemana(dias, it) }
            Modalidad.Intervalo -> {
                val h = horas.trim().ifEmpty { "0" }.toIntOrNull()
                val m = minutos.trim().ifEmpty { "0" }.toIntOrNull()
                val d = dosis(dosisIntervalo)
                if (h == null || m == null || h < 0 || m !in 0..59) return null to listOf(ErrorValidacion.IntervaloNulo)
                d?.let { Pauta.Intervalo(h * 60 + m, it, primeraFecha.atTime(primeraHora).toInstant(zona)) }
            }
            Modalidad.Ciclo -> {
                val n = cicloDias.trim().toIntOrNull() ?: return null to listOf(ErrorValidacion.CicloFueraDeLimites)
                val dias = (1..n.coerceIn(0, 31)).associateWith { d -> lista(porDia[d].orEmpty()) ?: return null to listOf(ErrorValidacion.DosisInvalida) }
                Pauta.Ciclo(n, referencia, dias)
            }
            Modalidad.Calendario -> lista(horarios)?.let { Pauta.Calendario(fechas, it) }
        } ?: return null to listOf(ErrorValidacion.DosisInvalida)
        val errores = Pauta.validar(pauta, inicio, hoy, maxOf(hoy, inicio.toLocalDateTime(zona).date))
        return (if (errores.isEmpty()) pauta else null) to errores
    }

    companion object {
        fun nuevo(inicio: LocalDate, ahora: Instant, zona: TimeZone): EditorPautaEstado {
            val t = ahora.toLocalDateTime(zona).time
            return EditorPautaEstado(
                primeraFecha = inicio, primeraHora = LocalTime(t.hour, t.minute), referencia = inicio, hoy = ahora.toLocalDateTime(zona).date,
            )
        }

        /** Para volver a editar una pauta ya definida. */
        fun desde(pauta: Pauta, base: EditorPautaEstado, zona: TimeZone): EditorPautaEstado {
            fun filas(h: List<Horario>) = h.map { FilaHorario(it.hora, it.dosis.textoFraccion()) }
            return when (pauta) {
                is Pauta.HorariosDiarios -> base.copy(modalidad = Modalidad.Diaria, horarios = filas(pauta.horarios))
                is Pauta.DiasSemana -> base.copy(modalidad = Modalidad.Semanal, dias = pauta.dias, horarios = filas(pauta.horarios))
                is Pauta.Intervalo -> {
                    val local = pauta.primeraToma.toLocalDateTime(zona)
                    base.copy(
                        modalidad = Modalidad.Intervalo, horas = (pauta.minutos / 60).toString(), minutos = (pauta.minutos % 60).toString(),
                        dosisIntervalo = pauta.dosis.textoFraccion(), primeraFecha = local.date, primeraHora = local.time,
                    )
                }
                is Pauta.Ciclo -> base.copy(
                    modalidad = Modalidad.Ciclo, cicloDias = pauta.dias.toString(), referencia = pauta.referencia,
                    porDia = pauta.porDia.mapValues { filas(it.value) },
                )
                is Pauta.ADemanda -> base
                is Pauta.Calendario -> base.copy(modalidad = Modalidad.Calendario, fechas = pauta.fechas, horarios = filas(pauta.horarios))
            }
        }
    }
}

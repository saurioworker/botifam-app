package es.botifam.ui.comun

import androidx.compose.runtime.Composable
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.cantidadConUnidad
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.cada_dia
import es.botifam.ui.recursos.calendario_resumen
import es.botifam.ui.recursos.cada_horas
import es.botifam.ui.recursos.cada_horas_minutos
import es.botifam.ui.recursos.cada_minutos
import es.botifam.ui.recursos.ciclo_de
import es.botifam.ui.recursos.dias_semana_corto
import es.botifam.ui.recursos.marca_empieza
import es.botifam.ui.recursos.mes_corto
import es.botifam.ui.recursos.no_pautada_marca
import es.botifam.ui.recursos.pauta_a_las
import es.botifam.ui.recursos.periodo_desde
import es.botifam.ui.recursos.periodo_rango
import es.botifam.ui.recursos.y
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import org.jetbrains.compose.resources.stringResource

/** «08:00» */
fun hora(h: LocalTime): String = "${h.hour.toString().padStart(2, '0')}:${h.minute.toString().padStart(2, '0')}"

/**
 * Resumen de una pauta para las listas: «1 comprimido · cada día 08:00, 14:00», «lun y jue 09:00»,
 * «cada 8 h», «ciclo de 2 días». Con dosis distintas por horario, solo los horarios.
 */
@Composable
fun resumenPauta(pauta: Pauta, unidad: String): String {
    @Composable
    fun conHorarios(cuando: String, horarios: List<Horario>): String {
        val horas = horarios.sortedBy { it.hora }.joinToString(", ") { hora(it.hora) }
        val dosis = horarios.map { it.dosis }.distinct().singleOrNull()
        return listOfNotNull(dosis?.let { dosisVisible(it, unidad) }, "$cuando $horas".trim()).joinToString(" · ")
    }
    return when (pauta) {
        is Pauta.HorariosDiarios -> conHorarios(stringResource(Res.string.cada_dia), pauta.horarios)
        is Pauta.DiasSemana -> {
            val nombres = stringResource(Res.string.dias_semana_corto).split(',')
            val dias = pauta.dias.sortedBy { it.ordinal }.map { nombres[it.ordinal] }
            val lista = if (dias.size > 1) dias.dropLast(1).joinToString(", ") + " " + stringResource(Res.string.y) + " " + dias.last() else dias.joinToString()
            conHorarios(lista, pauta.horarios)
        }
        is Pauta.Intervalo -> {
            val h = pauta.minutos / 60
            val m = pauta.minutos % 60
            // El intervalo y su unidad no se separan («cada 8 h», D-213(5)).
            val cada = sinSepararCantidades(
                when {
                    h == 0 -> stringResource(Res.string.cada_minutos, m)
                    m == 0 -> stringResource(Res.string.cada_horas, h)
                    else -> stringResource(Res.string.cada_horas_minutos, h, m)
                },
            )
            "${dosisVisible(pauta.dosis, unidad)} · $cada"
        }
        is Pauta.ADemanda -> stringResource(Res.string.no_pautada_marca)
        is Pauta.Calendario -> conHorarios(stringResource(Res.string.calendario_resumen), pauta.horarios)
        is Pauta.Ciclo -> {
            val dosis = pauta.porDia.values.flatten().map { it.dosis }.distinct().singleOrNull()
            listOfNotNull(dosis?.let { dosisVisible(it, unidad) }, stringResource(Res.string.ciclo_de, pauta.dias)).joinToString(" · ")
        }
    }
}

/**
 * Pauta de la lista de tratamientos en dos partes (D-196(5)): la dosis, si es la misma en todos los horarios
 * («1 comprimido»), y el cuándo con mayúscula inicial, que va en su propia línea con un reloj: «Cada día a las
 * 08:00, 14:00», «Lun y jue a las 09:00», «Cada 8 h», «Ciclo de 2 días».
 */
@Composable
fun partesPauta(pauta: Pauta, unidad: String): Pair<String?, String> {
    @Composable
    fun conHorarios(cuando: String, horarios: List<Horario>): Pair<String?, String> {
        val horas = horarios.sortedBy { it.hora }.joinToString(", ") { hora(it.hora) }
        val dosis = horarios.map { it.dosis }.distinct().singleOrNull()
        return dosis?.let { dosisVisible(it, unidad) } to stringResource(Res.string.pauta_a_las, cuando, horas)
    }
    val (dosis, cuando) = when (pauta) {
        is Pauta.HorariosDiarios -> conHorarios(stringResource(Res.string.cada_dia), pauta.horarios)
        is Pauta.DiasSemana -> {
            val nombres = stringResource(Res.string.dias_semana_corto).split(',')
            val dias = pauta.dias.sortedBy { it.ordinal }.map { nombres[it.ordinal] }
            val lista = if (dias.size > 1) dias.dropLast(1).joinToString(", ") + " " + stringResource(Res.string.y) + " " + dias.last() else dias.joinToString()
            conHorarios(lista, pauta.horarios)
        }
        is Pauta.Intervalo -> {
            val h = pauta.minutos / 60
            val m = pauta.minutos % 60
            // El intervalo y su unidad no se separan («Cada 8 h», D-213(5)).
            dosisVisible(pauta.dosis, unidad) to sinSepararCantidades(
                when {
                    h == 0 -> stringResource(Res.string.cada_minutos, m)
                    m == 0 -> stringResource(Res.string.cada_horas, h)
                    else -> stringResource(Res.string.cada_horas_minutos, h, m)
                },
            )
        }
        is Pauta.ADemanda -> null to stringResource(Res.string.no_pautada_marca)
        is Pauta.Calendario -> conHorarios(stringResource(Res.string.calendario_resumen), pauta.horarios)
        is Pauta.Ciclo -> pauta.porDia.values.flatten().map { it.dosis }.distinct().singleOrNull()?.let { dosisVisible(it, unidad) } to
            stringResource(Res.string.ciclo_de, pauta.dias)
    }
    return dosis to cuando.replaceFirstChar { it.uppercaseChar() }
}

/** «3 nov» o, si no es del año en curso, «3 nov 2027». */
@Composable
fun fechaDia(fecha: LocalDate, hoy: LocalDate? = null): String {
    val mes = stringResource(Res.string.mes_corto).split(',')[fecha.month.number - 1]
    val dia = diaMes(fecha.day, mes)
    return if (hoy == null || hoy.year == fecha.year) dia else "$dia ${fecha.year}"
}

/** «3 nov 2026». */
@Composable
fun fechaLarga(fecha: LocalDate): String {
    val mes = stringResource(Res.string.mes_corto).split(',')[fecha.month.number - 1]
    return "${diaMes(fecha.day, mes)} ${fecha.year}"
}

/** Periodo de un tratamiento: «28 oct – 8 nov» o «Desde 3 nov · sin fin». */
@Composable
fun periodo(t: Tratamiento, hoy: LocalDate): String =
    if (t.fin != null) stringResource(Res.string.periodo_rango, fechaDia(t.inicio, hoy), fechaDia(t.fin!!, hoy))
    else stringResource(Res.string.periodo_desde, fechaDia(t.inicio, hoy))

/**
 * Periodo con año que identifica un tratamiento en P09, P23 y el diálogo de eliminar (D-188(3), D-188(4)):
 * «1 sep 2026 – 5 sep 2026» (con `finDelPeriodo`) o «Desde 1 sep 2026 · sin fin». Si se finalizó antes de
 * empezar, ese día es inicio y fin.
 */
@Composable
fun periodoConAno(t: Tratamiento, zona: TimeZone): String {
    val fin = t.finDelPeriodo(zona) ?: return stringResource(Res.string.periodo_desde, fechaLarga(t.inicio))
    return stringResource(Res.string.periodo_rango, fechaLarga(minOf(t.inicio, fin)), fechaLarga(fin))
}

/** Marca de inicio futuro: «Empieza 3 nov» (D-057). */
@Composable
fun marcaInicio(t: Tratamiento, hoy: LocalDate): String? =
    if (t.estado(hoy) == Tratamiento.Estado.PendienteDeInicio) stringResource(Res.string.marca_empieza, fechaDia(t.inicio, hoy)) else null

/** Espacio de no separación (U+00A0), D-213(5). */
internal const val ESPACIO_NO_SEPARABLE: Char = '\u00A0'

/**
 * El texto con [ESPACIO_NO_SEPARABLE] en cada espacio que va entre una cifra y una letra o «%» (D-213(5)).
 * «Omeprazol 20 mg» → «Omeprazol 20 mg» (con U+00A0 entre «20» y «mg»); «1 comprimido» → «1 comprimido»
 * (con U+00A0); «1 1/2 comprimidos» solo une «1/2» y «comprimidos». No cambia el resto del texto.
 */
internal fun sinSepararCantidades(texto: String): String {
    if (texto.length < 3) return texto
    val sb = StringBuilder(texto)
    for (i in 1 until texto.length - 1) {
        if (texto[i] == ' ' && texto[i - 1].isDigit() && (texto[i + 1].isLetter() || texto[i + 1] == '%')) sb[i] = ESPACIO_NO_SEPARABLE
    }
    return sb.toString()
}

/** «19 dic» con [ESPACIO_NO_SEPARABLE] entre el día y el mes (D-213(5)); lo usan fechaDia, fechaLarga y fechaCorta. */
internal fun diaMes(dia: Int, mes: String): String = "$dia$ESPACIO_NO_SEPARABLE$mes"

/** Nombre completo del medicamento tal como se muestra: `sinSepararCantidades(nombreCompleto)`. */
internal val Medicamento.nombreVisible: String
    get() = sinSepararCantidades(nombreCompleto)

/** Dosis tal como se muestra: `sinSepararCantidades(cantidadConUnidad(cantidad, unidad))`. */
internal fun dosisVisible(cantidad: Cantidad, unidad: String): String = sinSepararCantidades(cantidadConUnidad(cantidad, unidad))

package es.botifam.ui.comun

import androidx.compose.runtime.Composable
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.mes_corto
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Fecha corta en la zona actual (D-100), p. ej. «12 oct 2026». */
@Composable
fun fechaCorta(instante: Instant, zona: TimeZone): String {
    val fecha = instante.toLocalDateTime(zona).date
    val mes = stringResource(Res.string.mes_corto).split(',')[fecha.month.number - 1]
    return "${diaMes(fecha.day, mes)} ${fecha.year}"
}

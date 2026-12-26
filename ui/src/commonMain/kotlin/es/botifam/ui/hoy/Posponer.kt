package es.botifam.ui.hoy

import es.botifam.ui.comun.IconoConTexto
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tomas.Aplazamiento
import es.botifam.dominio.tomas.Toma
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.contenedorDesactivadoOpaco
import androidx.compose.material3.ButtonDefaults
import es.botifam.ui.comun.DialogoHora
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.HojaCompleta
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.IconoBoton
import es.botifam.ui.comun.fechaDia
import es.botifam.ui.comun.hora
import es.botifam.ui.comun.mensaje
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.cancelar
import es.botifam.ui.recursos.hoy_hora
import es.botifam.ui.recursos.ico_medicamento
import es.botifam.ui.recursos.ico_reloj
import es.botifam.ui.recursos.posponer
import es.botifam.ui.recursos.posponer_elegir_hora
import es.botifam.ui.recursos.posponer_hoy_hora
import es.botifam.ui.recursos.posponer_manana_hora
import es.botifam.ui.recursos.posponer_nueva_hora
import es.botifam.ui.recursos.posponer_titulo
import es.botifam.ui.recursos.prevista_el
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Hora local resultante de posponer y si cae mañana, para «mañana, 00:30» (D-160). */
internal data class HoraResultante(val manana: Boolean, val hora: LocalTime)

/** `manana` es cierto si `instante` cae en el día siguiente a `hoy` en `zona`. */
internal fun horaResultante(instante: Instant, hoy: LocalDate, zona: TimeZone): HoraResultante {
    val local = instante.toLocalDateTime(zona)
    return HoraResultante(manana = local.date == hoy.plus(DatePeriod(days = 1)), hora = LocalTime(local.hour, local.minute))
}

/** «hoy, 00:30» o «mañana, 00:30» de una hora resultante de posponer (D-160). */
@Composable
internal fun textoResultante(instante: Instant, hoy: LocalDate, zona: TimeZone): String {
    val r = horaResultante(instante, hoy, zona)
    return if (r.manana) stringResource(Res.string.posponer_manana_hora, hora(r.hora)) else stringResource(Res.string.posponer_hoy_hora, hora(r.hora))
}

/** Cabecera de una toma en las hojas: icono del medicamento, nombre, «miembro · dosis» y una línea opcional. */
@Composable
internal fun CabeceraTomaTexto(medicamento: String, miembroYDosis: String, linea: String?) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = c.primaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Icono(Res.drawable.ico_medicamento, c.primary, 24.dp) }
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(medicamento, style = MaterialTheme.typography.titleMedium)
            Text(miembroYDosis, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            linea?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
        }
    }
}

/**
 * Hoja de posponer (F007, D-160, D-176), común a Hoy y a la alarma (D-178(4)): solo «Elegir hora», con la
 * fecha resultante y su confirmación. Muestra la hora prevista actual, la pospuesta si ya se pospuso (D-175);
 * la original no se muestra (D-160).
 */
@Composable
internal fun HojaPosponerToma(
    medicamento: String,
    miembroYDosis: String,
    toma: Toma,
    elegida: Instant?,
    error: ErrorValidacion?,
    zona: TimeZone,
    hoy: LocalDate,
    ahora: Instant,
    alElegirHora: (LocalTime) -> Unit,
    alConfirmar: () -> Unit,
    alCerrar: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var elegirHora by remember { mutableStateOf(false) }
    val prevista = toma.previsto.toLocalDateTime(zona)
    val cuando = if (prevista.date == hoy) stringResource(Res.string.hoy_hora, hora(prevista.time)) else "${fechaDia(prevista.date)}, ${hora(prevista.time)}"
    HojaCompleta(stringResource(Res.string.posponer_titulo), alCerrar = alCerrar) {
        CabeceraTomaTexto(medicamento, miembroYDosis, stringResource(Res.string.prevista_el, cuando))
        BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = { elegirHora = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            // Reloj de SV-3 centrado en la primera línea del texto (§5.1).
            val elegirHoraTexto = stringResource(Res.string.posponer_elegir_hora)
            IconoConTexto(Res.drawable.ico_reloj, c.primary, 18.dp, 8.dp, LocalTextStyle.current, elegirHoraTexto) { m ->
                Text(elegirHoraTexto, modifier = m)
            }
        }
        elegida?.let { Text(stringResource(Res.string.posponer_nueva_hora, textoResultante(it, hoy, zona)), style = MaterialTheme.typography.titleSmall) }
        error?.let { Text(mensaje(it), color = c.error) }
        FilaBotones {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = alCerrar) {
                Text(stringResource(Res.string.cancelar))
            }
            Button(
                shape = MaterialTheme.shapes.small, onClick = alConfirmar, enabled = elegida != null && error == null,
                // Deshabilitado, opaco sobre el fondo (D-214(5)).
                colors = ButtonDefaults.buttonColors(disabledContainerColor = contenedorDesactivadoOpaco()),
            ) {
                // El reloj del estado en que deja la toma, también desactivado (SV-9, D-209(6)).
                Row(verticalAlignment = Alignment.Top) {
                    IconoBoton(Res.drawable.ico_reloj, stringResource(Res.string.posponer))
                    Text(stringResource(Res.string.posponer))
                }
            }
        }
    }
    if (elegirHora) {
        val inicial = (elegida ?: Aplazamiento.baseAtajos(toma, ahora)).toLocalDateTime(zona)
        DialogoHora(
            LocalTime(inicial.hour, inicial.minute),
            alCerrar = { elegirHora = false },
            alElegir = { x -> elegirHora = false; alElegirHora(x) },
        )
    }
}

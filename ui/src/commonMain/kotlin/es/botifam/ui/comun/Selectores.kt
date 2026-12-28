package es.botifam.ui.comun

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.aceptar
import es.botifam.ui.recursos.cancelar
import es.botifam.ui.recursos.campo_hora
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * Botón que muestra una fecha y abre el selector de fecha de Material. [containerColor]: relleno opaco cuando
 * queda sobre el fondo decorativo fuera de una tarjeta (D-214(3)); por defecto, transparente.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectorFecha(
    fecha: LocalDate,
    modifier: Modifier = Modifier,
    texto: String = fechaLarga(fecha),
    containerColor: Color = Color.Transparent,
    alElegir: (LocalDate) -> Unit,
) {
    var abierto by remember { mutableStateOf(false) }
    BotonContorno(shape = MaterialTheme.shapes.small, onClick = { abierto = true }, modifier = modifier, containerColor = containerColor) { Text(texto) }
    if (abierto) {
        val estado = rememberDatePickerState(initialSelectedDateMillis = fecha.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
        DatePickerDialog(
            onDismissRequest = { abierto = false },
            confirmButton = {
                Button(onClick = {
                    abierto = false
                    estado.selectedDateMillis?.let { alElegir(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date) }
                }) { Text(stringResource(Res.string.aceptar)) }
            },
            dismissButton = { BotonContorno(onClick = { abierto = false }) { Text(stringResource(Res.string.cancelar)) } },
        ) { DatePicker(state = estado) }
    }
}

/** Botón que muestra una hora y abre el selector de hora de 24 h. [containerColor]: como en [SelectorFecha]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectorHoraBoton(h: LocalTime, modifier: Modifier = Modifier, containerColor: Color = Color.Transparent, alElegir: (LocalTime) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    BotonContorno(shape = MaterialTheme.shapes.small, onClick = { abierto = true }, modifier = modifier, containerColor = containerColor) { Text(hora(h)) }
    if (abierto) DialogoHora(h, alCerrar = { abierto = false }, alElegir = alElegir)
}

/** Diálogo con el selector de hora de 24 h, común al botón y al campo de hora. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialogoHora(h: LocalTime, alCerrar: () -> Unit, alElegir: (LocalTime) -> Unit) {
    val estado = rememberTimePickerState(initialHour = h.hour, initialMinute = h.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = alCerrar,
        confirmButton = {
            Button(onClick = {
                alCerrar()
                alElegir(LocalTime(estado.hour, estado.minute))
            }) { Text(stringResource(Res.string.aceptar)) }
        },
        dismissButton = { BotonContorno(onClick = alCerrar) { Text(stringResource(Res.string.cancelar)) } },
        text = {
            // Con la pantalla de alarma, las teclas de volumen de la ventana del selector van a la pantalla (D-234(7)).
            ReenvioTeclasDialogo()
            TimePicker(state = estado)
        },
    )
}

/** Ancho del campo de hora junto a la dosis. */
internal val ANCHO_CAMPO_HORA = 104.dp

/**
 * Hora como campo con etiqueta («Hora»), del mismo estilo que el de la dosis; al tocarlo se abre el
 * selector de hora (D-145).
 */
@Composable
fun CampoHora(h: LocalTime, modifier: Modifier = Modifier, alElegir: (LocalTime) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val pulsacion = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    androidx.compose.runtime.LaunchedEffect(pulsacion) {
        pulsacion.interactions.collect { if (it is androidx.compose.foundation.interaction.PressInteraction.Release) abierto = true }
    }
    androidx.compose.material3.OutlinedTextField(
        value = hora(h), onValueChange = {}, readOnly = true, singleLine = true,
        label = { Text(stringResource(Res.string.campo_hora)) },
        // Todos sus usos quedan sobre el fondo, fuera de una tarjeta (D-214(3)).
        shape = MaterialTheme.shapes.small, interactionSource = pulsacion, colors = camposSobreFondo(),
        modifier = modifier.width(ANCHO_CAMPO_HORA),
    )
    if (abierto) DialogoHora(h, alCerrar = { abierto = false }, alElegir = alElegir)
}

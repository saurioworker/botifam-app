package es.botifam.ui.tratamientos

import es.botifam.ui.comun.nombreVisible
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.CuerpoDialogo
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.HojaCompleta
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.resumenPauta
import es.botifam.ui.comun.SelectorFecha
import es.botifam.ui.comun.SelectorHoraBoton
import es.botifam.ui.comun.fechaDia
import es.botifam.ui.comun.fechaLarga
import es.botifam.ui.comun.hora
import es.botifam.ui.comun.mensaje
import es.botifam.ui.recursos.*
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * Aviso de P09 con la suspensión en curso («Reanudar») o programada («Cancelar») (F009; BR-028, BR-028b,
 * D-034, D-059, D-117, D-120).
 */
@Composable
fun AvisoSuspension(s: Suspension, dependencias: Dependencias, hoy: LocalDate, alReanudar: () -> Unit, alCancelar: () -> Unit) {
    val zona = dependencias.reloj.zona()
    val programada = s.programada(dependencias.reloj.ahora())
    val desde = fechaDia(s.desde.toLocalDateTime(zona).date, hoy)
    val unDia = s.hasta != null && s.hasta == s.desde.toLocalDateTime(zona).date
    val texto = when {
        unDia && programada -> stringResource(Res.string.suspension_programada_un_dia, desde)
        unDia -> stringResource(Res.string.suspension_en_curso_un_dia, desde)
        s.hasta != null && programada -> stringResource(Res.string.suspension_programada_hasta, desde, fechaDia(s.hasta!!, hoy))
        s.hasta != null -> stringResource(Res.string.suspension_en_curso_hasta, desde, fechaDia(s.hasta!!, hoy))
        programada -> stringResource(Res.string.suspension_programada_sin_fin, desde)
        else -> stringResource(Res.string.suspension_en_curso_sin_fin, desde)
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(texto, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(Res.string.suspension_sin_tomas), style = MaterialTheme.typography.bodySmall)
            s.primeraToma?.let { p ->
                val l = p.toLocalDateTime(zona)
                Text(stringResource(Res.string.suspension_primera_toma, "${fechaDia(l.date, hoy)} ${hora(l.time)}"), style = MaterialTheme.typography.bodySmall)
            }
            if (programada) {
                // Dice qué anula (D-174); sin confirmación, como antes.
                BotonContorno(shape = MaterialTheme.shapes.small, onClick = alCancelar) { Text(stringResource(Res.string.cancelar_suspension)) }
            } else {
                Button(shape = MaterialTheme.shapes.small, onClick = alReanudar) { Text(stringResource(Res.string.reanudar)) }
            }
        }
    }
}

/**
 * P11 Suspender (F009; BR-028, BR-028a, BR-029a, D-031, D-034, D-117, D-118), a pantalla completa (D-167);
 * nombra el medicamento y el miembro de [f].
 */
@Composable
fun HojaSuspender(f: TratamientosViewModel.Fila, dependencias: Dependencias, alTerminar: () -> Unit) {
    val t = f.tratamiento
    val gestion = dependencias.gestionTratamientos
    val zona = dependencias.reloj.zona()
    val hoy = gestion.hoy()
    val intervalo = t.pautaEn(dependencias.reloj.ahora()) as? Pauta.Intervalo
    var desde by remember { mutableStateOf(hoy) }
    var conFin by remember { mutableStateOf(true) }
    var hasta by remember { mutableStateOf(hoy) }
    var horaPrimera by remember { mutableStateOf(intervalo?.primeraToma?.toLocalDateTime(zona)?.time ?: LocalTime(9, 0)) }
    var errores by remember { mutableStateOf(emptyList<ErrorValidacion>()) }
    val alcance = rememberCoroutineScope()
    HojaCompleta(stringResource(Res.string.suspender_titulo), alTerminar) {
        // Qué se suspende: medicamento y «miembro · pauta», como la cabecera de P09.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icono(Res.drawable.ico_medicamento, MaterialTheme.colorScheme.primary, 24.dp) }
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${f.miembro.nombre.texto} · ${resumenPauta(t.pauta, f.medicamento.datos.unidad)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Etiqueta(Res.string.suspender_desde)
        SelectorFecha(desde, Modifier.fillMaxWidth(), texto = if (desde == hoy) stringResource(Res.string.hoy_fecha, fechaDia(hoy)) else fechaLarga(desde), containerColor = MaterialTheme.colorScheme.surface) { d ->
            desde = d
            if (hasta < d) hasta = d
            errores = emptyList()
        }
        Etiqueta(Res.string.suspender_hasta)
        Opcion(!conFin, stringResource(Res.string.suspender_sin_fin)) { conFin = false; errores = emptyList() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Opcion(conFin, stringResource(Res.string.suspender_hasta_dia), Modifier.weight(1f)) { conFin = true; errores = emptyList() }
            SelectorFecha(hasta, Modifier.weight(1f), containerColor = MaterialTheme.colorScheme.surface) { d -> hasta = d; conFin = true; errores = emptyList() }
        }
        if (intervalo != null && conFin) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.suspender_primera_toma), Modifier.weight(1f))
                SelectorHoraBoton(horaPrimera, containerColor = MaterialTheme.colorScheme.surface) { horaPrimera = it; errores = emptyList() }
            }
            Text(stringResource(Res.string.suspender_primera_toma_ayuda), style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(Res.string.suspender_efecto), style = MaterialTheme.typography.bodyMedium)
        errores.forEach { Text(mensaje(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        FilaBotones {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = alTerminar) {
                Text(stringResource(Res.string.cancelar))
            }
            Button(shape = MaterialTheme.shapes.small, onClick = {
                alcance.launch {
                    val r = gestion.suspender(t.id, GestionTratamientos.PeticionSuspension(desde, hasta.takeIf { conFin }, horaPrimera.takeIf { intervalo != null && conFin }))
                    if (r.isEmpty()) {
                        dependencias.gestionTomas.actualizarVentana()
                        alTerminar()
                    } else {
                        errores = r
                    }
                }
            }) { Text(stringResource(Res.string.accion_suspender)) }
        }
    }
}

/** Reanudar un intervalo: el usuario indica la primera toma, por defecto ahora (D-031, BR-029a); el cuerpo nombra el tratamiento de [f]. */
@Composable
fun DialogoReanudarIntervalo(f: TratamientosViewModel.Fila, dependencias: Dependencias, alTerminar: () -> Unit) {
    val t = f.tratamiento
    val zona = dependencias.reloj.zona()
    val ahora = dependencias.reloj.ahora().toLocalDateTime(zona)
    var dia by remember { mutableStateOf(ahora.date) }
    var horaToma by remember { mutableStateOf(LocalTime(ahora.hour, ahora.minute)) }
    var errores by remember { mutableStateOf(emptyList<ErrorValidacion>()) }
    val alcance = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = alTerminar,
        title = { Text(stringResource(Res.string.reanudar_titulo)) },
        text = {
            CuerpoDialogo {
                Text(stringResource(Res.string.med_de_miembro, f.medicamento.nombreVisible, f.miembro.nombre.texto), fontWeight = FontWeight.SemiBold)
                Text(stringResource(Res.string.reanudar_texto))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectorFecha(dia, Modifier.weight(1f)) { dia = it; errores = emptyList() }
                    SelectorHoraBoton(horaToma) { horaToma = it; errores = emptyList() }
                }
                errores.forEach { Text(mensaje(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                alcance.launch {
                    val r = dependencias.gestionTratamientos.reanudar(t.id, dia.atTime(horaToma).toInstant(zona))
                    if (r.isEmpty()) {
                        dependencias.gestionTomas.actualizarVentana()
                        alTerminar()
                    } else {
                        errores = r
                    }
                }
            }) { Text(stringResource(Res.string.reanudar)) }
        },
        dismissButton = { BotonContorno(onClick = alTerminar) { Text(stringResource(Res.string.cancelar)) } },
    )
}

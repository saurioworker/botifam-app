package es.botifam.ui.historial

import es.botifam.ui.comun.nombreVisible
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.ConBotonInferior
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.SelectorFecha
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.comun.fechaLarga
import es.botifam.ui.comun.periodoConAno
import es.botifam.ui.hoy.DetalleToma
import es.botifam.ui.hoy.FilaCompacta
import es.botifam.ui.hoy.HoyViewModel
import es.botifam.ui.hoy.tituloFecha
import es.botifam.ui.recursos.*
import es.botifam.ui.tratamientos.FiltroMiembros
import es.botifam.ui.tratamientos.TratamientosViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

@Composable
private fun vmHistorial(dependencias: Dependencias) = viewModel {
    HoyViewModel(
        dependencias.gestionTomas, dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin,
        dependencias.ajustesGrupo, dependencias.filtroMiembro, dependencias.reloj.zona(),
    )
}

private fun registros(e: HoyViewModel.Estado) = registros(e.porId.values)

/** P23 Historial de un tratamiento (F011; D-185, D-187, D-188). */
@Composable
fun PantallaHistorialTratamiento(dependencias: Dependencias, tratamientoId: String, alVolver: () -> Unit) {
    val vm = vmHistorial(dependencias)
    val e by vm.estado.collectAsStateWithLifecycle()
    val detalle by vm.detalle.collectAsStateWithLifecycle()
    // El tratamiento, su miembro y su medicamento, como P09: la cabecera existe también sin registros.
    val vmTratamientos = viewModel {
        TratamientosViewModel(dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin, MutableStateFlow(null))
    }
    val et by vmTratamientos.estado.collectAsStateWithLifecycle()
    val f = (et.activos + et.finalizados).firstOrNull { it.tratamiento.id == tratamientoId } ?: return
    val hoy = e.hoy ?: return
    val zona = dependencias.reloj.zona()
    // Sin filtro de miembro ni «Limpiar» (D-185).
    val filas = deTratamiento(e.porId.values, tratamientoId)
    Column(Modifier.fillMaxSize()) {
        Cabecera(
            stringResource(Res.string.historial_titulo), alVolver,
            lineas = listOf(f.medicamento.nombreVisible, f.miembro.nombre.texto, periodoConAno(f.tratamiento, zona)),
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp)) {
            if (filas.isEmpty()) item { Vacio(stringResource(Res.string.historial_trat_vacio)) }
            registrosPorDia(filas, hoy, zona) { fila ->
                FilaCompacta(fila, dependencias, alTocar = { vm.verDetalle(fila) }, conAvisos = false, enHistorial = true)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    detalle?.let { DetalleToma(it, vm, dependencias) }
}

/** Registros agrupados por el día de su `momento` (D-155), con su cabecera de día y en una tarjeta (P18, P23). */
private fun LazyListScope.registrosPorDia(
    filas: List<HoyViewModel.Fila>,
    hoy: LocalDate,
    zona: TimeZone,
    fila: @Composable (HoyViewModel.Fila) -> Unit,
) {
    val porDia = filas.groupBy { momento(it.toma).toLocalDateTime(zona).date }.toList()
    items(porDia, key = { it.first.toString() }) { (dia, delDia) ->
        val titulo = if (dia == hoy) stringResource(Res.string.pestana_hoy) + " · " + tituloFecha(dia) else tituloFecha(dia)
        CabeceraSeccion(titulo)
        Tarjeta {
            Column {
                delDia.forEachIndexed { i, f ->
                    if (i > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    fila(f)
                }
            }
        }
    }
}

@Composable
private fun Vacio(texto: String) {
    Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
}

/** P18 Historial (F011; D-077, D-091, D-100, D-128, D-133, D-134, D-155): por días, con el filtro común. */
@Composable
fun PantallaHistorial(dependencias: Dependencias, alVolver: () -> Unit, alLimpiar: () -> Unit) {
    val vm = vmHistorial(dependencias)
    val e by vm.estado.collectAsStateWithLifecycle()
    val detalle by vm.detalle.collectAsStateWithLifecycle()
    val hoy = e.hoy ?: return
    val zona = dependencias.reloj.zona()
    val filtrados = deMiembro(registros(e), e.filtro?.id)
    // «Limpiar» fijo abajo, a todo el ancho, sin «+» y deshabilitado sin registros; la cabecera, solo «‹» y el título (D-214(4)).
    ConBotonInferior(
        stringResource(Res.string.historial_limpiar), alLimpiar, Modifier.fillMaxSize(),
        conMas = false, habilitado = registros(e).isNotEmpty(),
    ) {
        Cabecera(stringResource(Res.string.historial_titulo), alVolver)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp)) {
            item { FiltroMiembros(e.miembros, e.filtro?.id, sangrado = 20.dp) { dependencias.filtroMiembro.value = it } }
            if (filtrados.isEmpty()) item {
                Vacio(e.filtro?.let { stringResource(Res.string.historial_vacio_de, it.nombre.texto) } ?: stringResource(Res.string.historial_vacio))
            }
            registrosPorDia(filtrados, hoy, zona) { f ->
                FilaCompacta(f, dependencias, alTocar = { vm.verDetalle(f) }, conAvisos = false, enHistorial = true)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    detalle?.let { DetalleToma(it, vm, dependencias) }
}

/**
 * P19 Limpieza del historial (F011; BR-082..086, BR-088, D-019, D-020, D-079, D-158, D-159): alcance, recuento y
 * confirmación, siempre dentro del filtro común por miembro; nombra a quién afecta la limpieza.
 */
@Composable
fun PantallaLimpiarHistorial(dependencias: Dependencias, alVolver: () -> Unit) {
    val vm = vmHistorial(dependencias)
    val e by vm.estado.collectAsStateWithLifecycle()
    val hoy = e.hoy ?: return
    val zona = dependencias.reloj.zona()
    val todos = registros(e)
    var alcance by remember { mutableStateOf(Alcance.AntesDe) }
    var fecha by remember { mutableStateOf(hoy.minus(DatePeriod(months = 1))) }
    var tratamientoId by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf(false) }
    val miembroId = e.filtro?.id
    val ofrecidos = tratamientosOfrecidos(todos, miembroId)
    val seleccion = seleccionLimpieza(todos, miembroId, alcance, fecha, tratamientoId, zona)
    val sinSeleccion = seleccion.isEmpty()
    LaunchedEffect(sinSeleccion) { if (sinSeleccion) confirmar = false }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.limpiar_titulo), alVolver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CabeceraSeccion(stringResource(Res.string.limpiar_pregunta))
            Tarjeta {
                Column(Modifier.padding(vertical = 4.dp)) {
                    Opcion(stringResource(Res.string.limpiar_antes), alcance == Alcance.AntesDe) { alcance = Alcance.AntesDe }
                    if (alcance == Alcance.AntesDe) {
                        SelectorFecha(fecha, Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 8.dp)) { fecha = it }
                    }
                    Opcion(stringResource(Res.string.limpiar_tratamiento), alcance == Alcance.Tratamiento) { alcance = Alcance.Tratamiento }
                    if (alcance == Alcance.Tratamiento) {
                        var abierto by remember { mutableStateOf(false) }
                        val elegido = ofrecidos.firstOrNull { it.tratamiento.id == tratamientoId }
                        Box(Modifier.padding(start = 52.dp, end = 16.dp, bottom = 8.dp)) {
                            BotonContorno(shape = MaterialTheme.shapes.small, onClick = { abierto = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(elegido?.let { etiquetaTratamiento(it) } ?: stringResource(Res.string.elegir), modifier = Modifier.weight(1f))
                                Text("▾")
                            }
                            DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                                ofrecidos.forEach { o ->
                                    DropdownMenuItem(text = { Text(etiquetaTratamiento(o)) }, onClick = {
                                        abierto = false
                                        tratamientoId = o.tratamiento.id
                                    })
                                }
                            }
                        }
                    }
                    Opcion(stringResource(Res.string.limpiar_todo), alcance == Alcance.Todo) { alcance = Alcance.Todo }
                }
            }
            Text(textoAfectado(afectadoDelFiltro(e.filtro), alcance = null, fecha), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (seleccion.isEmpty() && (alcance != Alcance.Tratamiento || tratamientoId != null)) {
                Text(stringResource(Res.string.limpiar_sin_registros), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        Button(
            shape = MaterialTheme.shapes.small, onClick = { confirmar = true }, enabled = seleccion.isNotEmpty(),
            // Deshabilitado, opaco sobre el fondo (D-214(5)).
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(disabledContainerColor = es.botifam.ui.comun.contenedorDesactivadoOpaco()),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 48.dp),
        ) { Text(stringResource(Res.string.limpiar_continuar)) }
    }
    if (confirmar && seleccion.isNotEmpty()) {
        val n = seleccion.size
        val opcion = ofrecidos.firstOrNull { it.tratamiento.id == tratamientoId }
        val texto = textoAfectado(afectadoConfirmacion(alcance, e.filtro, opcion), alcance, fecha)
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text(if (n == 1) stringResource(Res.string.limpiar_confirmar_uno) else stringResource(Res.string.limpiar_confirmar_varios, n)) },
            text = { Text(texto) },
            confirmButton = {
                es.botifam.ui.comun.BotonPeligro(stringResource(Res.string.eliminar)) {
                    confirmar = false
                    vm.eliminarRegistros(seleccion.map { it.toma.id }, alVolver)
                }
            },
            dismissButton = { BotonContorno(onClick = { confirmar = false }) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
}

/** «Aspirina de Ana», con el distintivo de las no pautadas si es el tratamiento «a demanda» (D-159). */
@Composable
private fun nombreTratamiento(o: OpcionTratamiento): String =
    stringResource(Res.string.med_de_miembro, o.medicamento.nombreVisible, o.miembro.nombre.texto) +
        (if (o.noPautadas) " · " + stringResource(Res.string.limpiar_no_pautadas) else "")

/** Opción del selector: «Aspirina de Ana · 4 registros», «Aspirina de Ana · No pautadas · 3 registros» (D-159). */
@Composable
private fun etiquetaTratamiento(o: OpcionTratamiento): String =
    nombreTratamiento(o) + " · " +
        (if (o.registros == 1) stringResource(Res.string.n_registros_uno) else stringResource(Res.string.n_registros, o.registros))

/**
 * Texto que nombra a quién afecta la limpieza (D-158, D-159): la explicación de P19 con `alcance` nulo, o la
 * confirmación del alcance elegido.
 */
@Composable
private fun textoAfectado(afectado: Afectado, alcance: Alcance?, fecha: LocalDate): String = when (afectado) {
    Afectado.TodosLosMiembros -> when (alcance) {
        null, Alcance.Tratamiento -> stringResource(Res.string.limpiar_explicacion)
        Alcance.AntesDe -> stringResource(Res.string.limpiar_texto_antes, fechaLarga(fecha))
        Alcance.Todo -> stringResource(Res.string.limpiar_texto_todo)
    }
    is Afectado.DeMiembro -> afectado.miembro.nombre.texto.let { nombre ->
        when (alcance) {
            null, Alcance.Tratamiento -> stringResource(Res.string.limpiar_explicacion_de, nombre)
            Alcance.AntesDe -> stringResource(Res.string.limpiar_texto_antes_de, nombre, fechaLarga(fecha))
            Alcance.Todo -> stringResource(Res.string.limpiar_texto_todo_de, nombre)
        }
    }
    is Afectado.DeTratamiento -> stringResource(Res.string.limpiar_texto_tratamiento, nombreTratamiento(afectado.opcion))
}

@Composable
private fun Opcion(texto: String, elegida: Boolean, alElegir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = elegida, onClick = alElegir, role = Role.RadioButton).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = elegida, onClick = null)
        Text(texto, style = MaterialTheme.typography.bodyLarge)
    }
}

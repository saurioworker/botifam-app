package es.botifam.ui.miembros

import es.botifam.ui.comun.camposSobreFondo
import es.botifam.ui.comun.ConBotonInferior
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.BotonPeligro
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CuerpoDialogo
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.SelectorHoraBoton
import es.botifam.ui.comun.fechaCorta
import es.botifam.ui.comun.mensaje
import es.botifam.ui.comun.resumenPauta
import es.botifam.ui.comun.sinSepararCantidades
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.ajustes_cancelar
import es.botifam.ui.recursos.ajustes_aceptar
import es.botifam.ui.recursos.miembro_editar_titulo
import es.botifam.ui.recursos.ajustes_franja
import es.botifam.ui.recursos.ajustes_franja_a
import es.botifam.ui.recursos.ajustes_franja_de
import es.botifam.ui.recursos.ajustes_franja_explicacion
import es.botifam.ui.recursos.ajustes_seccion_alarma
import es.botifam.ui.recursos.miembro_franja_al_momento
import es.botifam.ui.recursos.miembro_guardar
import es.botifam.ui.recursos.miembro_inicial_explicacion
import es.botifam.ui.recursos.miembro_nombre
import es.botifam.ui.recursos.miembro_nuevo_titulo
import es.botifam.ui.recursos.miembro_retirar
import es.botifam.ui.recursos.miembro_retirar_con_tratamientos
import es.botifam.ui.recursos.miembro_retirar_confirmar
import es.botifam.ui.recursos.miembro_retirar_finalizaran
import es.botifam.ui.recursos.miembro_retirar_simple
import es.botifam.ui.recursos.miembro_retirar_titulo
import es.botifam.ui.recursos.miembro_retirar_y_finalizar
import es.botifam.ui.recursos.miembro_ultimo
import es.botifam.ui.recursos.miembros_retirados_enlace
import es.botifam.ui.recursos.miembros_titulo
import es.botifam.ui.recursos.miembros_tratamientos_activos
import es.botifam.ui.recursos.miembros_un_tratamiento_activo
import es.botifam.ui.recursos.retirados_fecha
import es.botifam.ui.recursos.retirados_nombre_en_uso
import es.botifam.ui.recursos.retirados_reactivar
import es.botifam.ui.recursos.retirados_titulo
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/** P16 Lista de miembros (F002): nombre y tratamientos activos. */
@Composable
fun PantallaMiembros(
    dependencias: Dependencias,
    alVolver: () -> Unit,
    alNuevo: () -> Unit,
    alEditar: (String) -> Unit,
    alVerRetirados: () -> Unit,
) {
    val vm = viewModel { MiembrosViewModel(dependencias.gestionMiembros) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    // «Nuevo miembro» a todo el ancho, fijo abajo (D-196(7)).
    ConBotonInferior(stringResource(Res.string.miembro_nuevo_titulo), alNuevo, Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.miembros_titulo), alVolver)
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            if (estado.activos.isNotEmpty()) item {
                es.botifam.ui.comun.ListaEnTarjeta(estado.activos) { fila ->
                    es.botifam.ui.comun.FilaNavegable({ alEditar(fila.miembro.id) }) {
                        Text(fila.miembro.nombre.texto, style = MaterialTheme.typography.titleSmall)
                        textoTratamientos(fila.tratamientos)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (estado.retirados.isNotEmpty()) {
                item {
                    BotonContorno(shape = MaterialTheme.shapes.small, onClick = alVerRetirados, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(stringResource(Res.string.miembros_retirados_enlace, estado.retirados.size))
                    }
                }
            }
        }
    }
}

/** Texto «N tratamientos activos»; nada si no tiene. */
@Composable
private fun textoTratamientos(tratamientos: List<TratamientoActivo>): String? = when (tratamientos.size) {
    0 -> null
    1 -> stringResource(Res.string.miembros_un_tratamiento_activo)
    else -> stringResource(Res.string.miembros_tratamientos_activos, tratamientos.size)
}

/** Vista de miembros retirados (D-076): consulta y reactivación. */
@Composable
fun PantallaRetirados(dependencias: Dependencias, alVolver: () -> Unit) {
    val vm = viewModel { MiembrosViewModel(dependencias.gestionMiembros) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    val rechazado by vm.reactivacionRechazada.collectAsStateWithLifecycle()
    LaunchedEffect(estado.cargado, estado.retirados.isEmpty()) {
        if (estado.cargado && estado.retirados.isEmpty()) alVolver()
    }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.retirados_titulo), alVolver)
        LazyColumn {
            items(estado.retirados, key = { it.miembro.id }) { fila ->
                ListItem(
                    headlineContent = { Text(fila.miembro.nombre.texto) },
                    supportingContent = {
                        fila.miembro.retiradoEn?.let {
                            Text(stringResource(Res.string.retirados_fecha, fechaCorta(it, dependencias.reloj.zona())))
                        }
                    },
                    trailingContent = {
                        BotonContorno(shape = MaterialTheme.shapes.small, onClick = { vm.reactivar(fila.miembro) }) {
                            Text(stringResource(Res.string.retirados_reactivar))
                        }
                    },
                )
                HorizontalDivider()
            }
        }
    }
    rechazado?.let { nombre ->
        AlertDialog(
            onDismissRequest = vm::cerrarAviso,
            text = { Text(stringResource(Res.string.retirados_nombre_en_uso, nombre)) },
            confirmButton = { Button(onClick = vm::cerrarAviso) { Text(stringResource(Res.string.ajustes_aceptar)) } },
        )
    }
}

/** P17 Alta, edición y retirada de un miembro (F002). */
@Composable
fun PantallaFormularioMiembro(dependencias: Dependencias, id: String?, alVolver: () -> Unit) {
    val vm = viewModel(key = "miembro-$id") { FormularioMiembroViewModel(dependencias.gestionMiembros, id) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(estado.terminado) { if (estado.terminado) alVolver() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Cabecera(stringResource(if (estado.esAlta) Res.string.miembro_nuevo_titulo else Res.string.miembro_editar_titulo), alVolver)
        Column(Modifier.fillMaxWidth().padding(16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                colors = camposSobreFondo(),
                value = estado.nombre,
                onValueChange = vm::editar,
                label = { Text(stringResource(Res.string.miembro_nombre)) },
                isError = estado.error != null,
                supportingText = {
                    Text(estado.error?.let { mensaje(it, deMiembro = true) } ?: stringResource(Res.string.miembro_inicial_explicacion))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            estado.franja?.let { SeccionFranja(it, estado.errorFranja, vm::cambiarFranja) }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shape = MaterialTheme.shapes.small, onClick = vm::guardar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.miembro_guardar)) }
            if (!estado.esAlta) {
                BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small,
                    onClick = vm::pedirRetirada,
                    enabled = estado.puedeRetirar,
                    destructiva = true,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.miembro_retirar)) }
                if (!estado.puedeRetirar) {
                    Text(stringResource(Res.string.miembro_ultimo), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    estado.confirmarRetirada?.let { tratamientos ->
        DialogoRetirada(estado.nombre.take(Nombre.LONGITUD_MAXIMA), tratamientos, alConfirmar = vm::retirar, alCancelar = vm::cancelarRetirada)
    }
}

/** Alarma de toma del miembro (D-146): interruptor y horas; se guarda al cambiarla, sin «Guardar». */
@Composable
private fun SeccionFranja(franja: FranjaAlarma, error: ErrorValidacion?, alCambiar: (Boolean, LocalTime, LocalTime) -> Unit) {
    CabeceraSeccion(stringResource(Res.string.ajustes_seccion_alarma))
    // Toda la fila es el interruptor, con su texto (UX-29).
    Row(
        Modifier.fillMaxWidth().toggleable(value = franja.activa, role = Role.Switch, onValueChange = { alCambiar(it, franja.inicio, franja.fin) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.ajustes_franja), Modifier.weight(1f))
        Switch(checked = franja.activa, onCheckedChange = null)
    }
    if (franja.activa) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.ajustes_franja_de))
            SelectorHoraBoton(franja.inicio, containerColor = MaterialTheme.colorScheme.surface) { alCambiar(true, it, franja.fin) }
            Text(stringResource(Res.string.ajustes_franja_a))
            SelectorHoraBoton(franja.fin, containerColor = MaterialTheme.colorScheme.surface) { alCambiar(true, franja.inicio, it) }
        }
        error?.let { Text(mensaje(it), color = MaterialTheme.colorScheme.error) }
    }
    Text(
        stringResource(Res.string.ajustes_franja_explicacion) + " " + stringResource(Res.string.miembro_franja_al_momento),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Confirmación de la retirada: simple, o con los tratamientos que se finalizarán (D-075, BR-006a). */
@Composable
private fun DialogoRetirada(nombre: String, tratamientos: List<TratamientoActivo>, alConfirmar: () -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(Res.string.miembro_retirar_titulo, nombre)) },
        text = {
            if (tratamientos.isEmpty()) {
                Text(stringResource(Res.string.miembro_retirar_simple))
            } else {
                CuerpoDialogo {
                    Text(stringResource(Res.string.miembro_retirar_con_tratamientos, nombre))
                    tratamientos.forEach { Text("·  ${sinSepararCantidades(it.medicamento)} — ${resumenPauta(it.tratamiento.pauta, it.unidad)}") }
                    Text(stringResource(Res.string.miembro_retirar_finalizaran))
                }
            }
        },
        confirmButton = {
            BotonPeligro(stringResource(if (tratamientos.isEmpty()) Res.string.miembro_retirar_confirmar else Res.string.miembro_retirar_y_finalizar), alConfirmar)
        },
        dismissButton = { BotonContorno(onClick = alCancelar) { Text(stringResource(Res.string.ajustes_cancelar)) } },
    )
}

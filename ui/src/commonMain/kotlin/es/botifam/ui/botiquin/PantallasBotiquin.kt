package es.botifam.ui.botiquin

import es.botifam.ui.comun.camposSobreFondo
import es.botifam.ui.comun.IconoConTexto
import es.botifam.ui.comun.dosisVisible
import es.botifam.ui.comun.nombreVisible
import es.botifam.ui.comun.partesPauta
import es.botifam.ui.recursos.ico_reloj
import es.botifam.ui.recursos.envase_anadir_titulo
import es.botifam.ui.recursos.formulario_nuevo_med
import es.botifam.ui.recursos.nombre_app
import es.botifam.ui.comun.ConBotonInferior
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.dominio.botiquin.AvisoBotiquin
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Existencias
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.BotonPeligro
import es.botifam.ui.comun.BotonTono
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CuerpoDialogo
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.HojaCompleta
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.Distintivo
import es.botifam.ui.comun.FilaNavegable
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.ListaEnTarjeta
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.comun.TituloPantalla
import es.botifam.ui.comun.fechaCorta
import es.botifam.ui.comun.mensaje
import es.botifam.ui.comun.resumenPauta
import es.botifam.ui.comun.sinSepararCantidades
import es.botifam.ui.recursos.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// ---------- P12 Botiquín ----------

/** P12 Botiquín (F003, F008): medicamentos activos por nombre, con existencias y marcas (D-071). */
@Composable
fun PantallaBotiquin(dependencias: Dependencias, alNuevo: () -> Unit, alAbrir: (String) -> Unit, alVerRetirados: () -> Unit) {
    val vm = viewModel { BotiquinViewModel(dependencias.gestionBotiquin, dependencias.ajustesGrupo) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    // «Nuevo medicamento» a todo el ancho, fijo abajo (D-196(7)).
    ConBotonInferior(stringResource(Res.string.formulario_nuevo_med), alNuevo, Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp)) {
        item {
            TituloPantalla(stringResource(Res.string.botiquin_titulo), antetitulo = stringResource(Res.string.nombre_app))
        }
        if (estado.cargado && estado.activos.isEmpty()) item {
            Text(stringResource(Res.string.botiquin_vacio), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (estado.activos.isNotEmpty()) item {
            ListaEnTarjeta(estado.activos) { fila ->
                val m = fila.medicamento
                val ex = fila.existencias
                FilaNavegable({ alAbrir(m.id) }) {
                    Text(m.nombreVisible, style = MaterialTheme.typography.titleSmall)
                    Text(resumen(ex, m.datos.unidad), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Marcas(ex)
                }
            }
        }
        if (estado.retirados.isNotEmpty()) item {
            // Queda sobre el fondo decorativo: relleno de superficie para que no se vean los motivos (D-183(3)).
            BotonContorno(
                shape = MaterialTheme.shapes.small, onClick = alVerRetirados, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                Text(stringResource(Res.string.botiquin_retirados_enlace, estado.retirados.size))
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    }
}

@Composable
private fun resumen(ex: Existencias, unidad: String): String {
    if (ex.envases.isEmpty()) return stringResource(Res.string.botiquin_sin_envases)
    val envases = if (ex.envases.size == 1) stringResource(Res.string.botiquin_un_envase)
    else stringResource(Res.string.botiquin_envases, ex.envases.size)
    return stringResource(Res.string.botiquin_utilizables, dosisVisible(ex.utilizables, unidad)) + " · " + envases
}

/** Marcas de la lista: stock bajo, caduca pronto, envase caducado y sin existencias (D-071, BR-063..066). */
@Composable
private fun Marcas(ex: Existencias) {
    val marcas = buildList {
        if (ex.sinExistencias) add(Res.string.marca_sin_existencias)
        if (ex.avisos.any { it is AvisoBotiquin.StockBajo }) add(Res.string.marca_stock_bajo)
        if (ex.avisos.any { it is AvisoBotiquin.Caducado }) add(Res.string.marca_caducado)
        if (ex.avisos.any { it is AvisoBotiquin.CaducaPronto }) add(Res.string.marca_caduca_pronto)
    }
    if (marcas.isEmpty()) return
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        marcas.forEach { Marca(it) }
    }
}

@Composable
private fun Marca(texto: StringResource) =
    Distintivo(stringResource(texto), Res.drawable.ico_aviso, MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.tertiaryContainer)

// ---------- Medicamentos retirados ----------

/** Medicamentos retirados (D-066): reactivar y, si nunca se usó, borrar (BR-019, BR-019a). */
@Composable
fun PantallaMedicamentosRetirados(dependencias: Dependencias, alVolver: () -> Unit) {
    val vm = viewModel { BotiquinViewModel(dependencias.gestionBotiquin, dependencias.ajustesGrupo) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    val rechazado by vm.reactivacionRechazada.collectAsStateWithLifecycle()
    val borrar by vm.confirmarBorrado.collectAsStateWithLifecycle()
    LaunchedEffect(estado.cargado, estado.retirados.isEmpty()) { if (estado.cargado && estado.retirados.isEmpty()) alVolver() }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.retirados_med_titulo), alVolver)
        LazyColumn {
            items(estado.retirados, key = { it.medicamento.id }) { r ->
                ListItem(
                    headlineContent = { Text(r.medicamento.nombreVisible) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            r.medicamento.retiradoEn?.let {
                                Text(stringResource(Res.string.retirados_med_fecha, fechaCorta(it, dependencias.reloj.zona())))
                            }
                            // «Borrar», con contorno y texto de error, separado de «Reactivar» (D-173, UX-19).
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BotonContorno(shape = MaterialTheme.shapes.small, onClick = { vm.reactivar(r.medicamento) }) { Text(stringResource(Res.string.retirados_reactivar)) }
                                if (r.puedeBorrarse) {
                                    BotonContorno(
                                        shape = MaterialTheme.shapes.small,
                                        onClick = { vm.pedirBorrado(r.medicamento) },
                                        destructiva = true,
                                    ) { Text(stringResource(Res.string.borrar_definitivamente)) }
                                }
                            }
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
            text = { Text(stringResource(Res.string.reactivar_med_repetido, sinSepararCantidades(nombre))) },
            confirmButton = { Button(onClick = vm::cerrarAviso) { Text(stringResource(Res.string.ajustes_aceptar)) } },
        )
    }
    borrar?.let { m ->
        AlertDialog(
            onDismissRequest = vm::cancelarBorrado,
            title = { Text(stringResource(Res.string.borrar_med_titulo, m.nombreVisible)) },
            text = { Text(stringResource(Res.string.borrar_med_texto)) },
            confirmButton = { BotonPeligro(stringResource(Res.string.borrar_definitivamente), vm::borrar) },
            dismissButton = { BotonContorno(onClick = vm::cancelarBorrado) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
}

// ---------- P13 Detalle ----------

/** P13 Detalle de medicamento (F003, F008): existencias, avisos y envases por caducidad (FEFO). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaDetalleMedicamento(
    dependencias: Dependencias,
    id: String,
    alVolver: () -> Unit,
    alEditar: () -> Unit,
    alAbrirTratamiento: (String) -> Unit,
    abrirEnvase: Boolean = false,
) {
    // Volver una sola vez: al retirar, la acción y la detección de «retirado» piden volver a la vez.
    var salido by remember { mutableStateOf(false) }
    val alVolver = { if (!salido) { salido = true; alVolver() } }
    val vm = viewModel(key = "med-$id") { DetalleMedicamentoViewModel(dependencias.gestionBotiquin, dependencias.ajustesGrupo, id) }
    val datos by vm.datos.collectAsStateWithLifecycle()
    val hoja by vm.hoja.collectAsStateWithLifecycle()
    val retirada by vm.confirmarRetirada.collectAsStateWithLifecycle()
    val tratamientos by vm.tratamientos.collectAsStateWithLifecycle()
    val m = datos.medicamento
    LaunchedEffect(datos.cargado, m?.retiradoEn) { if (datos.cargado && (m == null || m.retiradoEn != null)) alVolver() }
    // Recién dado de alta: se presenta directamente «Añadir envase»; al cancelarlo queda el detalle (D-074, D-136).
    LaunchedEffect(datos.cargado) { if (abrirEnvase && datos.cargado && m != null) vm.abrirEnvaseTrasAlta() }
    if (m == null || datos.existencias == null) return
    val ex = datos.existencias!!
    val unidad = m.datos.unidad
    val hoy = dependencias.gestionBotiquin.hoy()
    // «Añadir envase», la acción de alta, a todo el ancho y fija abajo (D-196(9)).
    ConBotonInferior(stringResource(Res.string.envase_anadir_titulo), vm::abrirNuevoEnvase, Modifier.fillMaxSize()) {
        Cabecera(m.nombreVisible, alVolver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.botiquin_utilizables, dosisVisible(ex.utilizables, unidad)), style = MaterialTheme.typography.titleLarge)
                    val caducadas = Cantidad(ex.fisicas.milesimas - ex.utilizables.milesimas)
                    if (caducadas.milesimas > 0) {
                        Text(stringResource(Res.string.detalle_fisicas, ex.fisicas.texto(), caducadas.texto()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val umbral = m.datos.umbral?.let { stringResource(Res.string.detalle_umbral, it.texto()) }
                    Text(listOfNotNull(stringResource(Res.string.detalle_unidad, unidad), umbral).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ex.avisos.forEach { Aviso(it, unidad) }
            CabeceraSeccion(stringResource(Res.string.detalle_envases))
            if (ex.envases.isNotEmpty()) ListaEnTarjeta(ex.envases) { e -> FilaEnvase(e, unidad, hoy) { vm.abrirEnvase(e) } }
            m.datos.observaciones?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (tratamientos.isNotEmpty()) {
                CabeceraSeccion(stringResource(Res.string.tratamientos_que_lo_usan))
                ListaEnTarjeta(tratamientos) { t ->
                    // Como en la lista de tratamientos: dosis y, aparte, el cuándo con reloj (D-196(5)).
                    val (dosis, cuando) = partesPauta(t.tratamiento.pauta, unidad)
                    FilaNavegable({ alAbrirTratamiento(t.id) }) {
                        Text(t.miembro, style = MaterialTheme.typography.titleSmall)
                        dosis?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        // Reloj de SV-3 centrado en la primera línea del cuándo (§5.1).
                        IconoConTexto(Res.drawable.ico_reloj, MaterialTheme.colorScheme.onSurface, 16.dp, 6.dp, MaterialTheme.typography.bodyMedium, cuando) { m ->
                            Text(cuando, style = MaterialTheme.typography.bodyMedium, modifier = m)
                        }
                    }
                }
            }
            // Al final del contenido: «Editar» y, debajo, la acción destructiva, lejos de «Añadir envase» (UX-19,
            // D-196(9)). Relleno opaco sobre el fondo decorativo (D-183(3), D-196(10)).
            BotonContorno(
                shape = MaterialTheme.shapes.small, onClick = alEditar, containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text(stringResource(Res.string.detalle_editar)) }
            BotonContorno(shape = MaterialTheme.shapes.small,
                onClick = vm::pedirRetirada,
                destructiva = true,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) { Text(stringResource(Res.string.detalle_retirar)) }
        }
    }
    hoja?.let { h -> HojaEnvase(h, m.nombreVisible, unidad, vm) }
    retirada?.let { tratamientos -> DialogoRetirarMedicamento(m.nombreVisible, tratamientos, { vm.retirar(alVolver) }, vm::cancelarRetirada) }
}

@Composable
private fun Aviso(aviso: AvisoBotiquin, unidad: String) {
    val texto = when (aviso) {
        is AvisoBotiquin.StockBajo -> stringResource(Res.string.aviso_stock_bajo, dosisVisible(aviso.utilizables, unidad), aviso.umbral.texto())
        is AvisoBotiquin.Caducado -> stringResource(Res.string.aviso_caducado, dosisVisible(aviso.envase.cantidad, unidad))
        is AvisoBotiquin.CaducaPronto -> stringResource(
            Res.string.aviso_caduca_pronto, mesAnio(aviso.envase.caducidad), dosisVisible(aviso.envase.cantidad, unidad),
        )
    }
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        // ⚠ de SV-3 centrado en la primera línea del aviso (§5.1).
        IconoConTexto(Res.drawable.ico_aviso, MaterialTheme.colorScheme.tertiary, 18.dp, 10.dp, MaterialTheme.typography.bodyMedium, texto, Modifier.padding(14.dp)) { m ->
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = m)
        }
    }
}

@Composable
private fun FilaEnvase(e: Envase, unidad: String, hoy: LocalDate, alTocar: () -> Unit) {
    val caducado = e.caducado(hoy)
    val fecha = when {
        e.caducidad == null -> stringResource(Res.string.envase_sin_caducidad)
        caducado -> stringResource(Res.string.envase_caduco, mesAnio(e.caducidad))
        else -> stringResource(Res.string.envase_caduca, mesAnio(e.caducidad))
    }
    FilaNavegable(alTocar) {
        Text(fecha, style = MaterialTheme.typography.titleSmall)
        Text(dosisVisible(e.cantidad, unidad), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (caducado) Row(Modifier.padding(top = 4.dp)) { Marca(Res.string.marca_caducado) }
    }
}

/** «03/2027» */
private fun mesAnio(m: YearMonth?): String = m?.let { "${(it.month.ordinal + 1).toString().padStart(2, '0')}/${it.year}" }.orEmpty()

/** P15: añadir envase (reponer) o ajustar y retirar uno existente. */
@Composable
private fun HojaEnvase(h: DetalleMedicamentoViewModel.Hoja, nombre: String, unidad: String, vm: DetalleMedicamentoViewModel) {
    // Mismo estilo que las hojas de toma (D-126), a pantalla completa y desplazable (D-167, UX-28).
    HojaCompleta(stringResource(if (h.envase == null) Res.string.envase_anadir_titulo else Res.string.envase_titulo), vm::cerrarHoja) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icono(Res.drawable.ico_medicamento, MaterialTheme.colorScheme.primary, 24.dp) }
            }
            Text(nombre, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 14.dp))
        }
        Tarjeta {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = h.cantidad,
            onValueChange = { vm.editarHoja(cantidad = it) },
            label = { Text(stringResource(if (h.envase == null) Res.string.envase_cantidad else Res.string.envase_cantidad_restante)) },
            suffix = { Text(es.botifam.dominio.botiquin.pluralUnidad(unidad)) },
            isError = h.errorCantidad != null,
            supportingText = {
                Text(h.errorCantidad?.let { mensaje(it) } ?: stringResource(if (h.envase != null) Res.string.envase_ajuste_ayuda else Res.string.envase_cantidad_ayuda))
            },
            singleLine = true, shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        }
        }
        Tarjeta {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(Res.string.envase_caducidad), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = h.mes, onValueChange = { vm.editarHoja(mes = it.take(2)) },
                label = { Text(stringResource(Res.string.envase_mes)) }, singleLine = true, isError = h.errorCaducidad != null,
                supportingText = { Text(stringResource(Res.string.envase_mes_ayuda)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.small, modifier = Modifier.width(96.dp),
            )
            OutlinedTextField(
                value = h.anio, onValueChange = { vm.editarHoja(anio = it.take(4)) },
                label = { Text(stringResource(Res.string.envase_anio)) }, singleLine = true, isError = h.errorCaducidad != null,
                supportingText = { Text(stringResource(Res.string.envase_anio_ayuda)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.small, modifier = Modifier.width(120.dp),
            )
        }
        h.errorCaducidad?.let { Text(mensaje(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        }
        if (h.envase == null) Text(stringResource(Res.string.envase_nuevo_ayuda), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilaBotones {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::cerrarHoja) { Text(stringResource(Res.string.cancelar)) }
            Button(shape = MaterialTheme.shapes.small, onClick = vm::guardarHoja) {
                Text(stringResource(if (h.envase == null) Res.string.anadir else Res.string.guardar))
            }
        }
        if (h.envase != null) {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small,
                onClick = vm::pedirRetiradaEnvase,
                destructiva = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(Res.string.envase_retirar)) }
        }
    }
    if (h.confirmarRetirada && h.envase != null) {
        AlertDialog(
            onDismissRequest = vm::cancelarRetiradaEnvase,
            title = { Text(stringResource(Res.string.retirar_envase_titulo)) },
            text = {
                Text(
                    listOfNotNull(
                        h.envase.caducidad?.let { stringResource(Res.string.envase_caduca, mesAnio(it)) },
                        dosisVisible(h.envase.cantidad, unidad),
                    ).joinToString(" · ") + ".\n\n" + stringResource(Res.string.retirar_envase_texto),
                )
            },
            confirmButton = { BotonPeligro(stringResource(Res.string.retirar), vm::retirarEnvase) },
            dismissButton = { BotonContorno(onClick = vm::cancelarRetiradaEnvase) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
}

@Composable
private fun DialogoRetirarMedicamento(nombre: String, tratamientos: List<TratamientoActivo>, alConfirmar: () -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(Res.string.retirar_med_titulo, nombre)) },
        text = {
            if (tratamientos.isEmpty()) {
                Text(stringResource(Res.string.retirar_med_texto))
            } else {
                CuerpoDialogo {
                    Text(stringResource(Res.string.retirar_med_con_tratamientos, nombre))
                    tratamientos.forEach { Text("·  ${it.miembro} — ${resumenPauta(it.tratamiento.pauta, it.unidad)}") }
                    Text(stringResource(Res.string.retirar_med_finalizaran))
                }
            }
        },
        confirmButton = {
            BotonPeligro(stringResource(if (tratamientos.isEmpty()) Res.string.retirar else Res.string.miembro_retirar_y_finalizar), alConfirmar)
        },
        dismissButton = { BotonContorno(onClick = alCancelar) { Text(stringResource(Res.string.cancelar)) } },
    )
}

// ---------- P14 Alta y edición ----------

/** P14 Alta y edición de medicamento (F003). Tras el alta se abre el detalle (D-074). */
@Composable
fun PantallaFormularioMedicamento(dependencias: Dependencias, id: String?, alVolver: () -> Unit, alGuardarNuevo: (String) -> Unit) {
    val vm = viewModel(key = "form-med-$id") { FormularioMedicamentoViewModel(dependencias.gestionBotiquin, id) }
    val e by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(e.guardado) {
        e.guardado?.let { if (e.esAlta) alGuardarNuevo(it) else alVolver() }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Cabecera(stringResource(if (e.esAlta) Res.string.formulario_nuevo_med else Res.string.formulario_editar_med), alVolver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Campo(e.nombre, Res.string.campo_nombre, e.errores.nombre, DatosMedicamento.MAX_NOMBRE, ayuda = Res.string.campo_nombre_ayuda, deMedicamento = true) { v -> vm.editar { it.copy(nombre = v) } }
            Campo(e.unidad, Res.string.campo_unidad, e.errores.unidad, DatosMedicamento.MAX_UNIDAD, ayuda = Res.string.campo_unidad_ayuda, minusculas = true) { v -> vm.editar { it.copy(unidad = v) } }
            // Vista previa de cómo se leerá la unidad en las tomas (D-138).
            val unidad = e.unidad.trim()
            if (unidad.isNotEmpty() && unidad.first().let { !it.isDigit() && it !in "½¼¾⅓⅔" }) {
                Text(
                    stringResource(Res.string.unidad_vista_previa, dosisVisible(Cantidad.de(1), unidad), dosisVisible(Cantidad.de(2), unidad)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
            Campo(e.concentracion, Res.string.campo_concentracion, e.errores.concentracion, DatosMedicamento.MAX_CORTO, ayuda = Res.string.campo_concentracion_ayuda, minusculas = true) { v -> vm.editar { it.copy(concentracion = v) } }
            Campo(e.umbral, Res.string.campo_umbral, e.errores.umbral, null, ayuda = Res.string.campo_umbral_ayuda, numerico = true) { v -> vm.editar { it.copy(umbral = v) } }
            Campo(e.observaciones, Res.string.campo_observaciones, e.errores.observaciones, DatosMedicamento.MAX_OBSERVACIONES, ayuda = Res.string.campo_observaciones_ayuda, unaLinea = false) { v -> vm.editar { it.copy(observaciones = v) } }
            if (e.repetido) Text(mensaje(ErrorValidacion.MedicamentoRepetido), color = MaterialTheme.colorScheme.error)
        }
        Button(shape = MaterialTheme.shapes.small, onClick = vm::guardar, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(stringResource(Res.string.guardar)) }
    }
}

@Composable
private fun Campo(
    valor: String,
    etiqueta: StringResource,
    error: ErrorValidacion?,
    limite: Int?,
    ayuda: StringResource? = null,
    numerico: Boolean = false,
    unaLinea: Boolean = true,
    minusculas: Boolean = false,
    deMedicamento: Boolean = false,
    alCambiar: (String) -> Unit,
) {
    OutlinedTextField(
        colors = camposSobreFondo(),
        value = valor,
        onValueChange = alCambiar,
        label = { Text(stringResource(etiqueta)) },
        isError = error != null,
        supportingText = (error?.let { mensaje(it, deMedicamento = deMedicamento, limite = limite) } ?: ayuda?.let { stringResource(it) })?.let { { Text(it) } },
        singleLine = unaLinea,
        minLines = if (unaLinea) 1 else 3,
        keyboardOptions = if (numerico) KeyboardOptions(keyboardType = KeyboardType.Decimal)
        else KeyboardOptions(capitalization = if (minusculas) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

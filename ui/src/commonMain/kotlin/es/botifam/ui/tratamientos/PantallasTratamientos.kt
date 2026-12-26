package es.botifam.ui.tratamientos

import es.botifam.ui.comun.camposSobreFondo
import es.botifam.ui.comun.IconoConTexto
import es.botifam.ui.comun.dosisVisible
import es.botifam.ui.comun.nombreVisible
import es.botifam.ui.recursos.ico_campana
import es.botifam.ui.recursos.nuevo_tratamiento
import es.botifam.ui.recursos.ico_reloj
import es.botifam.ui.recursos.nombre_app
import es.botifam.ui.comun.partesPauta
import es.botifam.ui.comun.ConBotonInferior
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.BotonPeligro
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CuerpoDialogo
import es.botifam.ui.comun.HojaCompleta
import es.botifam.ui.comun.OpcionesApiladas
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.Distintivo
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.FilaNavegable
import es.botifam.ui.comun.ListaEnTarjeta
import es.botifam.ui.comun.Segmentado
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.comun.TituloPantalla
import es.botifam.ui.comun.SelectorFecha
import es.botifam.ui.comun.SelectorHoraBoton
import es.botifam.ui.comun.fechaDia
import es.botifam.ui.comun.fechaLarga
import es.botifam.ui.comun.hora
import es.botifam.ui.comun.marcaInicio
import es.botifam.ui.comun.mensaje
import es.botifam.ui.comun.periodo
import es.botifam.ui.comun.periodoConAno
import es.botifam.dominio.tratamientos.EliminacionTratamiento
import org.jetbrains.compose.resources.pluralStringResource
import es.botifam.ui.comun.resumenPauta
import es.botifam.ui.recursos.*
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// ---------- P06 Lista ----------

/**
 * Filtro por miembro común a Hoy y Tratamientos (D-048, BR-075). Fila con desplazamiento horizontal de
 * borde a borde: `sangrado` es el margen lateral de la pantalla, que la fila rebasa para que el último
 * chip visible quede cortado contra el borde e indique que hay más. Al elegir un miembro que no se ve
 * entero, la fila se desplaza hasta él.
 */
@Composable
fun FiltroMiembros(miembros: List<Miembro>, seleccionado: String?, sangrado: androidx.compose.ui.unit.Dp = 0.dp, alElegir: (String?) -> Unit) {
    val estado = androidx.compose.foundation.lazy.rememberLazyListState()
    val opciones = listOf<Pair<String?, String>>(null to stringResource(Res.string.filtro_todos)) + miembros.map { it.id to it.nombre.texto }
    val indice = opciones.indexOfFirst { it.first == seleccionado }.coerceAtLeast(0)
    LaunchedEffect(indice) {
        val info = estado.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == indice }
        val entero = visible != null && visible.offset >= info.viewportStartOffset && visible.offset + visible.size <= info.viewportEndOffset
        if (!entero) estado.animateScrollToItem(indice)
    }
    androidx.compose.foundation.lazy.LazyRow(
        state = estado,
        modifier = Modifier.fillMaxWidth().layout { medible, restricciones ->
            val extra = sangrado.roundToPx() * 2
            val p = medible.measure(restricciones.copy(minWidth = restricciones.maxWidth + extra, maxWidth = restricciones.maxWidth + extra))
            layout(p.width - extra, p.height) { p.place(-extra / 2, 0) }
        },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = sangrado),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(opciones, key = { it.first ?: "" }) { (id, nombre) ->
            es.botifam.ui.comun.Chip(nombre, seleccionado == id) { alElegir(id) }
        }
    }
}

/**
 * P06 Lista de tratamientos (F004; D-055, D-063); con `enFinalizados`, se abre en la pestaña «Finalizados»
 * (vuelta tras eliminar, D-188(2)).
 */
@Composable
fun PantallaTratamientos(
    dependencias: Dependencias,
    alNuevo: () -> Unit,
    alAbrir: (String) -> Unit,
    enFinalizados: Boolean = false,
) {
    val vm = viewModel {
        TratamientosViewModel(dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin, dependencias.filtroMiembro)
    }
    val e by vm.estado.collectAsStateWithLifecycle()
    var pestana by remember { mutableIntStateOf(if (enFinalizados) 1 else 0) }
    val filas = if (pestana == 0) e.activos else e.finalizados
    val hoy = e.hoy
    // «Nuevo tratamiento» a todo el ancho, fijo abajo (D-196(7)).
    ConBotonInferior(stringResource(Res.string.nuevo_tratamiento), alNuevo, Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp)) {
        item {
            TituloPantalla(stringResource(Res.string.tratamientos_titulo), antetitulo = stringResource(Res.string.nombre_app))
            FiltroMiembros(e.miembros, e.filtro?.id, sangrado = 20.dp, alElegir = vm::filtrar)
        }
        item {
            Segmentado(
                listOf(stringResource(Res.string.pestana_activos, e.activos.size) to null, stringResource(Res.string.pestana_finalizados, e.finalizados.size) to null),
                pestana, Modifier.padding(top = 16.dp, bottom = 16.dp),
            ) { pestana = it }
        }
        if (hoy != null && filas.isEmpty()) item {
            val vacio = when {
                e.filtro == null -> stringResource(Res.string.tratamientos_vacio)
                pestana == 0 -> stringResource(Res.string.tratamientos_vacio_activos_de, e.filtro!!.nombre.texto)
                else -> stringResource(Res.string.tratamientos_vacio_finalizados_de, e.filtro!!.nombre.texto)
            }
            Text(vacio, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (filas.isNotEmpty()) item {
            ListaEnTarjeta(filas) { f ->
                FilaNavegable({ alAbrir(f.tratamiento.id) }) {
                    Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleSmall)
                    // Quién y cuánto; el cuándo, aparte y con reloj (D-196(5)).
                    val (dosis, cuando) = partesPauta(f.tratamiento.pauta, f.medicamento.datos.unidad)
                    Text(
                        listOfNotNull(f.miembro.nombre.texto, dosis).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Reloj de SV-3 centrado en la primera línea del cuándo (§5.1).
                    IconoConTexto(Res.drawable.ico_reloj, MaterialTheme.colorScheme.onSurface, 16.dp, 6.dp, MaterialTheme.typography.bodyMedium, cuando) { m ->
                        Text(cuando, style = MaterialTheme.typography.bodyMedium, modifier = m)
                    }
                    if (hoy != null) Text(periodo(f.tratamiento, hoy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val suspendido = f.tratamiento.suspendidoEn(dependencias.reloj.ahora(), dependencias.reloj.zona())
                    val inicio = hoy?.let { marcaInicio(f.tratamiento, it) }
                    val sinMas = hoy != null && f.tratamiento.estado(hoy) != Tratamiento.Estado.Finalizado && sinMasDias(f.tratamiento, hoy)
                    if (inicio != null || suspendido || f.tratamiento.conAlarma || sinMas) {
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            inicio?.let { Marca(it, Res.drawable.ico_calendario) }
                            if (sinMas) Marca(stringResource(Res.string.calendario_sin_mas), Res.drawable.ico_calendario)
                            if (suspendido) Marca(stringResource(Res.string.estado_suspendido), Res.drawable.ico_omitida)
                            if (f.tratamiento.conAlarma) Marca(stringResource(Res.string.marca_alarma), Res.drawable.ico_campana)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    }
}

/** Marca de estado: icono y texto sobre fondo suave (D-112, D-126). */
@Composable
private fun Marca(texto: String, icono: org.jetbrains.compose.resources.DrawableResource? = null) =
    Distintivo(texto, icono, MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)

// ---------- P07 Nuevo tratamiento ----------

/** P07 Nuevo tratamiento: un único formulario que sirve de revisión (D-056). */
@Composable
fun PantallaNuevoTratamiento(dependencias: Dependencias, alVolver: () -> Unit) = PantallaFormularioTratamiento(dependencias, null, alVolver)

/** P10 Modificar tratamiento: el mismo formulario; miembro, medicamento e inicio no se cambian (F009; D-056, D-064). */
@Composable
fun PantallaModificarTratamiento(dependencias: Dependencias, id: String, alVolver: () -> Unit) = PantallaFormularioTratamiento(dependencias, id, alVolver)

@Composable
private fun PantallaFormularioTratamiento(dependencias: Dependencias, id: String?, alVolver: () -> Unit) {
    val vm = viewModel {
        FormularioTratamientoViewModel(
            dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin,
            dependencias.reloj, dependencias.filtroMiembro.value, id, dependencias.gestionTomas,
        )
    }
    val e by vm.estado.collectAsStateWithLifecycle()
    val opciones by vm.opciones.collectAsStateWithLifecycle()
    val (miembros, medicamentos) = opciones
    LaunchedEffect(e.creado) {
        if (e.creado) {
            // Al crear o modificar un tratamiento se completan sus tomas de la ventana (F004, F009, D-111).
            dependencias.gestionTomas.actualizarVentana()
            alVolver()
        }
    }
    val editor = e.editor
    if (editor != null) {
        val unidad = medicamentos.firstOrNull { it.id == e.medicamentoId }?.datos?.unidad.orEmpty()
        EditorPautaPantalla(editor, unidad, vm)
        return
    }
    val medicamento = medicamentos.firstOrNull { it.id == e.medicamentoId }
    if (id != null && e.original == null) return
    Column(Modifier.fillMaxSize().imePadding()) {
        Cabecera(stringResource(if (e.edicion) Res.string.modificar_tratamiento else Res.string.nuevo_tratamiento), alVolver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (e.edicion) {
                val nombreMiembro = miembros.firstOrNull { it.id == e.miembroId }?.nombre?.texto.orEmpty()
                Text("$nombreMiembro · ${medicamento?.nombreVisible.orEmpty()}", style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.modificar_fijos, fechaLarga(e.inicio)), style = MaterialTheme.typography.bodySmall)
            } else {
                Etiqueta(Res.string.campo_miembro)
                Desplegable(miembros, e.miembroId, { it.nombre.texto }, { it.id }) { id -> vm.editar { it.copy(miembroId = id) } }
                Error(e.errores, ErrorValidacion.MiembroNoDisponible)
                Etiqueta(Res.string.campo_medicamento)
                Desplegable(medicamentos, e.medicamentoId, { it.nombreVisible }, { it.id }) { id -> vm.editar { it.copy(medicamentoId = id) } }
                Error(e.errores, ErrorValidacion.MedicamentoNoDisponible)
            }
            Etiqueta(Res.string.campo_pauta)
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::abrirEditor, modifier = Modifier.fillMaxWidth()) {
                Text(e.pauta?.let { resumenPauta(it, medicamento?.datos?.unidad.orEmpty()) } ?: stringResource(Res.string.pauta_sin_definir))
            }
            e.errores.filter { it in ERRORES_PAUTA }.forEach { Text(mensaje(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (e.pautaCambiada) {
                // Solo si cambia la pauta se pregunta desde cuándo se aplica (D-061).
                Etiqueta(Res.string.pauta_se_aplica)
                Opcion(e.desdeDia == null, stringResource(Res.string.desde_ahora)) { vm.editar { it.copy(desdeDia = null) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val manana = dependencias.gestionTratamientos.hoy().plus(kotlinx.datetime.DatePeriod(days = 1))
                    Opcion(e.desdeDia != null, stringResource(Res.string.desde_el_dia), Modifier.weight(1f)) { vm.editar { it.copy(desdeDia = it.desdeDia ?: manana) } }
                    SelectorFecha(e.desdeDia ?: manana, Modifier.weight(1f), containerColor = MaterialTheme.colorScheme.surface) { d -> vm.editar { it.copy(desdeDia = d) } }
                }
                Error(e.errores, ErrorValidacion.FechaCambioNoPosterior)
                Error(e.errores, ErrorValidacion.CambioYaProgramado)
            }
            if (!e.edicion) {
                Etiqueta(Res.string.campo_inicio)
                SelectorFecha(e.inicio, Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.surface) { d -> vm.editar { it.copy(inicio = d) } }
            }
            Etiqueta(Res.string.campo_fin)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorFecha(e.fin ?: maxOf(e.inicio, dependencias.gestionTratamientos.hoy()), Modifier.weight(1f), texto = e.fin?.let { fechaLarga(it) } ?: stringResource(Res.string.sin_fecha_fin), containerColor = MaterialTheme.colorScheme.surface) { d ->
                    vm.editar { it.copy(fin = d) }
                }
                if (e.fin != null) BotonContorno(containerColor = MaterialTheme.colorScheme.surface, onClick = { vm.editar { it.copy(fin = null) } }) { Text(stringResource(Res.string.quitar_fin)) }
            }
            Error(e.errores, ErrorValidacion.FinAnteriorAlInicio)
            Error(e.errores, ErrorValidacion.FinEnElPasado)
            // Toda la fila es el interruptor, con su texto (UX-29).
            Row(
                Modifier.fillMaxWidth().toggleable(value = e.conAlarma, role = Role.Switch, onValueChange = { v -> vm.editar { it.copy(conAlarma = v) } }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.campo_alarma))
                    Text(stringResource(Res.string.campo_alarma_ayuda), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = e.conAlarma, onCheckedChange = null)
            }
            OutlinedTextField(
                colors = camposSobreFondo(),
                value = e.motivo, onValueChange = { v -> vm.editar { it.copy(motivo = v) } },
                label = { Text(stringResource(Res.string.campo_motivo)) }, supportingText = { Text(stringResource(Res.string.campo_motivo_ayuda)) },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                colors = camposSobreFondo(),
                value = e.observaciones, onValueChange = { v -> vm.editar { it.copy(observaciones = v) } },
                label = { Text(stringResource(Res.string.campo_observaciones)) }, supportingText = { Text(stringResource(Res.string.campo_observaciones_ayuda)) },
                minLines = 2, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
        }
        e.errores.firstOrNull { it == ErrorValidacion.TratamientoFinalizado }?.let {
            Text(mensaje(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Button(shape = MaterialTheme.shapes.small, onClick = vm::guardar, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(if (e.edicion) Res.string.guardar_cambios else Res.string.guardar))
        }
    }
    e.atrasadas?.let { atrasadas ->
        // Ninguna opción va destacada: decide el usuario (D-033, BR-033a). Todas con contorno y «Cancelar» visible (D-173).
        val zona = dependencias.reloj.zona()
        val hoy = dependencias.gestionTratamientos.hoy()
        val lista = atrasadas.map { t ->
            val l = t.previsto.toLocalDateTime(zona)
            "${fechaDia(l.date, hoy)} ${hora(l.time)} · ${dosisVisible(t.dosis, t.unidad)}"
        }.joinToString("\n")
        val una = atrasadas.size == 1
        AlertDialog(
            onDismissRequest = vm::cancelarAtrasadas,
            title = { Text(stringResource(if (una) Res.string.atrasadas_titulo_una else Res.string.atrasadas_titulo_varias)) },
            text = {
                CuerpoDialogo {
                    Text(if (una) stringResource(Res.string.atrasadas_texto_una, lista) else stringResource(Res.string.atrasadas_texto_varias, atrasadas.size, lista))
                }
            },
            confirmButton = {
                OpcionesApiladas(
                    stringResource(Res.string.conservar) to { vm.resolverAtrasadas(omitir = false) },
                    stringResource(Res.string.omitir) to { vm.resolverAtrasadas(omitir = true) },
                    stringResource(Res.string.cancelar) to vm::cancelarAtrasadas,
                )
            },
        )
    }
    e.aviso?.let { existente ->
        val nombreMiembro = miembros.firstOrNull { it.id == existente.miembroId }?.nombre?.texto.orEmpty()
        AlertDialog(
            onDismissRequest = vm::cancelarAviso,
            title = { Text(stringResource(Res.string.mismo_med_titulo, nombreMiembro, medicamento?.nombreVisible.orEmpty())) },
            text = { Text(stringResource(Res.string.mismo_med_texto, fechaDia(existente.inicio))) },
            confirmButton = { Button(onClick = vm::crear) { Text(stringResource(Res.string.crear_igualmente)) } },
            dismissButton = { BotonContorno(onClick = vm::cancelarAviso) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
}

@Composable
internal fun Opcion(seleccionada: Boolean, texto: String, modifier: Modifier = Modifier, alElegir: () -> Unit) {
    Row(
        modifier.selectable(selected = seleccionada, onClick = alElegir, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = seleccionada, onClick = null)
        Text(texto, Modifier.padding(start = 8.dp))
    }
}

private val ERRORES_PAUTA = setOf(
    ErrorValidacion.SinHorarios, ErrorValidacion.DosisInvalida, ErrorValidacion.HorarioRepetido, ErrorValidacion.SinDias,
    ErrorValidacion.IntervaloNulo, ErrorValidacion.CicloFueraDeLimites, ErrorValidacion.PrimeraTomaAnteriorAlInicio,
    ErrorValidacion.CalendarioSinDiasFuturos, ErrorValidacion.CalendarioDemasiadoLejano,
)

@Composable
internal fun Etiqueta(texto: StringResource) {
    Text(stringResource(texto), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Error(errores: List<ErrorValidacion>, error: ErrorValidacion) {
    if (error in errores) Text(mensaje(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun <T> Desplegable(opciones: List<T>, seleccionado: String?, texto: (T) -> String, id: (T) -> String, alElegir: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = { abierto = true }, modifier = Modifier.fillMaxWidth()) {
            Text(opciones.firstOrNull { id(it) == seleccionado }?.let(texto) ?: stringResource(Res.string.elegir), modifier = Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { o ->
                DropdownMenuItem(text = { Text(texto(o)) }, onClick = {
                    abierto = false
                    alElegir(id(o))
                })
            }
        }
    }
}

// ---------- P08 Editor de pauta ----------

/** P08 Editor de pauta (F005): modalidad, explicación del efecto de un retraso (D-040) y su regla. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EditorPautaPantalla(ed: EditorPautaEstado, unidad: String, vm: FormularioTratamientoViewModel) {
    // «Atrás» del sistema cierra el editor y vuelve al formulario, sin perder lo escrito.
    // BackHandler está obsoleto en favor de la API de navigationevent; se mantiene hasta migrar la
    // navegación completa, porque el reemplazo exige otra librería y otro modelo de eventos.
    @Suppress("DEPRECATION")
    BackHandler(onBack = vm::cerrarEditor)
    Column(Modifier.fillMaxSize().imePadding()) {
        Cabecera(stringResource(Res.string.editor_titulo), vm::cerrarEditor)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Título con ayuda: ejemplos sencillos de cada tipo de pauta (D-142).
            var ayuda by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Etiqueta(Res.string.editor_modalidad)
                androidx.compose.material3.IconButton(onClick = { ayuda = true }) {
                    androidx.compose.material3.Icon(
                        org.jetbrains.compose.resources.painterResource(Res.drawable.ico_ayuda),
                        contentDescription = stringResource(Res.string.ayuda_pautas_cd), tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (ayuda) AyudaPautas { ayuda = false }
            // Una fila por modalidad con una breve explicación (D-150). La elegida lleva el botón marcado y
            // el título en negrita: no se distingue solo por el color (D-112).
            val modalidades = listOf(
                Triple(Modalidad.Diaria, Res.string.modalidad_diaria, Res.string.modalidad_diaria_desc),
                Triple(Modalidad.Semanal, Res.string.modalidad_semanal, Res.string.modalidad_semanal_desc),
                Triple(Modalidad.Intervalo, Res.string.modalidad_intervalo, Res.string.modalidad_intervalo_desc),
                Triple(Modalidad.Ciclo, Res.string.modalidad_ciclo, Res.string.modalidad_ciclo_desc),
                Triple(Modalidad.Calendario, Res.string.modalidad_calendario, Res.string.modalidad_calendario_desc),
            )
            es.botifam.ui.comun.ListaEnTarjeta(modalidades) { (m, titulo, desc) ->
                val elegida = ed.modalidad == m
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = elegida, onClick = { vm.editarPauta { it.copy(modalidad = m) } }, role = Role.RadioButton)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = elegida, onClick = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(
                            stringResource(titulo), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (elegida) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                        )
                        Text(stringResource(desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                stringResource(
                    when (ed.modalidad) {
                        Modalidad.Diaria -> Res.string.modalidad_diaria_ejemplo
                        Modalidad.Semanal -> Res.string.modalidad_semanal_ejemplo
                        Modalidad.Intervalo -> Res.string.modalidad_intervalo_ejemplo
                        Modalidad.Ciclo -> Res.string.modalidad_ciclo_ejemplo
                        Modalidad.Calendario -> Res.string.modalidad_calendario_ejemplo
                    },
                ),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(if (ed.modalidad == Modalidad.Intervalo) Res.string.explicacion_intervalo else Res.string.explicacion_rutina),
                style = MaterialTheme.typography.bodyMedium,
            )
            when (ed.modalidad) {
                Modalidad.Diaria -> Horarios(ed.horarios, unidad) { l -> vm.editarPauta { it.copy(horarios = l) } }
                Modalidad.Semanal -> {
                    Etiqueta(Res.string.editor_dias)
                    val letras = stringResource(Res.string.dias_semana_letra).split(',')
                    // Siete círculos del mismo ancho: caben siempre, también con letra grande.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            es.botifam.ui.comun.ChipDia(letras[d.ordinal], d in ed.dias, Modifier.weight(1f)) {
                                vm.editarPauta { it.copy(dias = if (d in it.dias) it.dias - d else it.dias + d) }
                            }
                        }
                    }
                    Horarios(ed.horarios, unidad) { l -> vm.editarPauta { it.copy(horarios = l) } }
                }
                Modalidad.Intervalo -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.editor_cada))
                        Numero(ed.horas, stringResource(Res.string.editor_horas)) { v -> vm.editarPauta { it.copy(horas = v) } }
                        Numero(ed.minutos, stringResource(Res.string.editor_minutos)) { v -> vm.editarPauta { it.copy(minutos = v) } }
                    }
                    Dosis(ed.dosisIntervalo, unidad) { v -> vm.editarPauta { it.copy(dosisIntervalo = v) } }
                    Etiqueta(Res.string.editor_primera_toma)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                        SelectorFecha(ed.primeraFecha, Modifier.weight(1f).heightIn(min = 56.dp), containerColor = MaterialTheme.colorScheme.surface) { d -> vm.editarPauta { it.copy(primeraFecha = d) } }
                        es.botifam.ui.comun.CampoHora(ed.primeraHora) { h -> vm.editarPauta { it.copy(primeraHora = h) } }
                    }
                    Text(stringResource(Res.string.editor_intervalo_ayuda), style = MaterialTheme.typography.bodySmall)
                }
                Modalidad.Ciclo -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.editor_ciclo_dura))
                        Numero(ed.cicloDias, stringResource(Res.string.editor_dias_unidad)) { v -> vm.editarPauta { it.copy(cicloDias = v) } }
                    }
                    Etiqueta(Res.string.editor_referencia)
                    SelectorFecha(ed.referencia, Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.surface) { d -> vm.editarPauta { it.copy(referencia = d) } }
                    val n = ed.cicloDias.toIntOrNull()?.coerceIn(1, 31) ?: 1
                    (1..n).forEach { dia ->
                        Text(stringResource(Res.string.editor_dia_n, dia), style = MaterialTheme.typography.titleSmall)
                        Horarios(ed.porDia[dia].orEmpty(), unidad, ayuda = false) { l -> vm.editarPauta { it.copy(porDia = it.porDia + (dia to l)) } }
                    }
                    Text(stringResource(Res.string.editor_dia_vacio), style = MaterialTheme.typography.bodySmall)
                }
                Modalidad.Calendario -> {
                    Etiqueta(Res.string.editor_calendario_dias)
                    es.botifam.ui.comun.CalendarioDias(ed.fechas, ed.hoy) { d ->
                        vm.editarPauta { it.copy(fechas = if (d in it.fechas) it.fechas - d else it.fechas + d) }
                    }
                    Text(stringResource(Res.string.editor_calendario_ayuda), style = MaterialTheme.typography.bodySmall)
                    resumenCalendario(ed.fechas, ed.hoy)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Etiqueta(Res.string.editor_calendario_horarios)
                    Horarios(ed.horarios, unidad) { l -> vm.editarPauta { it.copy(horarios = l) } }
                }
            }
        }
        // Los errores van junto al botón, fuera de la zona desplazable, para que siempre se vean.
        ed.errores.forEach {
            Text(mensaje(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }
        Button(shape = MaterialTheme.shapes.small, onClick = vm::aceptarPauta, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(stringResource(Res.string.aceptar)) }
    }
}

/** Ayuda de los tipos de pauta (D-142): qué hace cada uno, con un ejemplo, y cómo afectan los retrasos. */
@Composable
private fun AyudaPautas(alCerrar: () -> Unit) {
    // A pantalla completa (D-167).
    HojaCompleta(stringResource(Res.string.ayuda_pautas_titulo), alCerrar) {
        listOf(
            Res.string.modalidad_diaria to Res.string.ayuda_diaria,
            Res.string.modalidad_semanal to Res.string.ayuda_semanal,
            Res.string.modalidad_intervalo to Res.string.ayuda_intervalo,
            Res.string.modalidad_ciclo to Res.string.ayuda_ciclo,
            Res.string.modalidad_calendario to Res.string.ayuda_calendario,
        ).forEach { (nombre, texto) ->
            es.botifam.ui.comun.Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(nombre), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(texto), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(stringResource(Res.string.ayuda_retrasos), style = MaterialTheme.typography.bodyMedium)
        Button(shape = MaterialTheme.shapes.small, onClick = alCerrar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.ayuda_entendido))
        }
    }
}

/** Lista de horarios con su dosis; al añadir uno se propone la misma dosis (D-026). */
@Composable
private fun Horarios(filas: List<FilaHorario>, unidad: String, ayuda: Boolean = true, alCambiar: (List<FilaHorario>) -> Unit) {
    filas.forEachIndexed { i, f ->
        // Arriba: el campo de hora y el de dosis quedan alineados aunque la dosis lleve ayuda debajo.
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Primero la dosis y a su lado la hora (D-145).
            Dosis(f.dosis, unidad, Modifier.weight(1f)) { v -> alCambiar(filas.toMutableList().also { it[i] = f.copy(dosis = v) }) }
            es.botifam.ui.comun.CampoHora(f.hora) { h -> alCambiar(filas.toMutableList().also { it[i] = f.copy(hora = h) }) }
            // Icono con nombre para TalkBack: «Quitar horario» (D-174, UX-29).
            OutlinedIconButton(
                onClick = { alCambiar(filas.filterIndexed { j, _ -> j != i }) },
                modifier = Modifier.padding(top = 4.dp),
                // Con contorno y sobre el fondo: relleno opaco de superficie (D-214(3)).
                colors = androidx.compose.material3.IconButtonDefaults.outlinedIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Icono(Res.drawable.ico_omitida, MaterialTheme.colorScheme.onSurface, 18.dp, descripcion = stringResource(Res.string.quitar_horario))
            }
        }
    }
    BotonContorno(containerColor = MaterialTheme.colorScheme.surface, onClick = {
        val ultima = filas.lastOrNull()
        val hora = ultima?.hora?.let { LocalTime((it.hour + 6) % 24, it.minute) } ?: LocalTime(8, 0)
        alCambiar(filas + FilaHorario(hora, ultima?.dosis ?: "1"))
    }) { Text(stringResource(Res.string.editor_anadir_horario)) }
    if (ayuda) Text(stringResource(Res.string.editor_horario_ayuda), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Dosis(valor: String, unidad: String, modifier: Modifier = Modifier, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        colors = camposSobreFondo(),
        value = valor, onValueChange = alCambiar, label = { Text(stringResource(Res.string.editor_dosis)) },
        suffix = { Text(unidad) }, supportingText = { Text(stringResource(Res.string.editor_dosis_ayuda)) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = modifier,
    )
}

@Composable
private fun Numero(valor: String, sufijo: String, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        colors = camposSobreFondo(),
        value = valor, onValueChange = { alCambiar(it.filter(Char::isDigit).take(3)) }, suffix = { Text(sufijo) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp),
    )
}

// ---------- P09 Detalle ----------

/**
 * P09 Detalle de tratamiento con sus acciones (F004, F009); un finalizado se consulta, se ve su historial y
 * puede eliminarse (D-035, D-063, D-185, D-186). `alEliminado` se llama tras eliminar el tratamiento (D-188(2)).
 */
@Composable
fun PantallaDetalleTratamiento(
    dependencias: Dependencias,
    id: String,
    alVolver: () -> Unit,
    alModificar: (String) -> Unit,
    alVerHistorial: (String) -> Unit,
    alEliminado: () -> Unit,
) {
    val vm = viewModel {
        TratamientosViewModel(dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin, kotlinx.coroutines.flow.MutableStateFlow(null))
    }
    val e by vm.estado.collectAsStateWithLifecycle()
    // Si se puede eliminar, recalculado al cambiar sus tomas o los tratamientos (BR-027a, D-187).
    val eliminacion by remember(id) { dependencias.gestionTomas.observarEliminacion(id) }.collectAsStateWithLifecycle(null)
    var confirmarEliminar by remember { mutableStateOf(false) }
    // Antes de salir si el tratamiento deja de existir: al eliminarlo, la corrutina no se cancela antes de volver.
    val alcanceEliminar = rememberCoroutineScope()
    val f = (e.activos + e.finalizados).firstOrNull { it.tratamiento.id == id } ?: return
    val t = f.tratamiento
    val hoy = e.hoy ?: return
    val unidad = f.medicamento.datos.unidad
    val alcance = rememberCoroutineScope()
    var confirmarFin by remember { mutableStateOf(false) }
    var suspender by remember { mutableStateOf(false) }
    var reanudarIntervalo by remember { mutableStateOf(false) }
    val ahora = dependencias.reloj.ahora()
    val zona = dependencias.reloj.zona()
    val suspension = t.suspensionActual(ahora, zona)
    // Tras un cambio se completan las tomas de la ventana; los avisos se reconcilian solos (ADR-002, BR-092).
    fun hacer(accion: suspend () -> Unit) {
        alcance.launch {
            accion()
            dependencias.gestionTomas.actualizarVentana()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.tratamiento_titulo), alVolver)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icono(Res.drawable.ico_medicamento, MaterialTheme.colorScheme.primary, 24.dp) }
                }
                Column(Modifier.padding(start = 14.dp)) {
                    Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleLarge)
                    Text(f.miembro.nombre.texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val finalizado = t.estado(hoy) == Tratamiento.Estado.Finalizado
            val inicio = marcaInicio(t, hoy)
            if (finalizado || t.suspendidoEn(ahora, zona) || inicio != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (finalizado) Marca(stringResource(Res.string.estado_finalizado))
                    else if (t.suspendidoEn(ahora, zona)) Marca(stringResource(Res.string.estado_suspendido), Res.drawable.ico_omitida)
                    inicio?.let { Marca(it, Res.drawable.ico_calendario) }
                }
            }
            if (!finalizado && sinMasDias(t, hoy)) Marca(stringResource(Res.string.calendario_sin_mas), Res.drawable.ico_calendario)
            Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Dato(Res.string.detalle_pauta, detallePauta(t.pauta, unidad, hoy))
                    Dato(Res.string.detalle_periodo, periodoConAno(t, zona))
                    Dato(Res.string.detalle_alarma, stringResource(if (t.conAlarma) Res.string.si else Res.string.no))
                    t.motivo?.let { Dato(Res.string.detalle_motivo, it) }
                    t.observaciones?.let { Dato(Res.string.detalle_observaciones, it) }
                }
            }
            val verHistorial = @Composable {
                // Tras los datos y antes de «Modificar» (D-185, D-187); con contorno a todo el ancho (UX-26b).
                BotonContorno(shape = MaterialTheme.shapes.small, onClick = { alVerHistorial(t.id) }, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.ver_historial))
                }
            }
            if (t.estado(hoy) == Tratamiento.Estado.Finalizado) verHistorial()
            if (t.estado(hoy) != Tratamiento.Estado.Finalizado) {
                t.programada?.let { p ->
                    // Solo un cambio de pauta programado, que se puede cancelar (D-095, BR-033c).
                    val desde = p.desde.toLocalDateTime(dependencias.reloj.zona()).date
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(Res.string.programada_aviso, fechaDia(desde, hoy)))
                                Text(resumenPauta(p.pauta, unidad), style = MaterialTheme.typography.bodySmall)
                            }
                            // Dice qué anula (D-174); sin confirmación, como antes.
                            BotonContorno(onClick = { hacer { dependencias.gestionTratamientos.cancelarProgramada(t.id) } }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(stringResource(Res.string.cancelar_cambio_pauta))
                            }
                        }
                    }
                }
                suspension?.let { s ->
                    AvisoSuspension(
                        s, dependencias, hoy,
                        alReanudar = {
                            // Los intervalos piden la primera toma (D-031); el resto se reanuda al momento.
                            if (t.pautaEn(dependencias.reloj.ahora()) is Pauta.Intervalo) reanudarIntervalo = true
                            else hacer { dependencias.gestionTratamientos.reanudar(t.id) }
                        },
                        alCancelar = { hacer { dependencias.gestionTratamientos.cancelarSuspension(t.id) } },
                    )
                }
                verHistorial()
                Button(shape = MaterialTheme.shapes.small, onClick = { alModificar(t.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.accion_modificar)) }
                // Solo una suspensión vigente o programada (D-034, D-064).
                BotonContorno(shape = MaterialTheme.shapes.small, onClick = { suspender = true }, containerColor = MaterialTheme.colorScheme.surface, enabled = suspension == null, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (suspension == null) Res.string.accion_suspender else Res.string.accion_suspender_no_disponible))
                }
                BotonContorno(shape = MaterialTheme.shapes.small, onClick = { confirmarFin = true }, destructiva = true, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.accion_finalizar))
                }
            }
            // «Eliminar», separado del resto; deshabilitado con su explicación debajo (BR-027a, D-186, UX-19, UX-24).
            // El «a demanda» no llega a P09; sin estado aún, no se muestra.
            val estadoEliminar = eliminacion
            if (estadoEliminar != null && estadoEliminar != EliminacionTratamiento.ADemanda) {
                val puede = estadoEliminar is EliminacionTratamiento.Posible
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BotonContorno(
                        shape = MaterialTheme.shapes.small, onClick = { confirmarEliminar = true }, enabled = puede, destructiva = true,
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(Res.string.eliminar))
                    }
                    val porQue = when (estadoEliminar) {
                        EliminacionTratamiento.NoFinalizado -> Res.string.eliminar_trat_no_finalizado
                        EliminacionTratamiento.TomasSinResolver -> Res.string.eliminar_trat_sin_resolver
                        else -> null
                    }
                    porQue?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (suspender) HojaSuspender(f, dependencias) { suspender = false }
    if (reanudarIntervalo) DialogoReanudarIntervalo(f, dependencias) { reanudarIntervalo = false }
    if (confirmarFin) {
        AlertDialog(
            onDismissRequest = { confirmarFin = false },
            title = { Text(stringResource(Res.string.finalizar_titulo)) },
            text = { Text(stringResource(Res.string.finalizar_texto, f.medicamento.nombreVisible, f.miembro.nombre.texto)) },
            confirmButton = {
                BotonPeligro(stringResource(Res.string.accion_finalizar)) {
                    confirmarFin = false
                    hacer { dependencias.gestionTratamientos.finalizar(t.id) }
                }
            },
            dismissButton = { BotonContorno(onClick = { confirmarFin = false }) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
    val posible = eliminacion as? EliminacionTratamiento.Posible
    if (confirmarEliminar && posible != null) {
        // Definitivo: nombre completo, miembro, periodo con año y recuento de registros (D-186, D-188, UX-16, UX-33).
        val registros = pluralStringResource(Res.plurals.eliminar_trat_registros, posible.registros, posible.registros)
        AlertDialog(
            onDismissRequest = { confirmarEliminar = false },
            title = { Text(stringResource(Res.string.eliminar_trat_titulo)) },
            text = {
                CuerpoDialogo {
                    Text(stringResource(Res.string.eliminar_trat_texto, f.medicamento.nombreVisible, f.miembro.nombre.texto, periodoConAno(t, zona), registros))
                }
            },
            // «Cancelar | Eliminar tratamiento» en una fila si caben sin partir palabras; si no, apilados a todo
            // el ancho con el principal primero (D-180). Van en un único hueco para que no se solapen cuando el
            // principal ocupa dos líneas.
            confirmButton = {
                FilaBotones {
                    BotonContorno(onClick = { confirmarEliminar = false }) { Text(stringResource(Res.string.cancelar)) }
                    BotonPeligro(stringResource(Res.string.eliminar_trat_confirmar)) {
                        confirmarEliminar = false
                        // Si el estado cambió entretanto, no se elimina y P09 sigue con su estado actual.
                        alcanceEliminar.launch { if (dependencias.gestionTomas.eliminarTratamiento(t.id)) alEliminado() }
                    }
                }
            },
        )
    }
}

/** Pauta de calendario sin días marcados a partir de hoy: ya no genera tomas (D-148). */
private fun sinMasDias(t: Tratamiento, hoy: LocalDate): Boolean {
    val p = t.programada?.pauta ?: t.pauta
    return p is Pauta.Calendario && p.fechas.none { it >= hoy }
}

/** «5 días marcados · próximo: 3 dic · último: 7 dic», o el último si ya no quedan (D-148). */
@Composable
private fun resumenCalendario(fechas: Set<LocalDate>, hoy: LocalDate): String? {
    if (fechas.isEmpty()) return null
    val n = if (fechas.size == 1) stringResource(Res.string.calendario_marcados_uno) else stringResource(Res.string.calendario_marcados, fechas.size)
    val proximo = fechas.filter { it >= hoy }.minOrNull()
    val ultimo = fechas.max()
    return if (proximo == null) listOf(n, stringResource(Res.string.calendario_sin_mas), stringResource(Res.string.calendario_ultimo, fechaDia(ultimo, hoy))).joinToString(" · ")
    else listOf(n, stringResource(Res.string.calendario_proximo, fechaDia(proximo, hoy)), stringResource(Res.string.calendario_ultimo, fechaDia(ultimo, hoy))).joinToString(" · ")
}

@Composable
private fun Dato(etiqueta: StringResource, valor: String) {
    // Sin ancho fijo (UX-28): la etiqueta crece con la letra y el valor ocupa el resto.
    Row {
        Text(
            stringResource(etiqueta), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 110.dp).padding(end = 12.dp),
        )
        Text(valor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** Pauta completa, una línea por horario: «Horarios diarios\n08:00 · 1 comprimido». */
@Composable
private fun detallePauta(p: Pauta, unidad: String, hoy: LocalDate): String {
    fun lineas(h: List<Horario>) = h.sortedBy { it.hora }.joinToString("\n") { "${hora(it.hora)} · ${dosisVisible(it.dosis, unidad)}" }
    return when (p) {
        is Pauta.HorariosDiarios -> stringResource(Res.string.modalidad_diaria) + "\n" + lineas(p.horarios)
        is Pauta.DiasSemana -> resumenPauta(p, unidad) + "\n" + lineas(p.horarios)
        is Pauta.Intervalo -> resumenPauta(p, unidad)
        is Pauta.ADemanda -> stringResource(Res.string.no_pautada_marca)
        is Pauta.Calendario -> listOfNotNull(stringResource(Res.string.modalidad_calendario), lineas(p.horarios), resumenCalendario(p.fechas, hoy))
            .joinToString("\n")
        is Pauta.Ciclo -> {
            val partes = mutableListOf(resumenPauta(p, unidad))
            for ((d, h) in p.porDia.entries.sortedBy { it.key }) {
                val tomas = h.sortedBy { it.hora }.joinToString(", ") { "${hora(it.hora)} · ${dosisVisible(it.dosis, unidad)}" }.ifEmpty { "—" }
                partes += stringResource(Res.string.editor_dia_n, d) + ": " + tomas
            }
            partes.joinToString("\n")
        }
    }
}

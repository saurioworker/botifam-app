package es.botifam.ui.hoy

import es.botifam.ui.comun.camposSobreFondo
import es.botifam.ui.comun.dosisVisible
import es.botifam.ui.comun.nombreVisible
import es.botifam.ui.recursos.antetitulo_hoy
import es.botifam.ui.comun.Antetitulo
import es.botifam.ui.comun.ConBotonInferior
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.dominio.botiquin.AvisoBotiquin
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.BotonPeligro
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.ANCHO_CAMPO_HORA
import es.botifam.ui.comun.CuerpoDialogo
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.HojaCompleta
import es.botifam.ui.comun.ListaEnTarjeta
import es.botifam.ui.comun.OpcionesApiladas
import es.botifam.ui.comun.Distintivo
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.IconoConTexto
import es.botifam.ui.comun.Espaciado
import es.botifam.ui.comun.espaciado
import es.botifam.ui.comun.cabenJuntos
import es.botifam.ui.comun.tamanoIcono
import es.botifam.ui.comun.tamanoIconoSinPartir
import es.botifam.ui.comun.anchoPalabraMasLarga
import es.botifam.ui.comun.interlineaFinal
import es.botifam.ui.comun.desplazamientosPrimeraLinea
import es.botifam.ui.comun.sinSepararCantidades
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import es.botifam.ui.comun.IconoBoton
import es.botifam.ui.comun.LineaEstado
import es.botifam.ui.comun.colorEstadoToma
import es.botifam.ui.comun.iconoEstadoToma
import es.botifam.ui.comun.Segmentado
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.comun.SelectorFecha
import es.botifam.ui.comun.colorAtrasada
import es.botifam.ui.comun.SelectorHoraBoton
import es.botifam.ui.comun.fechaDia
import es.botifam.ui.comun.hora
import es.botifam.ui.comun.mensaje
import es.botifam.ui.permisos.Permiso
import es.botifam.ui.recursos.*
import es.botifam.ui.tratamientos.FiltroMiembros
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** P02 Hoy (F006): tomas del día de todos los miembros, vista previa de mañana y tomas sin resolver. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaHoy(dependencias: Dependencias, alCorregirInventario: (String) -> Unit) {
    val vm = viewModel {
        HoyViewModel(
            dependencias.gestionTomas, dependencias.gestionTratamientos, dependencias.gestionMiembros, dependencias.gestionBotiquin,
            dependencias.ajustesGrupo, dependencias.filtroMiembro,
        )
    }
    val e by vm.estado.collectAsStateWithLifecycle()
    val hoja by vm.hoja.collectAsStateWithLifecycle()
    val detalle by vm.detalle.collectAsStateWithLifecycle()
    val posponer by vm.posponer.collectAsStateWithLifecycle()
    val noPosponible by vm.noPosponible.collectAsStateWithLifecycle()
    val peticion by dependencias.peticionToma.collectAsStateWithLifecycle()
    LaunchedEffect(peticion, e.porId) {
        peticion?.let { p -> vm.atender(p) { dependencias.peticionToma.value = null } }
    }
    var pestana by remember { mutableIntStateOf(0) }
    var verSinResolver by remember { mutableStateOf(false) }
    var notificaciones by remember { mutableStateOf(true) }
    var exactas by remember { mutableStateOf(true) }
    var seUsaAlarma by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val p = dependencias.permisos.estado()
        notificaciones = p.notificaciones
        exactas = p.alarmasExactas
        onPauseOrDispose { }
    }
    // La alarma solo se echa en falta si se usaría (BR-098, D-114).
    LaunchedEffect(e.deHoy, e.deManana) { seUsaAlarma = dependencias.gestionAvisos.seUsaAlarma() }
    val hoy = e.hoy ?: return
    val dia = if (pestana == 0) hoy else hoy.plus(DatePeriod(days = 1))
    val filas = if (pestana == 0) e.deHoy else e.deManana
    // Hoy en dos secciones (D-124): las atrasadas piden atención; el resto sigue por hora (BR-076).
    val (atencion, proximas, registradas) = seccionesHoy(filas, esHoy = pestana == 0)
    val noPautada by vm.noPautada.collectAsStateWithLifecycle()
    // Con letra grande (escala ≥ 1,5) cede lo que no es dato ni acción de una toma (D-211, §4.1).
    val escalaLetra = LocalDensity.current.fontScale
    val disposicion = disposicionHoy(escalaLetra)
    val esp = espaciado(escalaLetra)
    Box(Modifier.fillMaxSize()) {
    // Toma no pautada (D-152): siempre visible en la pestaña Hoy, a todo el ancho y fija abajo (D-196(7)); con letra
    // grande, al final del contenido (D-211(3)).
    ConBotonInferior(
        if (pestana == 0) stringResource(Res.string.no_pautada_boton) else null, vm::abrirNoPautada, Modifier.fillMaxSize(),
        alFinal = disposicion.altaAlFinal,
    ) { botonAlFinal ->
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp)) {
        item {
            if (disposicion.soloFecha) {
                // Solo la fecha, que pasa a ser el encabezado de la pantalla (D-211(1), UX-29).
                Text(
                    fechaCompleta(dia), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp).semantics { heading() },
                )
            } else {
                Antetitulo(stringResource(Res.string.antetitulo_hoy), Modifier.padding(top = 12.dp))
                Text(stringResource(Res.string.nombre_app), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
                Text(fechaCompleta(dia), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            Segmentado(
                listOf(stringResource(Res.string.pestana_hoy) to null, stringResource(Res.string.pestana_manana) to null),
                pestana,
            ) { pestana = it }
            Spacer(Modifier.height(12.dp))
        }
        item { FiltroMiembros(e.miembros, e.filtro?.id, sangrado = 20.dp) { dependencias.filtroMiembro.value = it } }
        if (!notificaciones) item {
            AvisoPermiso(stringResource(Res.string.aviso_notificaciones)) { dependencias.permisos.abrirAjustes(Permiso.Notificaciones) }
        }
        if (seUsaAlarma && notificaciones && !exactas) item {
            AvisoPermiso(stringResource(Res.string.alarma_no_disponible_exactas)) { dependencias.permisos.abrirAjustes(Permiso.AlarmasExactas) }
        }
        if (seUsaAlarma && !notificaciones) item {
            Text(stringResource(Res.string.alarma_no_disponible_notificaciones), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        val pendientesAnteriores = e.sinResolver.sumOf { it.second.size }
        if (pestana == 0 && pendientesAnteriores > 0) item {
            Surface(
                onClick = { verSinResolver = true }, color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = esp.avisoSinResolverArriba),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = esp.avisoSinResolverVertical), verticalAlignment = Alignment.CenterVertically) {
                    // ⚠ de SV-3 centrado en la primera línea (§5.1); › fijo (D-212(3)). Con letra grande, solo la primera
                    // línea (D-211(2)).
                    val primera = MaterialTheme.typography.labelLarge
                    val titulo = if (pendientesAnteriores == 1) stringResource(Res.string.sin_resolver_una) else stringResource(Res.string.sin_resolver_varias, pendientesAnteriores)
                    val sub = if (!disposicion.avisoSoloPrimeraLinea) stringResource(Res.string.sin_resolver_sub) else null
                    // Las dos líneas van junto al icono; sus palabras se miden con el estilo de la primera, el mayor (D-213(7)).
                    IconoConTexto(
                        Res.drawable.ico_aviso, MaterialTheme.colorScheme.tertiary, 20.dp, esp.avisoSinResolverHueco, primera,
                        listOfNotNull(titulo, sub).joinToString(" "), Modifier.weight(1f),
                    ) { m ->
                        Column(m.weight(1f)) {
                            Text(titulo, style = primera, color = MaterialTheme.colorScheme.onTertiaryContainer)
                            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer) }
                        }
                    }
                    Icono(Res.drawable.ico_chevron, MaterialTheme.colorScheme.tertiary, 16.dp, Modifier.padding(start = esp.avisoSinResolverHueco))
                }
            }
        }
        if (pestana == 1) item {
            Text(stringResource(Res.string.vista_previa), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
        if (filas.isEmpty()) item {
            Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(if (pestana == 0) Res.string.sin_tomas_hoy else Res.string.sin_tomas_manana), style = MaterialTheme.typography.titleMedium)
                e.filtro?.let { Text(stringResource(Res.string.sin_tomas_de, it.nombre.texto), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (atencion.isNotEmpty()) {
            item {
                CabeceraSeccion(
                    stringResource(Res.string.seccion_atencion),
                    if (atencion.size == 1) stringResource(Res.string.n_tomas_una) else stringResource(Res.string.n_tomas, atencion.size),
                )
            }
            items(atencion, key = { it.toma.id }) { f ->
                TarjetaAtencion(
                    f, dependencias, alRevisar = { vm.abrir(f, true) }, alOmitir = { vm.abrir(f, false) }, alTocar = { vm.verDetalle(f) },
                    alPosponer = if (f.posponible) ({ vm.abrirPosponer(f.toma.id) }) else null, esp = esp,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        // Lo que está por llegar y, aparte, lo que ya ha ocurrido (D-139); mañana es una sola lista.
        if (proximas.isNotEmpty()) {
            item {
                CabeceraSeccion(
                    stringResource(if (pestana == 0) Res.string.seccion_proximas else Res.string.seccion_manana),
                    dato = if (pestana == 0) (if (proximas.size == 1) stringResource(Res.string.n_tomas_una) else stringResource(Res.string.n_tomas, proximas.size)) else null,
                )
            }
            // Las de mañana también abren su detalle, para poder eliminarlas (D-151).
            item { ListaTomas(proximas, dependencias, alTocar = vm::verDetalle) }
        }
        if (registradas.isNotEmpty()) {
            item { CabeceraSeccion(stringResource(Res.string.seccion_registradas), subtitulo = resumen(registradas)) }
            item { ListaTomas(registradas, dependencias, alTocar = vm::verDetalle) }
        }
        // Con letra grande, «+ Toma no pautada» va al final del contenido, con el mismo aspecto (D-211(3)).
        botonAlFinal?.let { boton -> item(key = "alta_no_pautada") { boton() } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    }
    // P03 a pantalla completa (D-167).
    if (verSinResolver) {
        HojaCompleta(stringResource(Res.string.sin_resolver_titulo), alCerrar = { verSinResolver = false }) {
            Text(stringResource(Res.string.sin_resolver_texto), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            e.sinResolver.forEach { (d, l) ->
                Text(tituloFecha(d), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                ListaEnTarjeta(l) { f ->
                    FilaToma(
                        f, dependencias,
                        alRegistrar = { verSinResolver = false; vm.abrir(f, true) },
                        alOmitir = { verSinResolver = false; vm.abrir(f, false) },
                    )
                }
            }
        }
    }
    }
    hoja?.let { HojaRegistro(it, vm, dependencias, alCorregirInventario) }
    detalle?.let { DetalleToma(it, vm, dependencias) }
    noPautada?.let { HojaNoPautada(it, e, vm, dependencias, alCorregirInventario) }
    posponer?.let { HojaPosponer(it, e.zona ?: dependencias.reloj.zona(), vm, dependencias) }
    // Desde la notificación o al confirmar, si la toma ya no se puede posponer (D-161).
    if (noPosponible) {
        AlertDialog(
            onDismissRequest = vm::cerrarNoPosponible,
            text = { Text(stringResource(Res.string.posponer_no_se_puede)) },
            confirmButton = { Button(onClick = vm::cerrarNoPosponible) { Text(stringResource(Res.string.aceptar)) } },
        )
    }
}

/**
 * Hoja de posponer de Hoy (F007, D-160, D-176): la común de `Posponer.kt`. Recibe la zona del estado de Hoy para
 * dibujarse de nuevo al cambiar de zona aunque la hoja no cambie (D-238(1)).
 */
@Composable
private fun HojaPosponer(h: HoyViewModel.HojaPosponer, zona: TimeZone, vm: HoyViewModel, dependencias: Dependencias) {
    val f = h.fila
    HojaPosponerToma(
        medicamento = f.medicamento.nombreVisible,
        miembroYDosis = "${f.miembro.nombre.texto} · ${dosisVisible(f.toma.dosis, f.toma.unidad)}",
        toma = f.toma,
        elegida = h.elegida,
        error = h.error,
        zona = zona,
        hoy = dependencias.gestionTomas.hoy(),
        ahora = dependencias.reloj.ahora(),
        alElegirHora = vm::elegirHora,
        alConfirmar = vm::confirmarPosponer,
        alCerrar = vm::cerrarPosponer,
    )
}

/** Toma no pautada (D-152): quién, qué, cuánto y a qué hora de hoy; se registra realizada y descuenta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaNoPautada(
    n: HoyViewModel.NoPautada,
    e: HoyViewModel.Estado,
    vm: HoyViewModel,
    dependencias: Dependencias,
    alCorregirInventario: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val medicamento = e.medicamentos.firstOrNull { it.id == n.medicamentoId }
    val unidad = medicamento?.datos?.unidad.orEmpty()
    HojaCompleta(stringResource(Res.string.no_pautada_titulo), alCerrar = vm::cerrarNoPautada) {
        Text(stringResource(Res.string.no_pautada_explicacion), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Text(stringResource(Res.string.no_pautada_quien), style = MaterialTheme.typography.titleSmall)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            e.miembros.forEach { m ->
                es.botifam.ui.comun.Chip(m.nombre.texto, m.id == n.miembroId) { vm.editarNoPautada { it.copy(miembroId = m.id) } }
            }
        }
        Text(stringResource(Res.string.no_pautada_medicamento), style = MaterialTheme.typography.titleSmall)
        if (e.medicamentos.isEmpty()) {
            Text(stringResource(Res.string.no_pautada_sin_medicamentos), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        } else {
            var abierto by remember { mutableStateOf(false) }
            Box {
                BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = { abierto = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(medicamento?.nombreVisible ?: stringResource(Res.string.elegir), modifier = Modifier.weight(1f))
                    Text("▾", modifier = Modifier.clearAndSetSemantics {})
                }
                androidx.compose.material3.DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                    e.medicamentos.forEach { m ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(m.nombreVisible) }, onClick = {
                            abierto = false
                            vm.editarNoPautada { it.copy(medicamentoId = m.id) }
                        })
                    }
                }
            }
        }
        // Dosis y hora juntas si caben con la letra actual; si no, la hora pasa debajo, a todo el ancho.
        val medidor = rememberTextMeasurer()
        val cuerpo = MaterialTheme.typography.bodyLarge
        val etiquetaDosis = stringResource(Res.string.editor_dosis)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val densidad = LocalDensity.current
            fun ancho(texto: String) = with(densidad) { medidor.measure(texto, cuerpo, maxLines = 1).size.width.toDp() }
            val horaCabe = ancho("00:00") + 32.dp <= ANCHO_CAMPO_HORA
            val dosisCabe = maxWidth - ANCHO_CAMPO_HORA - 8.dp >= maxOf(ancho(etiquetaDosis), ancho("2,5") + ancho(unidad)) + 48.dp
            val campoDosis = @Composable { m: Modifier ->
                OutlinedTextField(
                    colors = camposSobreFondo(),
                    value = n.dosis, onValueChange = { v -> vm.editarNoPautada { it.copy(dosis = v) } },
                    label = { Text(etiquetaDosis) }, suffix = { Text(unidad) },
                    supportingText = { Text(stringResource(Res.string.editor_dosis_ayuda)) },
                    singleLine = true, shape = MaterialTheme.shapes.small, modifier = m,
                )
            }
            if (horaCabe && dosisCabe) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    campoDosis(Modifier.weight(1f))
                    es.botifam.ui.comun.CampoHora(n.hora) { h -> vm.editarNoPautada { it.copy(hora = h) } }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    campoDosis(Modifier.fillMaxWidth())
                    es.botifam.ui.comun.CampoHora(n.hora, Modifier.fillMaxWidth()) { h -> vm.editarNoPautada { it.copy(hora = h) } }
                }
            }
        }
        FilaCasilla(n.indicar, stringResource(Res.string.indicar_quedan)) { v -> vm.editarNoPautada { it.copy(indicar = v) } }
        if (n.indicar) {
            OutlinedTextField(
                colors = camposSobreFondo(),
                value = n.quedan, onValueChange = { v -> vm.editarNoPautada { it.copy(quedan = v) } },
                suffix = { Text(unidad) }, supportingText = { Text(stringResource(Res.string.quedan_prevalece)) },
                singleLine = true, shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
        }
        CampoApunte(n.apunte) { v -> vm.editarNoPautada { it.copy(apunte = v) } }
        n.error?.let { err ->
            Text(mensajeHoja(err, if (err == ErrorValidacion.HoraRealFutura) dependencias.reloj.ahora() else null, dependencias), color = c.error)
        }
        FilaBotones {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::cerrarNoPautada) {
                Text(stringResource(Res.string.cancelar))
            }
            Button(shape = MaterialTheme.shapes.small, onClick = { vm.confirmarNoPautada() }) {
                // Confirma y deja la toma realizada: ✓ delante (D-209(7), §6.3).
                Row(verticalAlignment = Alignment.Top) {
                    IconoBoton(Res.drawable.ico_realizada, stringResource(Res.string.no_pautada_registrar))
                    Text(stringResource(Res.string.no_pautada_registrar))
                }
            }
        }
    }
    n.confirmarInsuficiente?.let { disponibles ->
        AlertDialog(
            onDismissRequest = { vm.editarNoPautada { it } },
            title = { Text(stringResource(Res.string.sin_existencias_titulo)) },
            text = { Text(stringResource(Res.string.sin_existencias_texto, dosisVisible(disponibles, unidad), medicamento?.nombreVisible.orEmpty())) },
            confirmButton = { Button(onClick = { vm.confirmarNoPautada(aunqueFalten = true) }) { Text(stringResource(Res.string.confirmar)) } },
            dismissButton = {
                BotonContorno(onClick = {
                    vm.cerrarNoPautada()
                    medicamento?.let { alCorregirInventario(it.id) }
                }) { Text(stringResource(Res.string.corregir_inventario)) }
            },
        )
    }
}


/** «Sábado, 14 de noviembre». */
@Composable
private fun fechaCompleta(d: LocalDate): String {
    val dias = stringResource(Res.string.dias_semana_largo).split(',')
    val meses = stringResource(Res.string.mes_largo).split(',')
    // Cada idioma ordena la fecha a su manera; el mes ya lleva su preposición («de noviembre», «d’octubre»).
    return stringResource(Res.string.fecha_completa, dias[d.dayOfWeek.ordinal], d.day, meses[d.month.ordinal])
}

/** «2 realizadas · 1 omitida · 3 pendientes». */
@Composable
private fun resumen(filas: List<HoyViewModel.Fila>): String {
    val (r, o, p) = resumenDia(filas)
    return listOfNotNull(
        r.takeIf { it > 0 }?.let { if (it == 1) stringResource(Res.string.resumen_realizada) else stringResource(Res.string.resumen_realizadas, it) },
        o.takeIf { it > 0 }?.let { if (it == 1) stringResource(Res.string.resumen_omitida) else stringResource(Res.string.resumen_omitidas, it) },
        p.takeIf { it > 0 }?.let { if (it == 1) stringResource(Res.string.resumen_pendiente) else stringResource(Res.string.resumen_pendientes, it) },
    ).joinToString(" · ")
}

/**
 * Aviso de un permiso que falta (UX-23, D-200): icono de aviso, texto y «Activar». «Activar» va a la derecha del
 * texto salvo que alguna palabra no quepa entera en el ancho que le queda al texto; entonces pasa a su propia fila,
 * debajo y alineado a la derecha, y el texto ocupa todo el ancho junto al icono (D-200(2)).
 */
@Composable
private fun AvisoPermiso(texto: String, alActivar: () -> Unit) {
    val estilo = MaterialTheme.typography.bodySmall
    val medidor = rememberTextMeasurer()
    // ⚠ de SV-3 centrado en la primera línea del texto (§5.1): si el icono es más alto que la línea, baja el texto.
    val densidad = LocalDensity.current
    val sv3 = tamanoIcono(20.dp, estilo)
    val palabra = anchoPalabraMasLarga(texto, estilo)
    val letra = with(densidad) { estilo.fontSize.toDp().value }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // El icono conserva sus 20 dp si con el de SV-3 una palabra no cabe en el ancho tras el relleno de 14 dp, sin
            // contar «Activar», que baja si hace falta (D-213(7), D-200(2)). Con ese tamaño se decide luego dónde va «Activar».
            val tamano = tamanoIconoSinPartir(20f, sv3.value, 12f, palabra.value, (maxWidth - 14.dp).value).dp
            val bajaTexto = desplazamientosPrimeraLinea(interlineaFinal(letra, estilo), tamano.value).second.dp
            Layout(
                content = {
                    // Decorativo: TalkBack lee solo el texto (UX-29).
                    Icono(Res.drawable.ico_aviso, MaterialTheme.colorScheme.onSecondaryContainer, 20.dp, Modifier.padding(end = 12.dp), estiloTexto = estilo, tamanoFinal = tamano)
                    Text(texto, style = estilo)
                    BotonContorno(onClick = alActivar, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(Res.string.activar)) }
                },
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp),
            ) { (icono, textoM, boton), c ->
                val ancho = c.maxWidth
                val pIcono = icono.measure(Constraints())
                val anchoBoton = boton.maxIntrinsicWidth(Constraints.Infinity)
                // Cada palabra sin el espacio que la sigue (la medida intrínseca mínima del texto lo incluye).
                val palabraMasLarga = texto.split(' ').filter { it.isNotEmpty() }.maxOfOrNull { medidor.measure(it, estilo).size.width } ?: 0
                val apilar = activarEnSuFila(ancho, pIcono.width, palabraMasLarga, anchoBoton)
                val dTexto = bajaTexto.roundToPx()
                if (!apilar) {
                    val pBoton = boton.measure(Constraints(maxWidth = anchoBoton))
                    val pTexto = textoM.measure(Constraints.fixedWidth((ancho - pIcono.width - pBoton.width).coerceAtLeast(0)))
                    // El icono y el texto, alineados en su primera línea, van centrados como pareja (con letra normal, como antes).
                    val altoPareja = maxOf(pIcono.height, dTexto + pTexto.height)
                    val alto = maxOf(altoPareja, pBoton.height)
                    val yPareja = (alto - altoPareja) / 2
                    layout(ancho, alto) {
                        pIcono.placeRelative(0, yPareja)
                        pTexto.placeRelative(pIcono.width, yPareja + dTexto)
                        pBoton.placeRelative(ancho - pBoton.width, (alto - pBoton.height) / 2)
                    }
                } else {
                    val arriba = 12.dp.roundToPx()
                    val derecha = 14.dp.roundToPx()
                    val pTexto = textoM.measure(Constraints.fixedWidth((ancho - pIcono.width - derecha).coerceAtLeast(0)))
                    val pBoton = boton.measure(Constraints(maxWidth = ancho))
                    val altoFila = maxOf(pIcono.height, dTexto + pTexto.height)
                    val alto = arriba + altoFila + pBoton.height
                    layout(ancho, alto) {
                        pIcono.placeRelative(0, arriba)
                        pTexto.placeRelative(pIcono.width, arriba + dTexto)
                        pBoton.placeRelative(ancho - pBoton.width, arriba + altoFila)
                    }
                }
            }
        }
    }
}

/**
 * Si «Activar» debe pasar a su propia fila en un aviso de permisos (D-200(2)): sí cuando, con el icono y el
 * botón en la misma fila, la palabra más larga del texto no cabe entera en el ancho que queda. Medidas en píxeles.
 */
internal fun activarEnSuFila(anchoTotal: Int, anchoIcono: Int, palabraMasLarga: Int, anchoBoton: Int): Boolean =
    palabraMasLarga > anchoTotal - anchoIcono - anchoBoton

/** Campo del apunte opcional de una toma (D-128), con su ejemplo y el contador de caracteres. */
@Composable
private fun CampoApunte(valor: String, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        colors = camposSobreFondo(),
        value = valor, onValueChange = alCambiar,
        label = { Text(stringResource(Res.string.apunte_campo)) },
        supportingText = {
            Row {
                Text(stringResource(Res.string.apunte_ayuda), modifier = Modifier.weight(1f))
                Text("${valor.trim().length}/${es.botifam.dominio.tomas.Toma.APUNTE_MAX}")
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
        maxLines = 3, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
    )
}

/** Indicador del apunte en las filas de Hoy: una línea con su comienzo (D-128). */
@Composable
private fun LineaApunte(apunte: String?) {
    if (apunte == null) return
    Text(
        stringResource(Res.string.apunte_linea, apunte), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

/** Tomas en filas compactas dentro de una tarjeta. */
@Composable
private fun ListaTomas(filas: List<HoyViewModel.Fila>, dependencias: Dependencias, alTocar: ((HoyViewModel.Fila) -> Unit)?) {
    Tarjeta {
        Column {
            filas.forEachIndexed { i, f ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FilaCompacta(f, dependencias, alTocar = alTocar?.let { { it(f) } })
            }
        }
    }
}

/** Toma atrasada (D-124): hora destacada con «Atrasada», medicamento, avisos del botiquín y acciones. */
@Composable
private fun TarjetaAtencion(
    f: HoyViewModel.Fila,
    dependencias: Dependencias,
    alRevisar: () -> Unit,
    alOmitir: () -> Unit,
    alTocar: () -> Unit,
    alPosponer: (() -> Unit)? = null,
    esp: Espaciado = espaciado(1f),
) {
    val c = MaterialTheme.colorScheme
    val t = f.toma
    // Al tocar la tarjeta se abre su detalle, con «Eliminar toma» (D-151). Con letra grande, el espacio vertical cede (§4.1).
    Tarjeta(alPulsar = alTocar) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = esp.atencionVertical),
            verticalArrangement = Arrangement.spacedBy(esp.atencionEntreBloques),
        ) {
            // Orden de UX-04: hora y estado; medicamento; «miembro · dosis»; avisos; apunte.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(hora(t.previsto.toLocalDateTime(dependencias.reloj.zona()).time), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Distintivo(stringResource(Res.string.atrasada), Res.drawable.ico_reloj, c.error, c.errorContainer)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = c.primaryContainer, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icono(Res.drawable.ico_medicamento, c.primary, 22.dp) }
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleMedium)
                    Text("${f.miembro.nombre.texto} · ${dosisVisible(t.dosis, t.unidad)}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
            if (f.avisos.isNotEmpty()) {
                Surface(color = c.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val estiloAviso = MaterialTheme.typography.labelLarge
                        val textoAvisos = f.avisos.map { textoAviso(it) }.joinToString(" · ")
                        IconoConTexto(Res.drawable.ico_aviso, c.tertiary, 16.dp, 8.dp, estiloAviso, textoAvisos) { m ->
                            Text(textoAvisos, style = estiloAviso, color = c.onTertiaryContainer, modifier = m)
                        }
                        if (f.avisos.any { it is AvisoBotiquin.Caducado }) {
                            Text(stringResource(Res.string.revisa_envase), style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer)
                        }
                    }
                }
            }
            LineaApunte(t.apunte)
            // «Registrar» | «Omitir» en una fila si caben sin partir el verbo; si no, uno por fila; debajo,
            // «Posponer» a todo el ancho (D-160, UX-32, #17).
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilaBotones(indicePrincipal = 0) {
                    Button(shape = MaterialTheme.shapes.small, onClick = alRevisar, modifier = Modifier.heightIn(min = 48.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(stringResource(Res.string.registrar), Modifier.weight(1f, fill = false))
                            IconoBoton(Res.drawable.ico_flecha, stringResource(Res.string.registrar), detras = true)
                        }
                    }
                    BotonContorno(shape = MaterialTheme.shapes.small, onClick = alOmitir, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.omitir)) }
                }
                if (alPosponer != null) {
                    BotonContorno(shape = MaterialTheme.shapes.small, onClick = alPosponer, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.posponer)) }
                }
            }
        }
    }
}

/**
 * Fila compacta del resto del día: hora con su estado (icono y texto), medicamento, miembro y dosis. En el
 * historial, una realizada empieza por su hora real y muestra la prevista como dato secundario, con su
 * fecha si es de otro día (D-155).
 */
@Composable
internal fun FilaCompacta(f: HoyViewModel.Fila, dependencias: Dependencias, alTocar: (() -> Unit)?, conAvisos: Boolean = true, enHistorial: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val zona = dependencias.reloj.zona()
    val t = f.toma
    val real = t.horaReal?.takeIf { enHistorial && t.estado == EstadoToma.Realizada }?.toLocalDateTime(zona)
    val base = Modifier.fillMaxWidth()
    Row((if (alTocar != null) base.clickable(onClick = alTocar) else base).padding(16.dp), verticalAlignment = Alignment.Top) {
        // Sin ancho fijo para la hora (UX-28): crece con la letra grande.
        Text(
            hora((real ?: t.previsto.toLocalDateTime(zona)).time), style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.widthIn(min = 52.dp).padding(end = 8.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleSmall)
            Text("${f.miembro.nombre.texto} · ${dosisVisible(t.dosis, t.unidad)}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            // El estado con su icono en la misma línea (D-196(4)), antes del distintivo «No pautada» (UX-04).
            when (t.estado) {
                EstadoToma.Realizada -> if (real != null) {
                    val prevista = t.previsto.toLocalDateTime(zona)
                    val cuando = if (prevista.date == real.date) hora(prevista.time) else "${fechaDia(prevista.date)}, ${hora(prevista.time)}"
                    val realizada = stringResource(Res.string.realizada)
                    val textoPrevista = stringResource(Res.string.prevista_el, cuando)
                    val linea = "$realizada · $textoPrevista"
                    // «Realizada · prevista HH:mm» en una línea si cabe; si no, «prevista HH:mm» en la siguiente, sin «·» (D-213(4)).
                    val estilo = MaterialTheme.typography.labelLarge
                    val icono = tamanoIcono(16.dp, estilo)
                    val medidor = rememberTextMeasurer()
                    val densidad = LocalDensity.current
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val anchoLinea = remember(linea, estilo, densidad) {
                            with(densidad) { medidor.measure(linea, estilo, maxLines = 1, softWrap = false).size.width.toDp() }
                        }
                        if (cabenJuntos(listOf((icono + 6.dp + anchoLinea).value), 0f, maxWidth.value)) {
                            LineaEstado(iconoEstadoToma(t.estado), linea, colorEstadoToma(c, t.estado))
                        } else {
                            Column {
                                LineaEstado(iconoEstadoToma(t.estado), realizada, colorEstadoToma(c, t.estado))
                                Text(textoPrevista, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    LineaEstado(iconoEstadoToma(t.estado), stringResource(Res.string.realizada_hora, hora(t.horaReal!!.toLocalDateTime(zona).time)), colorEstadoToma(c, t.estado))
                }
                EstadoToma.Omitida -> LineaEstado(iconoEstadoToma(t.estado), stringResource(Res.string.omitida_corto), colorEstadoToma(c, t.estado))
                // En neutro, con el reloj: el ámbar queda para los avisos (SV-4, #46).
                EstadoToma.Pendiente -> LineaEstado(iconoEstadoToma(t.estado), stringResource(Res.string.estado_pendiente), colorEstadoToma(c, t.estado))
            }
            // Una toma no pautada lleva su distintivo con icono y texto (D-152, D-112).
            if (f.tratamiento.aDemanda) Distintivo(stringResource(Res.string.no_pautada_marca), Res.drawable.ico_medicamento, c.onSecondaryContainer, c.secondaryContainer)
            // Avisos antes del apunte (UX-04).
            if (conAvisos && f.avisos.isNotEmpty()) AvisosFila(f.avisos)
            LineaApunte(t.apunte)
        }
        if (alTocar != null) Icono(Res.drawable.ico_chevron, c.onSurfaceVariant, 14.dp, Modifier.padding(top = 4.dp))
    }
}

/** «Domingo 1 nov». */
@Composable
internal fun tituloFecha(d: LocalDate): String {
    val dias = stringResource(Res.string.dias_semana_largo).split(',')
    return "${dias[d.dayOfWeek.ordinal]} ${fechaDia(d)}"
}

/**
 * Una toma sin resolver de P03, en el orden de UX-04: hora, medicamento, «miembro · dosis», estado
 * «Pendiente» (D-175), avisos del medicamento (BR-077) y, debajo, «Registrar» y «Omitir» (D-166).
 */
@Composable
private fun FilaToma(f: HoyViewModel.Fila, dependencias: Dependencias, alRegistrar: () -> Unit, alOmitir: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = f.toma
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                hora(t.previsto.toLocalDateTime(dependencias.reloj.zona()).time), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.widthIn(min = 52.dp).padding(end = 8.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(f.medicamento.nombreVisible, style = MaterialTheme.typography.titleSmall)
                Text("${f.miembro.nombre.texto} · ${dosisVisible(t.dosis, t.unidad)}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                LineaEstado(iconoEstadoToma(EstadoToma.Pendiente), stringResource(Res.string.estado_pendiente), colorEstadoToma(c, EstadoToma.Pendiente))
                if (f.avisos.isNotEmpty()) AvisosFila(f.avisos)
            }
        }
        // «Registrar» | «Omitir» en una fila si caben enteros; si no, uno por fila con «Registrar» primero, como en P02
        // y P05 (D-209(7), D-180, UX-32).
        FilaBotones(indicePrincipal = 0) {
            Button(shape = MaterialTheme.shapes.small, onClick = alRegistrar, modifier = Modifier.heightIn(min = 48.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(stringResource(Res.string.registrar), Modifier.weight(1f, fill = false))
                    IconoBoton(Res.drawable.ico_flecha, stringResource(Res.string.registrar), detras = true)
                }
            }
            BotonContorno(shape = MaterialTheme.shapes.small, onClick = alOmitir, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.omitir)) }
        }
    }
}

@Composable
private fun textoAviso(a: AvisoBotiquin): String = stringResource(
    when (a) {
        is AvisoBotiquin.StockBajo -> Res.string.marca_stock_bajo
        is AvisoBotiquin.CaducaPronto -> Res.string.marca_caduca_pronto
        is AvisoBotiquin.Caducado -> Res.string.marca_caducado
    },
)

/** P04 Registrar u omitir una toma (F007, D-052, D-053). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaRegistro(h: HoyViewModel.Hoja, vm: HoyViewModel, dependencias: Dependencias, alCorregirInventario: (String) -> Unit) {
    val zona = dependencias.reloj.zona()
    val t = h.fila.toma
    val prevista = t.previsto.toLocalDateTime(zona)
    val c = MaterialTheme.colorScheme
    HojaCompleta(stringResource(if (h.realizar) Res.string.registrar_titulo else Res.string.omitir_titulo), alCerrar = vm::cerrar) {
        // «prevista hoy, HH:mm»; fuera de hoy, con la fecha (D-175, UX-07).
        CabeceraToma(h.fila, stringResource(Res.string.prevista_el, cuando(t.previsto, dependencias)))
        if (h.realizar) {
            Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.hora_real), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        // Las tomas de días anteriores necesitan también la fecha.
                        if (prevista.date != dependencias.gestionTomas.hoy()) SelectorFecha(h.fecha) { d -> vm.editar { it.copy(fecha = d) } }
                        SelectorHoraBoton(h.hora) { x -> vm.editar { it.copy(hora = x) } }
                    }
                    Text(stringResource(Res.string.hora_real_ayuda), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(Res.string.existencias), style = MaterialTheme.typography.titleSmall)
                    h.plan?.let { p ->
                        if (!h.indicar) Text(stringResource(Res.string.quedaran, dosisVisible(p.quedan, t.unidad)), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    }
                    FilaCasilla(h.indicar, stringResource(Res.string.indicar_quedan)) { v ->
                        vm.editar { it.copy(indicar = v, quedan = if (v) h.plan?.quedan?.texto().orEmpty() else "") }
                    }
                    if (h.indicar) {
                        OutlinedTextField(
                            value = h.quedan, onValueChange = { v -> vm.editar { it.copy(quedan = v) } },
                            suffix = { Text(t.unidad) }, supportingText = { Text(stringResource(Res.string.quedan_prevalece)) },
                            singleLine = true, shape = MaterialTheme.shapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            Text(stringResource(Res.string.omitir_texto), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
        CampoApunte(h.apunte) { v -> vm.editar { it.copy(apunte = v) } }
        h.error?.let { Text(mensajeHoja(it, h.limiteHora, dependencias), color = c.error) }
        FilaBotones {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::cerrar) {
                Text(stringResource(Res.string.cancelar))
            }
            Button(shape = MaterialTheme.shapes.small, onClick = { vm.confirmar() }) {
                // El icono del estado en que deja la toma (SV-2, SV-9).
                Row(verticalAlignment = Alignment.Top) {
                    IconoBoton(
                        if (h.realizar) Res.drawable.ico_realizada else Res.drawable.ico_omitida,
                        stringResource(if (h.realizar) Res.string.realizada else Res.string.omitida_corto),
                    )
                    Text(stringResource(if (h.realizar) Res.string.realizada else Res.string.omitida_corto))
                }
            }
        }
        // Al omitir se puede finalizar también el tratamiento, si aún no lo está (D-141).
        if (!h.realizar && h.fila.tratamiento.finalizadoEn == null) {
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::pedirOmitirYFinalizar, destructiva = true, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.omitir_y_finalizar))
            }
        }
    }
    if (h.confirmarFinalizar) {
        AlertDialog(
            onDismissRequest = vm::cancelarFinalizar,
            title = { Text(stringResource(Res.string.finalizar_titulo)) },
            text = { Text(stringResource(Res.string.finalizar_texto, h.fila.medicamento.nombreVisible, h.fila.miembro.nombre.texto)) },
            confirmButton = { BotonPeligro(stringResource(Res.string.accion_finalizar), vm::omitirYFinalizar) },
            dismissButton = { BotonContorno(onClick = vm::cancelarFinalizar) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
    if (h.confirmarInsuficiente) {
        val disponibles = h.plan?.let { p -> dosisVisible(Cantidad(p.consumos.sumOf { it.second.milesimas }), t.unidad) }.orEmpty()
        AlertDialog(
            onDismissRequest = { vm.editar { it } },
            title = { Text(stringResource(Res.string.sin_existencias_titulo)) },
            text = { Text(stringResource(Res.string.sin_existencias_texto, disponibles, h.fila.medicamento.nombreVisible)) },
            confirmButton = { Button(onClick = { vm.confirmar(aunqueFalten = true) }) { Text(stringResource(Res.string.confirmar)) } },
            dismissButton = {
                BotonContorno(onClick = {
                    vm.cerrar()
                    alCorregirInventario(h.fila.medicamento.id)
                }) { Text(stringResource(Res.string.corregir_inventario)) }
            },
        )
    }
}

/** P05 Detalle de una toma y corrección (F007; D-014, D-036, D-037, D-043, D-054). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetalleToma(d: HoyViewModel.Detalle, vm: HoyViewModel, dependencias: Dependencias) {
    val zona = dependencias.reloj.zona()
    val f = d.fila
    val t = f.toma
    val prevista = t.previsto.toLocalDateTime(zona)
    val c = MaterialTheme.colorScheme
    HojaCompleta(stringResource(Res.string.toma_titulo), alCerrar = vm::cerrarDetalle) {
        CabeceraToma(f, null)
        // Estado con icono y texto (D-112), antes del distintivo «No pautada» (UX-04, D-196(4)).
        when (t.estado) {
            EstadoToma.Realizada -> Distintivo(stringResource(Res.string.realizada), Res.drawable.ico_realizada, c.onPrimaryContainer, c.primaryContainer)
            EstadoToma.Omitida -> Distintivo(stringResource(Res.string.omitida_corto), Res.drawable.ico_omitida, c.onSurfaceVariant, c.surfaceContainer)
            EstadoToma.Pendiente -> if (f.atrasada) Distintivo(stringResource(Res.string.atrasada), Res.drawable.ico_reloj, c.error, c.errorContainer)
            else Distintivo(stringResource(Res.string.estado_pendiente), Res.drawable.ico_reloj, c.onSurfaceVariant, c.surfaceContainer)
        }
        if (f.tratamiento.aDemanda) Distintivo(stringResource(Res.string.no_pautada_marca), Res.drawable.ico_medicamento, c.onSecondaryContainer, c.secondaryContainer)
        val datos = buildList {
            add(stringResource(Res.string.toma_prevista) to cuando(t.previsto, dependencias))
            t.horaReal?.let { add(stringResource(Res.string.toma_real) to hora(it.toLocalDateTime(zona).time)) }
            add(stringResource(Res.string.toma_dosis) to dosisVisible(t.dosis, t.unidad))
            // Una toma no pautada no pertenece a un tratamiento visible (D-152).
            if (!f.tratamiento.aDemanda) {
                val nombre = sinSepararCantidades(f.medicamento.datos.nombre)
                add(stringResource(Res.string.toma_tratamiento) to stringResource(Res.string.tratamiento_desde, nombre, f.miembro.nombre.texto, fechaDia(f.tratamiento.inicio)))
            }
            if (t.estado == EstadoToma.Realizada) {
                val plantilla = stringResource(Res.string.consumo_de_envase, "%1", "%2")
                val consumo = if (d.consumos.isEmpty()) stringResource(Res.string.consumo_sin_registro) else d.consumos.joinToString("\n") { (e, cons) ->
                    val cad = e?.caducidad?.let { "${(it.month.ordinal + 1).toString().padStart(2, '0')}/${it.year}" } ?: "—"
                    plantilla.replace("%1", dosisVisible(cons.cantidad, t.unidad)).replace("%2", cad)
                }
                add(stringResource(Res.string.toma_consumo) to consumo)
            }
        }
        Tarjeta { DatosToma(datos, Modifier.padding(16.dp)) }
        // Apunte opcional (D-128): se ve y se edita aquí, en cualquier estado.
        val editado = d.apunteEditado
        if (editado != null) {
            CampoApunte(editado, vm::escribirApunte)
            d.errorApunte?.let { Text(mensaje(it, limite = es.botifam.dominio.tomas.Toma.APUNTE_MAX), color = c.error) }
            FilaBotones {
                BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::cancelarApunte) { Text(stringResource(Res.string.cancelar)) }
                Button(shape = MaterialTheme.shapes.small, onClick = vm::guardarApunte) { Text(stringResource(Res.string.guardar)) }
            }
        } else {
            // La tarjeta solo muestra el apunte; se añade o cambia con un botón con contorno (D-173).
            Tarjeta {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(Res.string.toma_apunte), style = MaterialTheme.typography.titleSmall)
                        Text(
                            t.apunte ?: stringResource(Res.string.apunte_vacio), style = MaterialTheme.typography.bodyMedium,
                            color = if (t.apunte == null) c.onSurfaceVariant else c.onSurface,
                        )
                    }
                    BotonContorno(shape = MaterialTheme.shapes.small, onClick = vm::editarApunte, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (t.apunte == null) Res.string.apunte_anadir else Res.string.apunte_editar))
                    }
                }
            }
        }
        // Una toma de mañana solo se consulta o se elimina; se registra cuando llega su día.
        val futura = prevista.date > dependencias.reloj.ahora().toLocalDateTime(zona).date
        if (t.estado == EstadoToma.Pendiente) {
            if (!futura) FilaBotones(indicePrincipal = 0) {
                Button(shape = MaterialTheme.shapes.small, onClick = { vm.cerrarDetalle(); vm.abrir(f, true) }) {
                    // Solo abre la hoja de registrar: la flecha detrás (D-209(7), §6.3).
                    Row(verticalAlignment = Alignment.Top) {
                        Text(stringResource(Res.string.registrar), Modifier.weight(1f, fill = false))
                        IconoBoton(Res.drawable.ico_flecha, stringResource(Res.string.registrar), detras = true)
                    }
                }
                BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = { vm.cerrarDetalle(); vm.abrir(f, false) }) {
                    Text(stringResource(Res.string.omitir))
                }
            }
            // Posponer una pendiente de hoy que aún no ha vencido, a anchura completa (D-160, BR-046b).
            if (!futura && f.posponible) {
                BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = { vm.cerrarDetalle(); vm.abrirPosponer(t.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.posponer))
                }
            }
        } else if (d.errorCorreccion != null) {
            // Rechazo en el cambio a finalizado: el motivo, en el lugar de la acción (D-199(3), UX-13).
            Text(mensaje(d.errorCorreccion), color = c.error)
        } else if (f.admiteVolverAPendiente) {
            // Ni una toma no pautada (D-152) ni la de un tratamiento finalizado (D-198, D-199) vuelven a pendiente.
            BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::volverAPendiente, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.volver_a_pendiente))
            }
        }
        // Cualquier toma se puede eliminar, en Hoy y en el historial con la misma etiqueta (D-134, D-151, D-156, BR-083).
        BotonContorno(containerColor = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small, onClick = vm::pedirEliminar, destructiva = true, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.eliminar_toma))
        }
    }
    if (d.confirmarEliminar) {
        AlertDialog(
            onDismissRequest = vm::cancelarEliminar,
            // El texto dice qué se pierde según el estado (D-151).
            title = { Text(stringResource(Res.string.eliminar_toma_titulo)) },
            text = {
                CuerpoDialogo {
                    // Nombra la toma (D-164): medicamento · miembro · hora prevista; en una no pautada, la hora registrada (D-175).
                    val cuandoToma = if (f.tratamiento.aDemanda) cuando(t.horaReal ?: t.previsto, dependencias)
                    else stringResource(Res.string.prevista_el, cuando(t.previsto, dependencias))
                    Text("${f.medicamento.nombreVisible} · ${f.miembro.nombre.texto} · $cuandoToma", fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(
                            when (textoEliminarToma(f)) {
                                TextoEliminarToma.SinVolverAPendiente -> Res.string.eliminar_texto_no_pautada
                                TextoEliminarToma.Pendiente -> Res.string.eliminar_texto_pendiente
                                TextoEliminarToma.Omitida -> Res.string.eliminar_texto_omitida
                                TextoEliminarToma.Realizada -> Res.string.eliminar_texto_realizada
                            },
                        ),
                    )
                }
            },
            confirmButton = { BotonPeligro(stringResource(Res.string.eliminar_toma), vm::eliminarToma) },
            dismissButton = { BotonContorno(onClick = vm::cancelarEliminar) { Text(stringResource(Res.string.cancelar)) } },
        )
    }
    d.reversion?.let { r ->
        val bloqueo = r.bloqueadaPor
        if (bloqueo != null) {
            val posterior = bloqueo.previsto.toLocalDateTime(zona)
            AlertDialog(
                onDismissRequest = vm::cerrarDialogo,
                title = { Text(stringResource(Res.string.no_se_puede_titulo)) },
                text = { Text(stringResource(Res.string.no_se_puede_texto, stringResource(Res.string.med_de_miembro, f.medicamento.nombreVisible, f.miembro.nombre.texto), "${fechaDia(posterior.date)}, ${hora(posterior.time)}")) },
                confirmButton = { Button(onClick = vm::cerrarDialogo) { Text(stringResource(Res.string.aceptar)) } },
            )
        } else {
            // Ninguna opción destacada: decide el usuario (D-037). Opciones con contorno y «Cancelar» visible (D-173, D-175).
            AlertDialog(
                onDismissRequest = vm::cerrarDialogo,
                title = { Text(stringResource(Res.string.existencias_titulo)) },
                text = { CuerpoDialogo { Text(stringResource(Res.string.existencias_texto, f.medicamento.nombreVisible, dosisVisible(t.dosis, t.unidad))) } },
                confirmButton = {
                    OpcionesApiladas(
                        stringResource(Res.string.devolver_n, dosisVisible(r.totalDevolver, t.unidad)) to { vm.responder(true) },
                        stringResource(Res.string.mantener_actuales) to { vm.responder(false) },
                        stringResource(Res.string.cancelar) to vm::cerrarDialogo,
                    )
                },
            )
        }
    }
    d.avisoRetirados?.let { r ->
        // Solo nombra el primer envase (issue #8, fuera de este ciclo).
        val (envase, cantidad) = r.perdidas.first()
        val cad = envase.caducidad?.let { "${(it.month.ordinal + 1).toString().padStart(2, '0')}/${it.year}" } ?: "—"
        // Verbo en singular con el mismo criterio que la unidad de cantidadConUnidad: hasta 1 (UX-33).
        val texto = if (cantidad.milesimas in 1..1000) Res.string.pendiente_de_nuevo_texto_una else Res.string.pendiente_de_nuevo_texto
        AlertDialog(
            onDismissRequest = vm::cerrarAvisoRetirados,
            title = { Text(stringResource(Res.string.pendiente_de_nuevo_titulo)) },
            text = { Text(stringResource(texto, dosisVisible(cantidad, t.unidad), cad)) },
            confirmButton = { Button(onClick = vm::cerrarAvisoRetirados) { Text(stringResource(Res.string.aceptar)) } },
        )
    }
}

/**
 * Mensaje de error de la hoja de registro. Los límites de la hora real dicen la hora concreta: la de
 * ahora, o la de la toma anterior del intervalo, con su día si no es hoy (D-092).
 */
@Composable
private fun mensajeHoja(error: ErrorValidacion, limite: kotlin.time.Instant?, dependencias: Dependencias): String {
    if (limite == null) return mensaje(error, limite = es.botifam.dominio.tomas.Toma.APUNTE_MAX)
    val l = limite.toLocalDateTime(dependencias.reloj.zona())
    val texto = if (l.date == dependencias.gestionTomas.hoy()) hora(l.time) else "${fechaDia(l.date)}, ${hora(l.time)}"
    return when (error) {
        ErrorValidacion.HoraRealFutura -> stringResource(Res.string.error_hora_futura_limite, texto)
        ErrorValidacion.HoraRealAnteriorALaPrevia -> stringResource(Res.string.error_hora_previa_limite, texto)
        else -> mensaje(error, limite = es.botifam.dominio.tomas.Toma.APUNTE_MAX)
    }
}

/** Cabecera de una toma en las hojas: icono del medicamento, nombre, miembro y dosis, y una línea opcional. */
@Composable
private fun CabeceraToma(f: HoyViewModel.Fila, linea: String?) =
    CabeceraTomaTexto(f.medicamento.nombreVisible, "${f.miembro.nombre.texto} · ${dosisVisible(f.toma.dosis, f.toma.unidad)}", linea)

/**
 * Datos de una toma con su etiqueta (P05). Etiqueta y valor en una fila mientras la palabra más larga de cada valor
 * quepa en su columna; si en alguna fila no cabe, todas las filas de la tarjeta ponen la etiqueta encima del valor,
 * a todo el ancho, y el valor solo pasa de línea entre palabras (D-213(1)). Se mide en una sola línea.
 */
@Composable
private fun DatosToma(datos: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val estilo = MaterialTheme.typography.bodyMedium
    val variante = MaterialTheme.colorScheme.onSurfaceVariant
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val ancho = maxWidth.value
        val (palabraMasLarga, columnaValor) = remember(datos, estilo, densidad, ancho) {
            fun medida(texto: String) = with(densidad) { medidor.measure(texto, estilo, maxLines = 1, softWrap = false).size.width.toDp().value }
            datos.map { (_, valor) -> palabras(valor).maxOfOrNull { medida(it) } ?: 0f } to
                datos.map { (etiqueta, _) -> ancho - maxOf(medida(etiqueta), ANCHO_MIN_ETIQUETA.value) - SEPARACION_ETIQUETA.value }
        }
        val encima = etiquetasEncima(palabraMasLarga, columnaValor)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            datos.forEach { (etiqueta, valor) ->
                if (encima) {
                    Column {
                        Text(etiqueta, style = estilo, color = variante)
                        Text(valor, style = estilo)
                    }
                } else {
                    // Sin ancho fijo (UX-28): la etiqueta crece con la letra y el valor ocupa el resto.
                    Row {
                        Text(etiqueta, style = estilo, color = variante, modifier = Modifier.widthIn(min = ANCHO_MIN_ETIQUETA).padding(end = SEPARACION_ETIQUETA))
                        Text(valor, style = estilo, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Ancho mínimo de la etiqueta de un dato de la toma y su separación del valor (P05). */
private val ANCHO_MIN_ETIQUETA = 100.dp
private val SEPARACION_ETIQUETA = 12.dp

/** Avisos del botiquín en una fila de toma (P02, P03): ⚠ de SV-3 centrado en la primera línea (§5.1). */
@Composable
private fun AvisosFila(avisos: List<AvisoBotiquin>) {
    val c = MaterialTheme.colorScheme
    val estilo = MaterialTheme.typography.labelMedium
    val texto = avisos.map { textoAviso(it) }.joinToString(" · ")
    IconoConTexto(Res.drawable.ico_aviso, c.tertiary, 14.dp, 4.dp, estilo, texto) { m ->
        Text(texto, style = estilo, color = c.tertiary, modifier = m)
    }
}

/** «hoy, HH:mm» si el instante es de hoy; si no, «31 oct, HH:mm» (D-175, UX-07). */
@Composable
private fun cuando(instante: kotlin.time.Instant, dependencias: Dependencias): String {
    val l = instante.toLocalDateTime(dependencias.reloj.zona())
    return if (l.date == dependencias.gestionTomas.hoy()) stringResource(Res.string.hoy_hora, hora(l.time)) else "${fechaDia(l.date)}, ${hora(l.time)}"
}

/** Casilla con su texto: toda la fila se pulsa y TalkBack la lee como una sola casilla (UX-29). */
@Composable
private fun FilaCasilla(marcada: Boolean, texto: String, alCambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = marcada, role = Role.Checkbox, onValueChange = alCambiar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = marcada, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

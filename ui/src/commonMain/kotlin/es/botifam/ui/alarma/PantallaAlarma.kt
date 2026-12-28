package es.botifam.ui.alarma

import es.botifam.ui.comun.IconoConTexto
import es.botifam.ui.comun.sinSepararCantidades
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.botifam.dominio.avisos.EstadoEnAlarma
import es.botifam.dominio.avisos.TarjetaAlarma
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.BotonTono
import es.botifam.ui.comun.FilaBotones
import es.botifam.ui.comun.FondoDecorativo
import es.botifam.ui.comun.Icono
import es.botifam.ui.comun.IconoBoton
import es.botifam.ui.comun.LineaEstado
import es.botifam.ui.comun.LocalFondoActivo
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.comun.TemaBotiFam
import es.botifam.ui.comun.colorEstadoToma
import es.botifam.ui.comun.fechaDia
import es.botifam.ui.comun.hora
import es.botifam.ui.comun.iconoEstadoToma
import es.botifam.ui.hoy.HojaPosponerToma
import es.botifam.ui.hoy.horaResultante
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.alarma_cerrar
import es.botifam.ui.recursos.alarma_nueva_anuncio
import es.botifam.ui.recursos.alarma_pospuesta_hoy
import es.botifam.ui.recursos.alarma_pospuesta_manana
import es.botifam.ui.recursos.alarma_silenciada
import es.botifam.ui.recursos.alarma_silenciar
import es.botifam.ui.recursos.alarma_titulo
import es.botifam.ui.recursos.estado_pendiente
import es.botifam.ui.recursos.ico_campana
import es.botifam.ui.recursos.ico_omitida
import es.botifam.ui.recursos.ico_realizada
import es.botifam.ui.recursos.ico_reloj
import es.botifam.ui.recursos.ico_silenciar
import es.botifam.ui.recursos.omitida
import es.botifam.ui.recursos.omitida_corto
import es.botifam.ui.recursos.posponer
import es.botifam.ui.recursos.posponer_no_se_puede
import es.botifam.ui.recursos.realizada
import es.botifam.ui.recursos.realizada_a
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * P21 Alarma de toma (F010; D-044, D-045, D-165, D-178, BR-094..097): a pantalla completa, también sobre el
 * bloqueo. Una tarjeta por toma (UX-03, UX-04) con sus acciones, que solo afectan a esa toma (BR-097, UX-18);
 * el rótulo «Silenciada» bajo el título y, fijo abajo, «Silenciar» o «Cerrar» (D-178(3)). «Posponer» abre la
 * hoja de posponer de Hoy dentro de la misma pantalla (D-178(4)). P21 y su hoja de posponer llevan el fondo decorativo
 * si [fondoDecorativo] (la preferencia del usuario, D-214(1)).
 *
 * Con varias alarmas (D-234): la lista se desplaza hasta la tarjeta que llega (`desplazarA`) y avisa al terminar; mientras
 * `sinToques`, una capa por encima de toda la pantalla consume los toques y «Cerrar» no responde, tampoco con TalkBack
 * (D-234(5), (14)); las tarjetas nuevas se anuncian en una región viva educada, sin mover el foco (D-234(6), UX-29).
 */
@Composable
fun PantallaAlarma(vm: AlarmaViewModel, zona: TimeZone, fondoDecorativo: Boolean, alCerrar: () -> Unit) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val hojaPosponer by vm.posponer.collectAsStateWithLifecycle()
    val lista = rememberLazyListState()
    // Desplazamiento hasta la tarjeta que llega (D-234(4)); si ya se ve entera, la lista no se mueve (plan, P3A).
    LaunchedEffect(e.desplazarA) {
        val id = e.desplazarA ?: return@LaunchedEffect
        val i = e.tarjetas.indexOfFirst { it.tomaId == id }
        if (i < 0) {
            vm.desplazado(movida = false)
            return@LaunchedEffect
        }
        snapshotFlow { lista.layoutInfo.totalItemsCount }.first { it > i }
        val info = lista.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == i }
        val entera = visible != null && visible.offset >= info.viewportStartOffset &&
            visible.offset + visible.size <= info.viewportEndOffset
        if (entera) {
            vm.desplazado(movida = false)
        } else {
            lista.animateScrollToItem(i)
            vm.desplazado(movida = true)
        }
    }
    TemaBotiFam {
        val c = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = c.surface) {
            FondoDecorativo(fondoDecorativo) {
            Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Campana de SV-3 junto al título con el tope de H3 (37 dp con letra máxima), en su primera línea (§8).
                val estiloTitulo = MaterialTheme.typography.titleLarge
                val titulo = stringResource(Res.string.alarma_titulo)
                IconoConTexto(Res.drawable.ico_campana, c.primary, 28.dp, 10.dp, estiloTitulo, titulo) { m ->
                    Text(titulo, style = estiloTitulo, modifier = m.semantics { heading() })
                }
                if (e.silenciada) {
                    // Línea de estado sin borde, con la campana tachada (SV-2, §7).
                    LineaEstado(Res.drawable.ico_silenciar, stringResource(Res.string.alarma_silenciada), c.onSurfaceVariant)
                }
                // La lista se desplaza si hay más tomas; el botón fijo queda abajo.
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lista, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(e.tarjetas, key = { it.tomaId }) { t ->
                        TarjetaToma(
                            t, zona, e.hoy,
                            alRealizar = { vm.realizar(t.tomaId) },
                            alPosponer = { vm.abrirPosponer(t.tomaId) },
                            alOmitir = { vm.omitir(t.tomaId) },
                        )
                    }
                }
                if (e.cargado) {
                    val textoFijo = stringResource(if (e.puedeCerrar) Res.string.alarma_cerrar else Res.string.alarma_silenciar)
                    // Control de la alarma, con tono y borde (SV-2); «Silenciar» con la campana tachada, «Cerrar» sin icono.
                    BotonTono(
                        textoFijo,
                        // Durante el medio segundo sin toques no responde, tampoco con TalkBack (D-234(14), plan, riesgo 8).
                        alPulsar = { if (!e.sinToques) { if (e.puedeCerrar) alCerrar() else vm.silenciar() } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = MaterialTheme.shapes.small,
                        icono = if (e.puedeCerrar) null else Res.drawable.ico_silenciar,
                        estilo = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            AnuncioAlarmas(e.anuncio, zona, Modifier.align(Alignment.TopStart))
            if (e.sinToques) {
                // Capa transparente sobre toda la pantalla, botón fijo incluido: consume los toques (D-234(5), (14)).
                Box(
                    Modifier.matchParentSize().pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    },
                )
            }
            }
            }
        }
        hojaPosponer?.let { h ->
            CompositionLocalProvider(LocalFondoActivo provides fondoDecorativo) {
                HojaPosponerToma(
                    medicamento = sinSepararCantidades(h.tarjeta.medicamento),
                    miembroYDosis = "${h.tarjeta.miembro} · ${sinSepararCantidades(h.tarjeta.dosis)}",
                    toma = h.toma,
                    elegida = h.elegida,
                    error = h.error,
                    zona = zona,
                    hoy = e.hoy ?: vm.ahora().toLocalDateTime(zona).date,
                    ahora = vm.ahora(),
                    alElegirHora = vm::elegirHora,
                    alConfirmar = vm::confirmarPosponer,
                    alCerrar = vm::cerrarPosponer,
                )
            }
        }
    }
}

/**
 * Nodo invisible que TalkBack lee como región viva educada, sin mover el foco (D-234(6), UX-29): «Nueva alarma», con
 * la hora, el miembro, el medicamento y la dosis de cada tarjeta añadida. Se fija el texto de cada anuncio al cambiar su
 * número, para no repetirlo si después cambian los datos de la tarjeta.
 */
@Composable
private fun AnuncioAlarmas(anuncio: AlarmaViewModel.Anuncio?, zona: TimeZone, modifier: Modifier) {
    val texto = anuncio?.tarjetas.orEmpty().map { t ->
        stringResource(Res.string.alarma_nueva_anuncio, hora(t.previsto.toLocalDateTime(zona).time), t.miembro, t.medicamento, t.dosis)
    }.joinToString(". ")
    val numero = anuncio?.numero
    var anunciado by remember { mutableStateOf("") }
    LaunchedEffect(numero) { if (numero != null) anunciado = texto }
    Box(
        modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            if (anunciado.isNotEmpty()) contentDescription = anunciado
        },
    )
}

/**
 * Tarjeta de una toma de la alarma, en el orden de UX-03 y UX-04: hora y medicamento; miembro y dosis; estado
 * con texto e icono (UX-08). Si está pendiente, debajo sus botones de 56 dp separados 8 dp, «Realizada» a todo el ancho y debajo
 * «Posponer» | «Omitida», en una fila si caben y, si no, uno por fila, sin cortar el verbo (UX-27, UX-19, UX-32) y nombran su toma para TalkBack (UX-29).
 */
@Composable
private fun TarjetaToma(t: TarjetaAlarma, zona: TimeZone, hoy: LocalDate?, alRealizar: () -> Unit, alPosponer: () -> Unit, alOmitir: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val previsto = t.previsto.toLocalDateTime(zona)
    // Fuera de hoy se añade la fecha (UX-07), salvo en una pospuesta, cuyo estado ya indica el día (excepción D-178).
    val lineaHora = if (hoy == null || previsto.date == hoy || t.estado is EstadoEnAlarma.Pospuesta) hora(previsto.time)
    else "${fechaDia(previsto.date)}, ${hora(previsto.time)}"
    val pendiente = t.estado as? EstadoEnAlarma.Pendiente
    Tarjeta {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // TalkBack lee los datos de la toma como una unidad (UX-29).
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
                Text(
                    lineaHora, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 52.dp).padding(end = 10.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Sin separar la cantidad de su unidad al mostrarla (D-213(5)).
                    Text(sinSepararCantidades(t.medicamento), style = MaterialTheme.typography.titleMedium)
                    Text("${t.miembro} · ${sinSepararCantidades(t.dosis)}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    // Icono dibujado y color comunes con Hoy (D-209(2), SV-4); TalkBack lee solo el texto (UX-29).
                    val estado = estadoToma(t.estado)
                    LineaEstado(iconoEstadoToma(estado), textoEstado(t, zona, hoy), colorEstadoToma(c, estado))
                    if (pendiente != null && !pendiente.puedePosponerse) {
                        Text(stringResource(Res.string.posponer_no_se_puede), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                }
            }
            if (pendiente != null) {
                val deLaToma = "${t.miembro}, ${t.medicamento}"
                val realizada = stringResource(Res.string.realizada)
                val posponer = stringResource(Res.string.posponer)
                val omitida = stringResource(Res.string.omitida_corto)
                // «Realizada» a todo el ancho; debajo «Posponer» | «Omitida» en una fila si caben sin partir
                // el verbo y, si no, uno por fila (UX-32, #17). Sin posponer, «Omitida» va sola a todo el ancho.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        shape = MaterialTheme.shapes.small, onClick = alRealizar,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { contentDescription = "$realizada, $deLaToma" },
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            IconoBoton(Res.drawable.ico_realizada, realizada)
                            Text(realizada)
                        }
                    }
                    FilaBotones(indicePrincipal = 0, altoMinimo = 56.dp, separacion = 8.dp) {
                        if (pendiente.puedePosponerse) {
                            BotonContorno(
                                shape = MaterialTheme.shapes.small, onClick = alPosponer,
                                modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "$posponer, $deLaToma" },
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    IconoBoton(Res.drawable.ico_reloj, posponer)
                                    Text(posponer)
                                }
                            }
                        }
                        BotonContorno(
                            shape = MaterialTheme.shapes.small, onClick = alOmitir,
                            modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "$omitida, $deLaToma" },
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                IconoBoton(Res.drawable.ico_omitida, omitida)
                                Text(omitida)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Estado de la tarjeta en P21 como estado de toma, para su icono y su color (D-209(2), SV-4): una pospuesta sigue
 * pendiente, con el reloj y en neutro.
 */
private fun estadoToma(e: EstadoEnAlarma): EstadoToma = when (e) {
    is EstadoEnAlarma.Pendiente, is EstadoEnAlarma.Pospuesta -> EstadoToma.Pendiente
    is EstadoEnAlarma.Realizada -> EstadoToma.Realizada
    EstadoEnAlarma.Omitida -> EstadoToma.Omitida
}

/** Texto del estado de la tarjeta, sin símbolo (D-209(2)): «Pendiente», «Realizada HH:mm», «Omitida», «Pospuesta: …». */
@Composable
private fun textoEstado(t: TarjetaAlarma, zona: TimeZone, hoy: LocalDate?): String = when (val s = t.estado) {
    is EstadoEnAlarma.Pendiente -> stringResource(Res.string.estado_pendiente)
    is EstadoEnAlarma.Realizada -> stringResource(Res.string.realizada_a, hora(s.horaReal.toLocalDateTime(zona).time))
    EstadoEnAlarma.Omitida -> stringResource(Res.string.omitida)
    is EstadoEnAlarma.Pospuesta -> {
        val r = horaResultante(s.nuevaHora, hoy ?: s.nuevaHora.toLocalDateTime(zona).date, zona)
        stringResource(if (r.manana) Res.string.alarma_pospuesta_manana else Res.string.alarma_pospuesta_hoy, hora(r.hora))
    }
}

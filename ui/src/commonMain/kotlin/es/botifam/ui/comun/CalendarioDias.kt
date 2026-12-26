package es.botifam.ui.comun

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.calendario_marcado
import es.botifam.ui.recursos.calendario_mes_anterior
import es.botifam.ui.recursos.calendario_mes_siguiente
import es.botifam.ui.recursos.calendario_sin_marcar
import es.botifam.ui.recursos.dias_semana_letra
import es.botifam.ui.recursos.mes_nombre
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource

/**
 * Calendario de un mes para marcar los días de toma (D-148). Al tocar un día se marca o se desmarca;
 * los días pasados y los que quedan más allá del límite no se pueden cambiar. Un día marcado va relleno
 * del color principal, en negrita y subrayado, y hoy lleva un aro: no se distinguen solo por el color (D-112).
 */
@Composable
fun CalendarioDias(fechas: Set<LocalDate>, hoy: LocalDate, modifier: Modifier = Modifier, alCambiar: (LocalDate) -> Unit) {
    val ultimoPermitido = hoy.plus(DatePeriod(months = Pauta.MESES_CALENDARIO))
    val primerMes = minOf(hoy, fechas.minOrNull() ?: hoy).primeroDeMes()
    val ultimoMes = ultimoPermitido.primeroDeMes()
    // Mes visible, como su día 1.
    var mes by remember { mutableStateOf(hoy.primeroDeMes()) }
    val c = MaterialTheme.colorScheme
    val nombres = stringResource(Res.string.mes_nombre).split(',')
    val letras = stringResource(Res.string.dias_semana_letra).split(',')
    val marcado = stringResource(Res.string.calendario_marcado)
    val sinMarcar = stringResource(Res.string.calendario_sin_marcar)
    val anterior = stringResource(Res.string.calendario_mes_anterior)
    val siguiente = stringResource(Res.string.calendario_mes_siguiente)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { mes = mes.minus(DatePeriod(months = 1)) }, enabled = mes > primerMes) {
                Text("‹", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { contentDescription = anterior })
            }
            Text(
                "${nombres[mes.month.number - 1]} ${mes.year}", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { mes = mes.plus(DatePeriod(months = 1)) }, enabled = mes < ultimoMes) {
                Text("›", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { contentDescription = siguiente })
            }
        }
        Row(Modifier.fillMaxWidth()) {
            letras.forEach { l ->
                Text(
                    l, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        val primero = mes
        val hueco = primero.dayOfWeek.ordinal // lunes = 0
        val diasMes = primero.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).day
        val celdas = List(hueco) { null } + (1..diasMes).map { LocalDate(mes.year, mes.month, it) }
        celdas.chunked(7).forEach { semana ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val d = semana.getOrNull(i)
                    if (d == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val elegido = d in fechas
                        val editable = d >= hoy && d <= ultimoPermitido
                        val fondo = when {
                            elegido && editable -> c.primary
                            elegido -> c.primary.copy(alpha = 0.45f)
                            else -> Color.Transparent
                        }
                        val tinta = when {
                            elegido -> c.onPrimary
                            editable -> c.onSurface
                            else -> c.onSurface.copy(alpha = 0.38f)
                        }
                        Surface(
                            onClick = { alCambiar(d) },
                            enabled = editable,
                            shape = CircleShape,
                            color = fondo,
                            border = if (d == hoy) BorderStroke(2.dp, c.onSurface) else null,
                            modifier = Modifier.weight(1f).aspectRatio(1f).semantics {
                                contentDescription = fechaLargaTexto(d, nombres)
                                stateDescription = if (elegido) marcado else sinMarcar
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    d.day.toString(), color = tinta, style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal,
                                    textDecoration = if (elegido) TextDecoration.Underline else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fechaLargaTexto(d: LocalDate, nombres: List<String>) = "${d.day} ${nombres[d.month.number - 1]} ${d.year}"

private fun LocalDate.primeroDeMes(): LocalDate = LocalDate(year, month, 1)

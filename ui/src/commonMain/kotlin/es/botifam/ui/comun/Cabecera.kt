package es.botifam.ui.comun

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.ico_atras
import es.botifam.ui.recursos.volver
import org.jetbrains.compose.resources.stringResource

/**
 * Cabecera de una pantalla secundaria: volver y título (D-126; sin acción desde D-214(4)). Con `lineas`, se muestran
 * bajo el título y, junto con él, forman un único encabezado para TalkBack (P23, D-187).
 */
@Composable
fun Cabecera(
    titulo: String,
    alVolver: () -> Unit,
    lineas: List<String> = emptyList(),
) {
    val volver = stringResource(Res.string.volver)
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = alVolver) {
            Icono(Res.drawable.ico_atras, MaterialTheme.colorScheme.onSurface, 18.dp, descripcion = volver)
        }
        if (lineas.isEmpty()) {
            // Sin límite de líneas, un nombre largo baja a dos (UX-14).
            TituloConAccion(titulo, MaterialTheme.typography.titleLarge, Modifier.weight(1f), null)
        } else {
            // Título y líneas, un único encabezado para TalkBack (D-187): «Historial, Paracetamol 1 g, Ana, …».
            val leido = (listOf(titulo) + lineas).joinToString(", ")
            androidx.compose.foundation.layout.Column(
                Modifier.weight(1f).padding(end = 8.dp).clearAndSetSemantics { heading(); contentDescription = leido },
            ) {
                Text(titulo, style = MaterialTheme.typography.titleLarge)
                lineas.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/**
 * Título de una pantalla principal (Tratamientos, Botiquín, Más), con una acción opcional a la derecha. Encima
 * lleva el [antetitulo], breve y en mayúsculas («BOTIFAM», D-196(1)).
 */
@Composable
fun TituloPantalla(titulo: String, antetitulo: String? = null, accion: (@Composable () -> Unit)? = null) {
    antetitulo?.let { Antetitulo(it, Modifier.padding(top = 24.dp)) }
    TituloConAccion(
        titulo, MaterialTheme.typography.headlineMedium,
        Modifier.fillMaxWidth().padding(top = if (antetitulo != null) 4.dp else 24.dp, bottom = 12.dp), accion,
    )
}

/**
 * Antetítulo de una pantalla principal (D-196(1)): texto breve en mayúsculas, espaciado y en el color principal.
 * TalkBack lo lee con su texto original, no letra a letra.
 */
@Composable
fun Antetitulo(texto: String, modifier: Modifier = Modifier) {
    // Con el tope de SV-5 sobre el tamaño final (D-212(4)); por debajo del tope, como siempre.
    val estilo = estiloAntetitulo(MaterialTheme.typography.labelMedium, LocalDensity.current)
    Text(
        texto.uppercase(), style = estilo, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { contentDescription = texto },
    )
}

/**
 * Título (encabezado para TalkBack, UX-29) y acción opcional a su derecha. Si no caben juntos (letra grande,
 * idioma), la acción baja a la línea siguiente y el título no se corta a mitad de palabra.
 */
@Composable
private fun TituloConAccion(titulo: String, estilo: androidx.compose.ui.text.TextStyle, modifier: Modifier, accion: (@Composable () -> Unit)?) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(titulo, style = estilo, modifier = Modifier.padding(end = 12.dp).semantics { heading() })
        accion?.invoke()
    }
}

/**
 * Estilo del antetítulo (D-196(1), SV-5): `labelMedium` con espaciado entre letras de 1,5 sp y [conTope]. Con escala 2
 * se dibuja a 16,2 dp, con interlínea de 1,333 em y espaciado de 0,139 em. Por debajo del tope, igual que hoy.
 */
internal fun estiloAntetitulo(labelMedium: TextStyle, densidad: Density): TextStyle =
    labelMedium.copy(letterSpacing = 1.5.sp).conTope(densidad)

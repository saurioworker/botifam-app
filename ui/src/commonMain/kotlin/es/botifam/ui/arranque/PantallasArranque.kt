package es.botifam.ui.arranque

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import es.botifam.ui.recursos.icono_app_primer_plano
import es.botifam.ui.recursos.presentacion_descripcion
import es.botifam.ui.recursos.presentacion_lema
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.mensaje
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.app_nombre
import es.botifam.ui.recursos.config_bienvenida
import es.botifam.ui.recursos.config_empezar
import es.botifam.ui.recursos.config_explicacion
import es.botifam.ui.recursos.config_nombre_grupo
import es.botifam.ui.recursos.config_nombre_miembro
import es.botifam.ui.recursos.config_un_miembro
import es.botifam.ui.recursos.permisos_ahora_no
import es.botifam.ui.recursos.permisos_continuar
import es.botifam.ui.recursos.permisos_explicacion
import es.botifam.ui.recursos.permisos_titulo
import es.botifam.ui.recursos.presentacion_cargando
import es.botifam.ui.recursos.presentacion_error
import es.botifam.ui.recursos.presentacion_reintentar
import org.jetbrains.compose.resources.stringResource

/**
 * P00 Presentación (D-201(2), D-201(3), D-204): icono sobre un halo, nombre, lema y descripción. Mientras carga, las marcas de
 * acento ocupan el lugar del indicador y TalkBack anuncia «Cargando…»; si la carga falla, en su lugar van el
 * mensaje y «Reintentar» (D-086). Cuánto dura lo decide [ArranqueViewModel] (D-204); [alTocar] la cierra antes.
 */
@Composable
fun PantallaPresentacion(error: Boolean, alReintentar: () -> Unit, alTocar: () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val oscuro = c.background.luminance() < 0.5f
    // Un toque la cierra antes del tiempo mínimo si los datos ya están cargados (D-204(4)).
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { alTocar() } }.safeDrawingPadding()) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconoConHalo(if (oscuro) HALO_OSCURO else HALO_CLARO)
            Spacer(Modifier.height(32.dp))
            Text(
                stringResource(Res.string.app_nombre), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                color = c.onSurface, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(Res.string.presentacion_lema), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = c.onSurface, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(Res.string.presentacion_descripcion), style = MaterialTheme.typography.bodyLarge,
                color = c.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            if (error) {
                Text(stringResource(Res.string.presentacion_error), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(shape = MaterialTheme.shapes.small, onClick = alReintentar) { Text(stringResource(Res.string.presentacion_reintentar)) }
            } else {
                MarcasDeAcento(oscuro, stringResource(Res.string.presentacion_cargando))
            }
        }
    }
}

private val HALO_CLARO = Color(0xFFE7F1EB)
private val HALO_OSCURO = Color(0xFF22332E)

/** Icono de la app (190 dp, el fondo del icono con su primer plano) sobre el halo (228 dp), con sombra suave. Decorativo. */
@Composable
private fun IconoConHalo(halo: Color) {
    val formaHalo = RoundedCornerShape(66.dp)
    val formaIcono = RoundedCornerShape(50.dp)
    Box(
        Modifier.size(228.dp).shadow(12.dp, formaHalo, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
            .background(halo, formaHalo),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(190.dp).clip(formaIcono).background(FONDO_ICONO), contentAlignment = Alignment.Center) {
            // El primer plano se dibuja en 108 dp de los que se ven los 72 centrales: a 1,5 veces el icono, coinciden.
            Image(painterResource(Res.drawable.icono_app_primer_plano), contentDescription = null, modifier = Modifier.requiredSize(285.dp))
        }
    }
}

/** Fondo del icono adaptativo (androidApp, `ic_launcher_background`). */
private val FONDO_ICONO = Color(0xFF0B5552)

/** Píldora verde y puntos menta y dorado (D-201(2)); un solo nodo que TalkBack lee como «Cargando…» (D-201(3)). */
@Composable
private fun MarcasDeAcento(oscuro: Boolean, cargando: String) {
    val c = MaterialTheme.colorScheme
    // El punto central es menta en los dos temas (D-202).
    val menta = Color(0xFF94D8B8)
    val (verde, dorado) = if (oscuro) c.primary to c.tertiary else Color(0xFF1D7664) to Color(0xFFF4C84B)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = cargando; liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 26.dp, height = 8.dp).background(verde, CircleShape))
        Box(Modifier.size(8.dp).background(menta, CircleShape))
        Box(Modifier.size(8.dp).background(dorado, CircleShape))
    }
}

/** P01 Configuración inicial: nombre del grupo y primer miembro, ambos obligatorios (F001, D-084). */
@Composable
fun PantallaConfiguracion(
    estado: ArranqueViewModel.Etapa.Configuracion,
    alCambiarGrupo: (String) -> Unit,
    alCambiarMiembro: (String) -> Unit,
    alEmpezar: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Mismo estilo que la cabecera de Hoy (D-125, D-126).
        Text(stringResource(Res.string.app_nombre), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 24.dp))
        // Lema de la app (D-203), el mismo texto que en la presentación (P00).
        Text(stringResource(Res.string.presentacion_lema), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(Res.string.config_bienvenida), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(Res.string.config_explicacion), color = MaterialTheme.colorScheme.onSurfaceVariant)
        es.botifam.ui.comun.Tarjeta {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = estado.nombreGrupo,
            onValueChange = alCambiarGrupo,
            label = { Text(stringResource(Res.string.config_nombre_grupo)) },
            isError = estado.errorGrupo != null,
            supportingText = estado.errorGrupo?.let { { Text(mensaje(it)) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = estado.nombreMiembro,
            onValueChange = alCambiarMiembro,
            label = { Text(stringResource(Res.string.config_nombre_miembro)) },
            isError = estado.errorMiembro != null,
            supportingText = estado.errorMiembro?.let { { Text(mensaje(it, deMiembro = true)) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(Res.string.config_un_miembro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        }
        Spacer(Modifier.height(8.dp))
        Button(shape = MaterialTheme.shapes.small, onClick = alEmpezar, enabled = !estado.enviando, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.config_empezar))
        }
    }
}

/** Explicación previa de los permisos al terminar P01, como diálogo (D-085, D-099, D-105). */
@Composable
fun PantallaPermisos(alContinuar: () -> Unit, alAplazar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alAplazar,
        title = { Text(stringResource(Res.string.permisos_titulo)) },
        text = { Text(stringResource(Res.string.permisos_explicacion)) },
        confirmButton = { Button(shape = MaterialTheme.shapes.small, onClick = alContinuar) { Text(stringResource(Res.string.permisos_continuar)) } },
        dismissButton = { BotonContorno(shape = MaterialTheme.shapes.small, onClick = alAplazar) { Text(stringResource(Res.string.permisos_ahora_no)) } },
    )
}

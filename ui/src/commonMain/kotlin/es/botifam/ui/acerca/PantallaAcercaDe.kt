package es.botifam.ui.acerca

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.FilaNavegable
import es.botifam.ui.comun.IconoConTexto
import es.botifam.ui.comun.ListaEnTarjeta
import es.botifam.ui.comun.Tarjeta
import es.botifam.ui.recursos.*
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.stringResource

/** Abre una dirección en otra app (BR-101: la app no hace la consulta). Devuelve false si no hay ninguna que la abra. */
fun interface Enlaces {
    fun abrir(direccion: String): Boolean
}

/** Componente con su licencia; [texto] es el archivo de `composeResources` con el texto completo de la licencia. */
internal data class Componente(val nombre: String, val licencia: String, val texto: String)

/** Archivos de los textos de licencia incluidos (D-227(3)(5)). */
internal const val TEXTO_OFL = "files/licencia_inter.txt"
internal const val TEXTO_APACHE_2_0 = "files/licencia_apache_2_0.txt"
internal const val TEXTO_GPL_3_0 = "files/licencia_gpl_3_0.txt"

/** BotiFam con la GPLv3: su hoja se titula «BotiFam · GNU General Public License v3» (D-227(3)). */
internal val LICENCIA_BOTIFAM: Componente = Componente("BotiFam", "GNU General Public License v3", TEXTO_GPL_3_0)

/**
 * Filas de «Licencias de terceros», en orden (D-227(5)(7)):
 * Inter · SIL Open Font License 1.1 (TEXTO_OFL);
 * Jetpack Compose, Compose Multiplatform, AndroidX · Apache License 2.0;
 * Kotlin, kotlinx (coroutines, datetime, serialization) · Apache License 2.0;
 * SQLDelight · Apache License 2.0;
 * Guava ListenableFuture, JetBrains Annotations, JSpecify · Apache License 2.0 (las cuatro, TEXTO_APACHE_2_0).
 */
internal val COMPONENTES: List<Componente> = listOf(
    Componente("Inter", "SIL Open Font License 1.1", TEXTO_OFL),
    Componente("Jetpack Compose, Compose Multiplatform, AndroidX", "Apache License 2.0", TEXTO_APACHE_2_0),
    Componente("Kotlin, kotlinx (coroutines, datetime, serialization)", "Apache License 2.0", TEXTO_APACHE_2_0),
    Componente("SQLDelight", "Apache License 2.0", TEXTO_APACHE_2_0),
    Componente("Guava ListenableFuture, JetBrains Annotations, JSpecify", "Apache License 2.0", TEXTO_APACHE_2_0),
)

/** Dirección que abre «Código fuente» (D-227(3)). */
internal const val DIRECCION_CODIGO_FUENTE = "https://github.com/saurioworker/botifam-app"

/** Dirección visible en la fila: [DIRECCION_CODIGO_FUENTE] sin «https://». */
internal const val DIRECCION_CODIGO_FUENTE_VISIBLE = "github.com/saurioworker/botifam-app"

/** Copyright del bloque «Licencia», igual en los 8 idiomas (D-227(3)(7)). */
internal const val COPYRIGHT_BOTIFAM = "Copyright © 2026 saurioworker"

/** Título de la hoja de licencia de [c]: «nombre · licencia» (D-227(7)). */
internal fun tituloHoja(c: Componente): String = "${c.nombre} · ${c.licencia}"

/**
 * Al pulsar «Código fuente»: pide a [enlaces] abrir [DIRECCION_CODIGO_FUENTE] y devuelve si debe verse el aviso «No hay
 * ninguna app para abrir enlaces.» (D-227(4)). Si ya estaba visible, sigue visible (dura hasta salir de la pantalla);
 * si no, se muestra cuando [Enlaces.abrir] devuelve false o lanza. Nunca lanza.
 */
internal fun avisoSinAppTrasPulsar(enlaces: Enlaces, avisoVisible: Boolean): Boolean {
    // Cualquier fallo al abrir cuenta como «no se pudo abrir»: la pantalla nunca falla (D-227(4)).
    val abierto = try { enlaces.abrir(DIRECCION_CODIGO_FUENTE) } catch (e: Exception) { false }
    return avisoVisible || !abierto
}

/** Acerca de BotiFam (D-144, F015): versión, cometido, privacidad, aviso, licencia de BotiFam y licencias de terceros. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalResourceApi::class)
@Composable
fun PantallaAcercaDe(dependencias: Dependencias, alVolver: () -> Unit) {
    var licencia by remember { mutableStateOf<Componente?>(null) }
    // Aviso sin navegador: dura hasta salir de la pantalla y sobrevive a la recreación de la actividad (D-227(4)).
    var avisoSinApp by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.acerca_titulo), alVolver)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.nombre_app), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(Res.string.acerca_version, dependencias.version), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Bloque(stringResource(Res.string.acerca_cometido_titulo), stringResource(Res.string.acerca_cometido))
            Bloque(stringResource(Res.string.acerca_privacidad_titulo), stringResource(Res.string.acerca_privacidad))
            Bloque(stringResource(Res.string.acerca_aviso_titulo), stringResource(Res.string.acerca_aviso))
            // Licencia de BotiFam (D-227(3)).
            Tarjeta {
                Column {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(Res.string.acerca_licencia_titulo),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(stringResource(Res.string.acerca_licencia), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(COPYRIGHT_BOTIFAM, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilaNavegable({ licencia = LICENCIA_BOTIFAM }, rol = Role.Button) {
                        Text(stringResource(Res.string.acerca_licencia_texto), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(Res.string.acerca_licencia_texto_detalle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilaNavegable(
                        { avisoSinApp = avisoSinAppTrasPulsar(dependencias.enlaces, avisoSinApp) },
                        rol = Role.Button,
                        etiquetaAccion = stringResource(Res.string.acerca_abrir_navegador),
                    ) {
                        Text(stringResource(Res.string.acerca_codigo_fuente), style = MaterialTheme.typography.titleSmall)
                        // Sin límite de líneas: con letra grande pasa a la línea siguiente, sin «…» (UX-28).
                        Text(DIRECCION_CODIGO_FUENTE_VISIBLE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (avisoSinApp) {
                            val sinApp = stringResource(Res.string.acerca_sin_app_enlaces)
                            val estilo = MaterialTheme.typography.bodySmall
                            // Icono y texto, no solo color (UX-13); TalkBack lo anuncia al aparecer (UX-08).
                            IconoConTexto(
                                Res.drawable.ico_aviso, MaterialTheme.colorScheme.tertiary, 16.dp, 6.dp, estilo, sinApp,
                                Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            ) { m -> Text(sinApp, style = estilo, color = MaterialTheme.colorScheme.onSurface, modifier = m) }
                        }
                    }
                }
            }
            CabeceraSeccion(stringResource(Res.string.licencias_titulo))
            ListaEnTarjeta(COMPONENTES) { c ->
                FilaNavegable({ licencia = c }, rol = Role.Button) {
                    Text(c.nombre, style = MaterialTheme.typography.titleSmall)
                    Text(c.licencia, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    licencia?.let { c ->
        var texto by remember(c) { mutableStateOf("") }
        LaunchedEffect(c) { texto = Res.readBytes(c.texto).decodeToString() }
        // A pantalla completa (D-167).
        es.botifam.ui.comun.HojaCompleta(tituloHoja(c), alCerrar = { licencia = null }) {
            Text(texto, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Bloque(titulo: String, texto: String) {
    Tarjeta {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

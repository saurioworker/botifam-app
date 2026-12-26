package es.botifam.ui.preferencias

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.Cabecera
import es.botifam.ui.comun.CabeceraSeccion
import es.botifam.ui.comun.FondoDecorativo
import es.botifam.ui.comun.Interruptor
import es.botifam.ui.comun.ListaEnTarjeta
import es.botifam.ui.recursos.*
import org.jetbrains.compose.resources.stringResource

/** Idioma, apariencia, tamaño de letra y fondo decorativo de la app en este dispositivo (D-129, D-130, D-179, D-182). */
@Composable
fun PantallaIdiomaApariencia(dependencias: Dependencias, alVolver: () -> Unit) {
    val p = dependencias.preferencias
    var modo by remember { mutableStateOf(p.modoTema()) }
    var idioma by remember { mutableStateOf(p.idioma()) }
    var tamano by remember { mutableStateOf(p.tamanoLetra()) }
    var fondo by remember { mutableStateOf(p.fondoDecorativo()) }
    // Con el fondo detrás (D-184(2)): sigue al estado local del interruptor, así que aparece y desaparece al pulsarlo
    // sin salir de la pantalla. La cabecera «‹ título» queda fija arriba, sin relleno, sobre el fondo (D-184(4)); las
    // opciones van en tarjetas opacas (Tarjeta).
    FondoDecorativo(fondo) { Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(Res.string.idioma_apariencia), alVolver)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            CabeceraSeccion(stringResource(Res.string.apariencia), subtitulo = stringResource(Res.string.apariencia_ayuda))
            val modos = listOf(
                ModoTema.Sistema to stringResource(Res.string.modo_sistema),
                ModoTema.Claro to stringResource(Res.string.modo_claro),
                ModoTema.Oscuro to stringResource(Res.string.modo_oscuro),
            )
            ListaEnTarjeta(modos) { (m, texto) ->
                OpcionRadio(texto, modo == m) {
                    modo = m
                    p.fijarModoTema(m)
                }
            }
            CabeceraSeccion(stringResource(Res.string.tamano_letra), subtitulo = stringResource(Res.string.tamano_letra_ayuda))
            val tamanos = listOf(
                TamanoLetra.Normal to stringResource(Res.string.tamano_normal),
                TamanoLetra.Grande to stringResource(Res.string.tamano_grande),
                TamanoLetra.MuyGrande to stringResource(Res.string.tamano_muy_grande),
            )
            ListaEnTarjeta(tamanos) { (n, texto) ->
                OpcionRadio(texto, tamano == n) {
                    if (n != tamano) {
                        tamano = n
                        p.fijarTamanoLetra(n)
                    }
                }
            }
            // Sin tarjeta ni título de sección, como en el wireframe (mas.excalidraw). No recrea la pantalla: esta pantalla
            // sigue a `fondo` y cada pestaña lee la preferencia al volver a ella (F013, D-184(2)).
            Interruptor(
                stringResource(Res.string.fondo_decorativo), fondo,
                alCambiar = {
                    fondo = it
                    p.fijarFondoDecorativo(it)
                },
                ayuda = stringResource(Res.string.fondo_decorativo_ayuda),
                modifier = Modifier.padding(top = 8.dp),
            )
            CabeceraSeccion(stringResource(Res.string.idioma), subtitulo = stringResource(Res.string.idioma_ayuda))
            val idiomas = listOf<Pair<String?, String>>(null to stringResource(Res.string.idioma_sistema)) + PreferenciasDispositivo.IDIOMAS
            ListaEnTarjeta(idiomas) { (codigo, nombre) ->
                OpcionRadio(nombre, idioma == codigo) {
                    idioma = codigo
                    p.fijarIdioma(codigo)
                }
            }
            Text(
                stringResource(Res.string.idioma_traduccion), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    } }
}

@Composable
private fun OpcionRadio(texto: String, elegida: Boolean, alElegir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = elegida, onClick = alElegir, role = Role.RadioButton).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = elegida, onClick = null)
        Text(texto, style = MaterialTheme.typography.bodyLarge)
    }
}

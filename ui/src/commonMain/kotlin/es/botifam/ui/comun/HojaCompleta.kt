package es.botifam.ui.comun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Hoja modal a pantalla completa (D-167, UX-37): cabecera con «Atrás» y título, y contenido desplazable.
 * No deja ver detrás la pantalla de la que procede. «Atrás», el de la cabecera o el del sistema, llama a
 * [alCerrar], como antes el `onDismissRequest` de cada hoja inferior. Lleva el fondo decorativo si lo lleva la pantalla
 * desde la que se abre ([LocalFondoActivo], D-214(1)); el `Dialog` hereda los valores locales de composición.
 */
@Composable
internal fun HojaCompleta(titulo: String, alCerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = alCerrar,
        properties = propiedadesHojaCompleta(),
    ) {
        // Con la pantalla de alarma, las teclas de volumen de la ventana de la hoja van a la pantalla (D-234(7)).
        ReenvioTeclasDialogo()
        // La hoja dibuja detrás de las barras del sistema: sus iconos se fijan según el fondo (SV-7, D-209(3)(4)).
        BarrasSistemaHoja(iconosOscuros = iconosOscurosSobre(MaterialTheme.colorScheme.surface))
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            FondoDecorativo(LocalFondoActivo.current) {
                // Respeta las barras del sistema y el teclado (safeDrawing incluye el IME).
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Cabecera(titulo, alCerrar)
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = contenido,
                    )
                }
            }
        }
    }
}

/** Si los iconos de las barras del sistema van oscuros sobre [fondo] (SV-7, UX-26): sí sobre un fondo claro. */
internal fun iconosOscurosSobre(fondo: Color): Boolean = fondo.luminance() > 0.5f

/** Propiedades del diálogo de [HojaCompleta]; en Android, a pantalla completa por detrás de las barras (D-209(3)). */
internal expect fun propiedadesHojaCompleta(): DialogProperties

/** Fija el color de los iconos de las barras de estado y de navegación de la ventana de la hoja (D-209(3)(4)). */
@Composable
internal expect fun BarrasSistemaHoja(iconosOscuros: Boolean)

/** En Android, pasa las teclas de la ventana del diálogo a `LocalReenvioTeclas` si la pantalla lo da (D-234(7)). */
@Composable
internal expect fun ReenvioTeclasDialogo()

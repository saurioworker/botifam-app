package es.botifam.ui.comun

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

// Target jvm(), solo para las pruebas: no hay barras del sistema que colorear.

internal actual fun propiedadesHojaCompleta(): DialogProperties =
    DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)

@Composable
internal actual fun BarrasSistemaHoja(iconosOscuros: Boolean) {
    // Sin barras del sistema en la JVM.
}

@Composable
internal actual fun ReenvioTeclasDialogo() {
    // Sin teclas de volumen que reenviar en la JVM.
}

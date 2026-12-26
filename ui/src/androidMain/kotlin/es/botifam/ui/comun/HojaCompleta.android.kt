package es.botifam.ui.comun

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// En Android, la hoja dibuja detrás de las barras del sistema y fija el color de sus iconos (SV-7, D-209(3)(4)).

internal actual fun propiedadesHojaCompleta(): DialogProperties =
    DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

@Composable
internal actual fun BarrasSistemaHoja(iconosOscuros: Boolean) {
    val vista = LocalView.current
    val ventana = (vista.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        // «Light» en la API de Android quiere decir iconos oscuros, para un fondo claro.
        WindowCompat.getInsetsController(ventana, vista).apply {
            isAppearanceLightStatusBars = iconosOscuros
            isAppearanceLightNavigationBars = iconosOscuros
        }
    }
}

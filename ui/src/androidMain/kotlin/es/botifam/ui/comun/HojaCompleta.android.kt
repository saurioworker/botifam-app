package es.botifam.ui.comun

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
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

/**
 * Reenvío de teclas de las ventanas de diálogo (hoja completa y selector de hora) a la pantalla que las abre
 * (D-234(7)). Recibe la tecla y si la ventana del diálogo tiene el foco; devuelve si la consume. Nulo: sin reenvío.
 */
val LocalReenvioTeclas: ProvidableCompositionLocal<((KeyEvent, Boolean) -> Boolean)?> = staticCompositionLocalOf { null }

/**
 * Pone un `OnKeyListener` en el `Dialog` de la ventana (`DialogWindowProvider`), que `Dialog.dispatchKeyEvent` consulta
 * antes que la vista y que `PhoneWindow` (que cambia el volumen). Pasa cada tecla a [LocalReenvioTeclas] con el foco de
 * esa ventana y lo quita al salir. Sin reenvío, o si la ventana no es de un `Dialog`, las teclas siguen su curso.
 */
@Composable
internal actual fun ReenvioTeclasDialogo() {
    val reenvio = LocalReenvioTeclas.current
    val actual = rememberUpdatedState(reenvio)
    val vista = LocalView.current
    val ventana = (vista.parent as? DialogWindowProvider)?.window
    val dialogo = ventana?.callback as? Dialog
    DisposableEffect(dialogo, reenvio != null) {
        if (dialogo != null && reenvio != null) {
            dialogo.setOnKeyListener { _, _, evento -> actual.value?.invoke(evento, ventana.decorView.hasWindowFocus()) ?: false }
        }
        onDispose { dialogo?.setOnKeyListener(null) }
    }
}

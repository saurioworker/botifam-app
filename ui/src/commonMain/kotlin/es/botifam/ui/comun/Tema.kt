package es.botifam.ui.comun

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import es.botifam.ui.principal.conMedidasProporcionales
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.inter_bold
import es.botifam.ui.recursos.inter_medium
import es.botifam.ui.recursos.inter_regular
import es.botifam.ui.recursos.inter_semibold
import org.jetbrains.compose.resources.Font

/** Inter, incluida en la app (licencia OFL en files/licencia_inter.txt; D-126). */
@Composable
private fun inter() = FontFamily(
    Font(Res.font.inter_regular, FontWeight.Normal),
    Font(Res.font.inter_medium, FontWeight.Medium),
    Font(Res.font.inter_semibold, FontWeight.SemiBold),
    Font(Res.font.inter_bold, FontWeight.Bold),
)

/**
 * Tipografía de Material 3 en Inter, reducida al 90 %, con títulos en seminegrita como el diseño.
 * Sigue respetando el tamaño de letra elegido en el sistema, que se aplica encima.
 */
@Composable
private fun tipografia(): Typography {
    val f = inter()
    val t = Typography()
    fun TextStyle.ajustar(peso: FontWeight? = null) =
        copy(fontFamily = f, fontSize = fontSize * ESCALA, lineHeight = lineHeight * ESCALA, fontWeight = peso ?: fontWeight)
    return Typography(
        displayLarge = t.displayLarge.ajustar(), displayMedium = t.displayMedium.ajustar(), displaySmall = t.displaySmall.ajustar(),
        headlineLarge = t.headlineLarge.ajustar(FontWeight.SemiBold), headlineMedium = t.headlineMedium.ajustar(FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.ajustar(FontWeight.SemiBold),
        titleLarge = t.titleLarge.ajustar(FontWeight.SemiBold), titleMedium = t.titleMedium.ajustar(FontWeight.SemiBold),
        titleSmall = t.titleSmall.ajustar(FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.ajustar(), bodyMedium = t.bodyMedium.ajustar(), bodySmall = t.bodySmall.ajustar(),
        labelLarge = t.labelLarge.ajustar(FontWeight.SemiBold), labelMedium = t.labelMedium.ajustar(), labelSmall = t.labelSmall.ajustar(),
    )
}

private const val ESCALA = 0.9f

/** Esquinas redondeadas del diseño: 12 en controles, 16 en tarjetas y 20 en hojas. */
private val FORMAS = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Tema del rediseño (D-126); claro u oscuro según el sistema. */
@Composable
fun TemaBotiFam(contenido: @Composable () -> Unit) {
    val base = tipografia()
    val densidad = LocalDensity.current
    // Títulos con el tope de SV-5 y H3 sobre el tamaño final, en la densidad de la composición (D-212(1)(4)).
    val conTope = remember(base, densidad) { base.run { conTopes(densidad) } }
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) ColoresOscuros else ColoresClaros,
        typography = conTope,
        shapes = FORMAS,
        content = contenido,
    )
}

/** Umbral de «letra grande» (§2.0; SV-8, D-211, §4.1, D-212(4)): escala efectiva lineal (`fontScale`) ≥ 1,5. */
internal const val UMBRAL_LETRA_GRANDE: Float = 1.5f

/** true si [escala] es letra grande: `escala >= UMBRAL_LETRA_GRANDE`. 1,495 → false; 1,5 → true. */
internal fun esLetraGrande(escala: Float): Boolean = escala >= UMBRAL_LETRA_GRANDE

/** [esLetraGrande] con `LocalDensity.current.fontScale`. */
@Composable
internal fun letraGrande(): Boolean = esLetraGrande(LocalDensity.current.fontScale)

/** Factor del tope de SV-5 y H3 (D-208(5), D-212(1)(4)). */
internal const val FACTOR_TOPE_TITULOS: Float = 1.5f

/**
 * Tamaño final con el tope de SV-5 (D-212(4)): `min(finalDp, factor × baseSp)`, en dp.
 * [baseSp]: tamaño del estilo sin escala (p. ej. 19,8). [finalDp]: `fontSize.toDp()` con la escala de Android,
 * también no lineal. (19,8; 33,6) → 29,7; (25,2; 36,4) → 36,4; (19,8; 39,6) → 29,7; (10,8; 21,6) → 16,2.
 */
internal fun tamanoConTope(baseSp: Float, finalDp: Float, factor: Float = FACTOR_TOPE_TITULOS): Float =
    minOf(finalDp, factor * baseSp)

/**
 * El estilo con el tope de SV-5 en [densidad]. Si `fontSize.toDp()` supera `factor × fontSize`, `fontSize` pasa a
 * `(factor × base).dp.toSp()`, y la interlínea y el espaciado entre letras pasan a em, en proporción
 * (`conMedidasProporcionales`). Si no, devuelve el mismo estilo.
 */
internal fun TextStyle.conTope(densidad: Density, factor: Float = FACTOR_TOPE_TITULOS): TextStyle {
    if (!fontSize.isSp) return this
    val base = fontSize.value
    val final = with(densidad) { fontSize.toDp().value }
    val tope = tamanoConTope(base, final, factor)
    if (tope >= final) return this
    // Primero las medidas en em, con el tamaño de base; luego el tamaño con su tope (D-212(4)).
    return conMedidasProporcionales().copy(fontSize = with(densidad) { tope.dp.toSp() })
}

/**
 * La tipografía con [conTope] en `titleLarge` (H3), `headlineSmall`, `headlineMedium`, `headlineLarge`,
 * `displaySmall`, `displayMedium` y `displayLarge`. El resto, sin cambios (F012 «Estilos sin tope»).
 */
internal fun Typography.conTopes(densidad: Density): Typography = copy(
    displayLarge = displayLarge.conTope(densidad), displayMedium = displayMedium.conTope(densidad),
    displaySmall = displaySmall.conTope(densidad),
    headlineLarge = headlineLarge.conTope(densidad), headlineMedium = headlineMedium.conTope(densidad),
    headlineSmall = headlineSmall.conTope(densidad),
    titleLarge = titleLarge.conTope(densidad),
)

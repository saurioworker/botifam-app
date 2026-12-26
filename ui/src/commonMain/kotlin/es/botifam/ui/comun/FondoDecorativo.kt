package es.botifam.ui.comun

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/*
 * Fondo decorativo (F013, D-181, D-182, D-183, D-184, UX-00c): motivos tenues de línea, en tres planos de
 * profundidad, detrás de las listas de Hoy, Tratamientos, Botiquín y Más, y de «Idioma y apariencia» y «Acerca de».
 */

/**
 * Si el fondo decorativo está activo en la pantalla que se está componiendo. Lo provee [FondoDecorativo] a su contenido,
 * y lo leen las hojas a pantalla completa para llevar también el fondo (D-214(1)).
 */
val LocalFondoActivo = compositionLocalOf { false }

/**
 * Plano de profundidad de los motivos del fondo (D-181(4), D-183(4)). [factorOpacidad] multiplica la opacidad de los
 * cercanos; [trazo] es el grosor del trazo, uniforme dentro de cada motivo y algo mayor en los cercanos.
 */
enum class PlanoFondo(val factorOpacidad: Float, val trazo: Dp) {
    Cercano(1f, 2.dp),
    Medio(0.7f, 1.dp),
    Lejano(0.45f, 1.dp),
}

/**
 * Opacidad de los motivos cercanos en el tema claro: 15 %, un nivel más que el 11 % de D-184(1), a petición del
 * usuario (D-196(11); D-183(4)). El texto gris sigue en 4,62:1 sobre el motivo más marcado (UX-26).
 */
const val OPACIDAD_FONDO_CLARO: Float = 0.15f

/** Lo mismo en el tema oscuro: 13 %, antes 9 % (D-196(11), D-183(4)). */
const val OPACIDAD_FONDO_OSCURO: Float = 0.13f

/**
 * Opacidad de los motivos de [plano]: la de los cercanos del tema ([OPACIDAD_FONDO_OSCURO] si [oscuro], si no
 * [OPACIDAD_FONDO_CLARO]; con letra grande, [escala] ≥ 1,5, [OPACIDAD_FONDO_OSCURO_LETRA_GRANDE] u
 * [OPACIDAD_FONDO_CLARO_LETRA_GRANDE], SV-8) por [PlanoFondo.factorOpacidad] (D-183(4)).
 */
fun opacidadFondo(plano: PlanoFondo, oscuro: Boolean, escala: Float = 1f): Float {
    val cercano = if (esLetraGrande(escala)) {
        if (oscuro) OPACIDAD_FONDO_OSCURO_LETRA_GRANDE else OPACIDAD_FONDO_CLARO_LETRA_GRANDE
    } else {
        if (oscuro) OPACIDAD_FONDO_OSCURO else OPACIDAD_FONDO_CLARO
    }
    return cercano * plano.factorOpacidad
}

/** Opacidad de los cercanos con letra grande, tema claro (SV-8, D-208(8)). */
const val OPACIDAD_FONDO_CLARO_LETRA_GRANDE: Float = 0.11f

/** Lo mismo en tema oscuro (SV-8). */
const val OPACIDAD_FONDO_OSCURO_LETRA_GRANDE: Float = 0.09f

/**
 * Fondo decorativo de las pestañas, «Idioma y apariencia», «Acerca de», las pantallas abiertas con «‹», los formularios,
 * Limpieza y las hojas a pantalla completa (F013, D-184(2), D-196(10), D-214, UX-00c): la baldosa de `fondo.excalidraw` repetida, en `outline`, detrás de
 * [contenido], quieta y sin semántica. Con [activo] falso solo se muestra [contenido], sobre el fondo liso. Provee
 * [LocalFondoActivo] a [contenido].
 */
@Composable
fun FondoDecorativo(activo: Boolean, modifier: Modifier = Modifier, contenido: @Composable () -> Unit) {
    Box(modifier.fillMaxSize()) {
        if (activo) {
            val color = MaterialTheme.colorScheme.outline
            val oscuro = isSystemInDarkTheme()
            // Con letra grande, más tenue (SV-8, D-208(8)).
            val escalaLetra = LocalDensity.current.fontScale
            // Hermano anterior del contenido, fuera de la lista: no se desplaza. Un Spacer que solo dibuja no tiene
            // semántica, así que TalkBack no lo anuncia ni le da el foco (UX-29, D-182(5)). graphicsLayer le da su
            // propia capa: al desplazar la lista no se vuelve a grabar su dibujo.
            Spacer(
                Modifier.matchParentSize().clipToBounds().graphicsLayer().drawWithCache {
                    // En dp: la baldosa no se estira con el ancho ni crece con la letra; se ancla arriba a la izquierda.
                    val escala = Matrix().apply { scale(density, density) }
                    val planos = PlanoFondo.entries.map { plano ->
                        val camino = PathParser().parsePathString(BaldosaFondo.trazado(plano)).toPath()
                        camino.transform(escala)
                        Triple(
                            camino,
                            opacidadFondo(plano, oscuro, escalaLetra),
                            Stroke(width = plano.trazo.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    val ancho = BaldosaFondo.ANCHO * density
                    val alto = BaldosaFondo.ALTO * density
                    val columnas = ceil(size.width / ancho).toInt().coerceAtLeast(1)
                    val filas = ceil(size.height / alto).toInt().coerceAtLeast(1)
                    onDrawBehind {
                        // Ningún motivo sale de su baldosa: se colocan una junto a otra, sin costuras (D-183(4)).
                        for (fila in 0 until filas) for (columna in 0 until columnas) {
                            translate(columna * ancho, fila * alto) {
                                for ((camino, alfa, trazo) in planos) drawPath(camino, color, alpha = alfa, style = trazo)
                            }
                        }
                    }
                },
            )
        }
        CompositionLocalProvider(LocalFondoActivo provides activo, content = contenido)
    }
}

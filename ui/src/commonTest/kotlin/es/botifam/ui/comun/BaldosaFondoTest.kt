package es.botifam.ui.comun

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests de diseño interno de la baldosa generada desde `fondo.excalidraw` (D-182(3), D-183(4)). */
class BaldosaFondoTest {
    private fun nodos(plano: PlanoFondo) = PathParser().parsePathString(BaldosaFondo.trazado(plano)).toNodes()

    @Test
    fun cadaPlanoSeAnalizaYNoEstaVacio() {
        for (plano in PlanoFondo.entries) assertTrue(nodos(plano).isNotEmpty(), "plano $plano")
    }

    /** Un subtrazado por elemento de la sección 3 del wireframe. */
    @Test
    fun cadaPlanoTieneUnSubtrazadoPorElementoDelWireframe() {
        val esperados = mapOf(PlanoFondo.Cercano to 33, PlanoFondo.Medio to 51, PlanoFondo.Lejano to 74)
        for ((plano, n) in esperados) {
            assertEquals(n, nodos(plano).count { it is PathNode.MoveTo }, "plano $plano")
        }
    }

    /** Ningún punto sale de la baldosa: así se repite sin recortar cada una y sin costuras. */
    @Test
    fun todosLosPuntosQuedanDentroDeLaBaldosa() {
        for (plano in PlanoFondo.entries) {
            val nodos = nodos(plano)
            // El generador solo escribe órdenes absolutas.
            assertTrue(nodos.all { it is PathNode.MoveTo || it is PathNode.LineTo || it is PathNode.CurveTo || it is PathNode.ArcTo })
            for (nodo in nodos) {
                val puntos = when (nodo) {
                    is PathNode.MoveTo -> listOf(nodo.x to nodo.y)
                    is PathNode.LineTo -> listOf(nodo.x to nodo.y)
                    is PathNode.CurveTo -> listOf(nodo.x1 to nodo.y1, nodo.x2 to nodo.y2, nodo.x3 to nodo.y3)
                    is PathNode.ArcTo -> listOf(nodo.arcStartX to nodo.arcStartY)
                    else -> emptyList()
                }
                for ((x, y) in puntos) {
                    assertTrue(x in 0f..BaldosaFondo.ANCHO && y in 0f..BaldosaFondo.ALTO, "plano $plano: ($x, $y)")
                }
            }
        }
    }

    /** Los arcos son círculos completos: su radio no los saca de la baldosa. */
    @Test
    fun losCirculosQuedanDentroDeLaBaldosa() {
        for (plano in PlanoFondo.entries) {
            val nodos = nodos(plano)
            nodos.forEachIndexed { i, nodo ->
                if (nodo is PathNode.MoveTo && nodos.getOrNull(i + 1) is PathNode.ArcTo) {
                    val r = (nodos[i + 1] as PathNode.ArcTo).horizontalEllipseRadius
                    val cx = nodo.x + r
                    assertTrue(nodo.x >= 0f && cx + r <= BaldosaFondo.ANCHO, "plano $plano: x ${nodo.x}, r $r")
                    assertTrue(nodo.y - r >= 0f && nodo.y + r <= BaldosaFondo.ALTO, "plano $plano: y ${nodo.y}, r $r")
                }
            }
        }
    }
}

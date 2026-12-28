package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas del componente `FilaNavegable` (`comun/Componentes.kt`) para el rol de botón (D-232), con la técnica
 * de lectura de fuentes de [FuentesDePrueba]: no hay `compose-ui-test` en `:ui`. Lo que anuncia TalkBack se comprueba
 * en el móvil (spec.md del ciclo 2026-12-UI-rol-boton-filas).
 */
class FilaNavegableReglasTest {
    private val componentes by lazy { FuentesDePrueba.leer("comun/Componentes.kt") }

    /** Lista de parámetros (entre los paréntesis de la definición) de `fun FilaNavegable(`. */
    private fun parametrosFilaNavegable(): String {
        val m = Regex("""\bfun\s+FilaNavegable\s*\(""").find(componentes) ?: throw AssertionError("No se encuentra fun FilaNavegable")
        var nivel = 0
        for (i in m.range.last until componentes.length) {
            when (componentes[i]) {
                '(' -> nivel++
                ')' -> { nivel--; if (nivel == 0) return componentes.substring(m.range.last + 1, i) }
            }
        }
        throw AssertionError("Sin cierre para los parámetros de FilaNavegable")
    }

    /**
     * También D-232(1), UX-29. Una fila navegable con acción se anuncia como botón sin indicarlo quien la usa: el
     * parámetro `rol` de `FilaNavegable` vale `Role.Button` por defecto.
     */
    @Test
    fun d232_filaNavegableTieneRolDeBotonPorDefecto() {
        val parametros = parametrosFilaNavegable()
        assertTrue(
            Regex("""(?<![\w.])rol\s*:\s*Role\??\s*=\s*Role\.Button\b""").containsMatchIn(parametros),
            "El parámetro rol de FilaNavegable no tiene Role.Button por defecto:\n$parametros",
        )
    }

    /**
     * D-232(3). Una fila sin acción no cambia: no es pulsable ni tiene rol. En el cuerpo de `FilaNavegable`, el único
     * `clickable` (el que lleva el rol) se aplica solo si `alPulsar != null`, y no hay otra forma de hacerla pulsable ni
     * de darle rol (`selectable`, `toggleable`, `semantics`).
     */
    @Test
    fun d232_filaNavegableSinAccionNoEsPulsable() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(componentes, "FilaNavegable")
        assertEquals(1, Regex("""\.clickable\s*\(""").findAll(cuerpo).count(), "Se espera un único clickable en FilaNavegable:\n$cuerpo")
        assertTrue(
            Regex("""if\s*\(\s*alPulsar\s*!=\s*null\s*\)\s*\w+\s*\.clickable\s*\(""").containsMatchIn(cuerpo),
            "El clickable de FilaNavegable no está condicionado a alPulsar != null:\n$cuerpo",
        )
        for (otro in listOf("selectable", "toggleable", "semantics", "combinedClickable", "pointerInput")) {
            assertFalse(Regex("""(?<![\w])$otro\s*[({]""").containsMatchIn(cuerpo), "FilaNavegable usa $otro fuera de la rama con acción:\n$cuerpo")
        }
    }
}

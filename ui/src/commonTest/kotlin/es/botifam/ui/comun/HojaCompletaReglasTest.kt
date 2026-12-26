package es.botifam.ui.comun

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas del color de los iconos de las barras del sistema sobre las hojas a pantalla completa (SV-7,
 * D-208(7), D-209(3)(4), UX-26): oscuros en tema claro y claros en tema oscuro, sobre el fondo de la hoja (`surface`).
 */
class HojaCompletaReglasTest {

    /** También D-209(3)(4), UX-26, #45: sobre el fondo claro (`ColoresClaros.surface`), los iconos van oscuros. */
    @Test
    fun d208_sobreElFondoClaroLosIconosDeLasBarrasVanOscuros() {
        assertTrue(iconosOscurosSobre(ColoresClaros.surface))
    }

    /** También D-209(3)(4), UX-26: sobre el fondo oscuro (`ColoresOscuros.surface`), los iconos van claros. */
    @Test
    fun d208_sobreElFondoOscuroLosIconosDeLasBarrasVanClaros() {
        assertFalse(iconosOscurosSobre(ColoresOscuros.surface))
    }
}

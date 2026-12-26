package es.botifam.ui.preferencias

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas del tamaño de letra de la app (F012, D-179): escala = máx(sistema, mín(sistema × nivel, 2)).
 * Los resultados no exactos se comparan con una tolerancia de 0,001; con «Normal» y en el tope, de forma exacta.
 */
class TamanoLetraReglasTest {
    private val tolerancia = 0.001f

    /** D-179: niveles «Normal» ×1, «Grande» ×1,15 y «Muy grande» ×1,3, en ese orden; tope 2. */
    @Test
    fun f012_losNivelesTienenSusFactoresYNormalEsElPrimero() {
        assertEquals(listOf(TamanoLetra.Normal, TamanoLetra.Grande, TamanoLetra.MuyGrande), TamanoLetra.entries)
        assertEquals(1f, TamanoLetra.Normal.factor)
        assertEquals(1.15f, TamanoLetra.Grande.factor)
        assertEquals(1.3f, TamanoLetra.MuyGrande.factor)
        assertEquals(2f, ESCALA_MAXIMA_LETRA)
    }

    /** También D-179. Escenario «Tamaño por defecto» de F012: sin nada guardado, «Normal». */
    @Test
    fun f012_sinTamanoGuardadoElNivelEsNormal() {
        assertEquals(TamanoLetra.Normal, TamanoLetra.desdeClave(null))
    }

    /** También D-179. Escenario «Tamaño por defecto» de F012: un valor guardado no reconocido se trata como «Normal». */
    @Test
    fun f012_unaClaveDesconocidaDaNormal() {
        assertEquals(TamanoLetra.Normal, TamanoLetra.desdeClave("x"))
        assertEquals(TamanoLetra.Normal, TamanoLetra.desdeClave(""))
        assertEquals(TamanoLetra.Normal, TamanoLetra.desdeClave("muygrande"))
    }

    /** También D-179. Escenario «La preferencia se conserva» de F012. */
    @Test
    fun f012_cadaNivelSeRecuperaDeSuClave() {
        for (nivel in TamanoLetra.entries) {
            assertEquals(nivel, TamanoLetra.desdeClave(nivel.name), "nivel $nivel")
        }
    }

    /** También D-179. Escenarios «Tamaño por defecto» y «Volver a «Normal»» de F012: con «Normal», la escala del sistema. */
    @Test
    fun f012_conNormalLaEscalaEsExactamenteLaDelSistema() {
        for (sistema in listOf(0.85f, 1f, 1.3f, 2f)) {
            assertEquals(sistema, escalaLetra(sistema, TamanoLetra.Normal), "sistema $sistema")
        }
    }

    /** También D-179. Escenario «Elegir «Muy grande»» de F012: sistema al 100 % → 130 %. */
    @Test
    fun f012_muyGrandeConElSistemaAl100DaEl130() {
        assertEquals(1.3f, escalaLetra(1f, TamanoLetra.MuyGrande), tolerancia)
    }

    /**
     * También D-179. Escenarios «“Grande” con la letra del sistema al 130 %» y «Cambiar la letra del sistema con la
     * app abierta» de F012: 130 % → 149,5 %.
     */
    @Test
    fun f012_grandeConElSistemaAl130DaEl149coma5() {
        assertEquals(1.495f, escalaLetra(1.3f, TamanoLetra.Grande), tolerancia)
    }

    /** También D-179. Escenario «Tope de la escala» de F012: sistema al 200 % con «Muy grande» sigue al 200 %. */
    @Test
    fun f012_muyGrandeConElSistemaAl200SigueEnElTope() {
        assertEquals(2f, escalaLetra(2f, TamanoLetra.MuyGrande))
    }

    /** También D-179. Escenario «Tope de la escala» de F012: con el sistema al 200 %, los tres niveles se ven igual. */
    @Test
    fun f012_conElSistemaAl200LosTresNivelesDanLaMismaEscala() {
        for (nivel in TamanoLetra.entries) {
            assertEquals(2f, escalaLetra(2f, nivel), "nivel $nivel")
        }
    }

    /** También D-179. Escenario «Tope con la letra del sistema por debajo del 200 %» de F012: 180 % × 1,15 → 200 %. */
    @Test
    fun f012_grandeConElSistemaAl180SeLimitaAl200() {
        assertEquals(2f, escalaLetra(1.8f, TamanoLetra.Grande))
    }

    /** También D-179. Escenario «Letra del sistema por debajo del 100 %» de F012: 85 % × 1,3 → 110,5 %. */
    @Test
    fun f012_muyGrandeConElSistemaAl85DaEl110coma5() {
        assertEquals(1.105f, escalaLetra(0.85f, TamanoLetra.MuyGrande), tolerancia)
    }

    /** También D-179. Escenario «Escala del sistema mayor que el tope» de F012: se sigue la del sistema. */
    @Test
    fun f012_conElSistemaPorEncimaDelTopeSeSigueLaDelSistema() {
        assertEquals(2.5f, escalaLetra(2.5f, TamanoLetra.Normal))
        assertEquals(2.5f, escalaLetra(2.5f, TamanoLetra.MuyGrande))
    }

    /** También D-179: la escala nunca baja de la del sistema, para ningún nivel (0,85 a 3). */
    @Test
    fun f012_laEscalaNuncaBajaDeLaDelSistema() {
        for (sistema in escalasDePrueba) {
            for (nivel in TamanoLetra.entries) {
                val escala = escalaLetra(sistema, nivel)
                assertTrue(escala >= sistema, "sistema $sistema, nivel $nivel: $escala")
            }
        }
    }

    /** También D-179: con el sistema hasta 200 %, la escala no pasa de 2, para ningún nivel. */
    @Test
    fun f012_conElSistemaHasta200LaEscalaNoPasaDelTope() {
        for (sistema in escalasDePrueba.filter { it <= 2f }) {
            for (nivel in TamanoLetra.entries) {
                val escala = escalaLetra(sistema, nivel)
                assertTrue(escala <= ESCALA_MAXIMA_LETRA, "sistema $sistema, nivel $nivel: $escala")
            }
        }
    }

    private val escalasDePrueba = listOf(0.85f, 0.9f, 1f, 1.15f, 1.3f, 1.5f, 1.7f, 1.8f, 2f, 2.5f, 3f)
}

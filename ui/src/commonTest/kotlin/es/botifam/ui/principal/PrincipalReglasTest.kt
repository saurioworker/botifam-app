package es.botifam.ui.principal

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests de reglas del tamaño común de las etiquetas de la barra inferior (D-207, D-210, UX-35), con los escenarios
 * «Barra inferior, …» de F012. Todos los tamaños son finales, ya con la escala aplicada (D-210(4)). Los anchos por sp son
 * los del ejemplo común de F012: «Hoy» 2,0; «Tratamientos» 6,5; «Botiquín» 4,5; «Más» 2,2. Una etiqueta cabe si
 * `anchoPorSp × tamaño ≤ anchoDisponible`. Los resultados se comparan con tolerancia de coma flotante.
 */
class PrincipalReglasTest {
    private val anchosEjemplo = listOf(2.0f, 6.5f, 4.5f, 2.2f)
    private val tolerancia = 1e-4f

    /** Escenario «Barra inferior, caben con el tamaño de partida» de F012: 10,8 × 6,5 = 70,2 ≤ 80. */
    @Test
    fun d210_cabenConElTamanoDePartida() {
        assertEquals(10.8f, tamanoEtiquetasBarra(partida = 10.8f, anchosPorSp = anchosEjemplo, anchoDisponible = 80f), tolerancia)
    }

    /** También D-208(6), D-210(4). Escenario «Barra inferior, el tamaño de partida no pasa del tope» de F012. */
    @Test
    fun d207_elTamanoDePartidaNoPasaDelTope() {
        assertEquals(14f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = anchosEjemplo, anchoDisponible = 100f), tolerancia)
    }

    /**
     * También D-207(1), D-210(5). Escenario «Barra inferior, tamaño común cuando una no cabe» de F012:
     * 12,5 × 6,5 = 81,25 no cabe; 12,25 × 6,5 = 79,625 cabe.
     */
    @Test
    fun d210_tamanoComunCuandoUnaNoCabe() {
        assertEquals(12.25f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = anchosEjemplo, anchoDisponible = 80f), tolerancia)
    }

    /**
     * También D-210(5). Escenario «Barra inferior, baja en pasos desde un tamaño de partida fuera de la rejilla» de F012:
     * 10,8 × 6,5 = 70,2 no cabe; 10,55 × 6,5 = 68,575 cabe.
     */
    @Test
    fun d210_bajaEnPasosDesdeUnaPartidaFueraDeLaRejilla() {
        assertEquals(10.55f, tamanoEtiquetasBarra(partida = 10.8f, anchosPorSp = anchosEjemplo, anchoDisponible = 70f), tolerancia)
    }

    /**
     * También D-207(3), D-210(3). Escenario «Barra inferior, baja del mínimo si ni con él caben» de F012:
     * 9,25 × 6,5 = 60,125 no cabe; 9 × 6,5 = 58,5 cabe.
     */
    @Test
    fun d210_bajaDelMinimoSiNiConElCaben() {
        assertEquals(9f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = anchosEjemplo, anchoDisponible = 60f), tolerancia)
    }

    /** Escenario «Barra inferior, la letra pequeña del sistema no se sube al mínimo» de F012: 9,18 se queda en 9,18. */
    @Test
    fun d210_laLetraPequenaDelSistemaNoSeSubeAlMinimo() {
        assertEquals(9.18f, tamanoEtiquetasBarra(partida = 9.18f, anchosPorSp = anchosEjemplo, anchoDisponible = 80f), tolerancia)
    }

    /** También D-207(1), F012 («ancho por sp × tamaño ≤ ancho disponible»): una etiqueta que ocupa justo el ancho cabe. */
    @Test
    fun d210_unaEtiquetaQueOcupaJustoElAnchoCabe() {
        assertEquals(10f, tamanoEtiquetasBarra(partida = 10f, anchosPorSp = anchosEjemplo, anchoDisponible = 65f), tolerancia)
    }

    /**
     * También D-207(3), D-210(3). Sin suelo y con fin definido (plan.md): si no cabe ningún tamaño, el cálculo termina
     * en el último candidato positivo de la rejilla que baja desde el tope: 14 − 55 × 0,25 = 0,25.
     */
    @Test
    fun d210_sinAnchoDisponibleTerminaEnElUltimoTamanoPositivoDesdeElTope() {
        assertEquals(0.25f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = anchosEjemplo, anchoDisponible = 0f), tolerancia)
    }

    /**
     * También D-210(5)(6), plan.md: desde una partida fuera de la rejilla, el último candidato positivo es
     * 10,8 − 43 × 0,25 = 0,05.
     */
    @Test
    fun d210_sinAnchoDisponibleTerminaEnElUltimoTamanoPositivoDesdeLaPartida() {
        assertEquals(0.05f, tamanoEtiquetasBarra(partida = 10.8f, anchosPorSp = anchosEjemplo, anchoDisponible = 0f), tolerancia)
    }

    /** También D-210(1)(5): tope inicial de 14 sp, mínimo de 10 sp y paso de 0,25 sp. */
    @Test
    fun d208_topeMinimoYPasoDeLasEtiquetasDeLaBarra() {
        assertEquals(14f, TOPE_ETIQUETA_BARRA_SP)
        assertEquals(10f, MINIMO_ETIQUETA_BARRA_SP)
        assertEquals(0.25f, PASO_ETIQUETA_BARRA_SP)
    }
}

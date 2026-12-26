package es.botifam.ui.comun

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas de las piezas comunes con letra grande (D-208(3), D-212(2)(3), D-213; sistema-visual §4.1, §5.1):
 * el tamaño de los iconos que acompañan a un texto (SV-3), «caben juntos» en una línea y el espaciado que cede. Los
 * tamaños y anchos son `Float` en dp, ya finales; los iconos se comparan con una tolerancia de 0,001.
 */
class ComponentesReglasTest {
    private val tolerancia = 0.001f

    // ---------- SV-3: icono que acompaña a un texto ----------

    /**
     * También D-212(3), §5.1. Escenario «Icono con letra normal» de F012: con escala 1 un icono de 14 dp mide 14 dp,
     * aunque 1,25 veces su letra (labelLarge, 12,6 dp) sea mayor.
     */
    @Test
    fun f012_conLetraNormalElIconoConservaSuTamanoDeHoy() {
        assertEquals(14f, tamanoIcono(hoy = 14f, letraPrimeraLinea = 12.6f, escala = 1f), tolerancia)
    }

    /** También D-208(3), D-212(3). Escenario «Icono con letra máxima» de F012: 1,25 × 24,6 = 30,75 → 31 dp. */
    @Test
    fun f012_conLetraMaximaElIconoMide1coma25VecesSuLetraRedondeado() {
        assertEquals(31f, tamanoIcono(hoy = 14f, letraPrimeraLinea = 24.6f, escala = 2f), tolerancia)
    }

    /** También D-212(3). Escenario «Icono que no baja de su tamaño de hoy» de F012: 1,25 × 14,5 = 18,1 < 20 → 20 dp. */
    @Test
    fun f012_elIconoNoBajaDeSuTamanoDeHoy() {
        assertEquals(20f, tamanoIcono(hoy = 20f, letraPrimeraLinea = 14.5f, escala = 1.15f), tolerancia)
    }

    /** También D-212(3), §5.1. Escenario «Icono con redondeo hacia arriba» de F012: 1,25 × 14 = 17,5 → 18 dp. */
    @Test
    fun f012_elIconoRedondeaLaMitadHaciaArriba() {
        assertEquals(18f, tamanoIcono(hoy = 16f, letraPrimeraLinea = 14f, escala = 1.15f), tolerancia)
    }

    /** También D-212(3). Escenario «Icono con letra del sistema pequeña» de F012: con escala 0,85 un icono de 16 dp mide 16 dp. */
    @Test
    fun f012_conLetraDelSistemaPequenaElIconoConservaSuTamanoDeHoy() {
        assertEquals(16f, tamanoIcono(hoy = 16f, letraPrimeraLinea = 12.6f * 0.85f, escala = 0.85f), tolerancia)
    }

    /**
     * También D-212(1)(3), H3, §8. Escenario «Icono junto a un título con tope» de F012: la campana de P21 (28 dp hoy)
     * junto a `titleLarge` dibujado a 29,7 dp por su tope mide 1,25 × 29,7 = 37,125 → 37 dp.
     */
    @Test
    fun f012_elIconoJuntoAUnTituloConTopeCreceConElTamanoDibujado() {
        assertEquals(37f, tamanoIcono(hoy = 28f, letraPrimeraLinea = 29.7f, escala = 2f), tolerancia)
    }

    // ---------- D-213: caben juntos en una línea ----------

    /** También D-213. Escenario «Lo que ocupa justo el ancho cabe» de F012: 150 + 8 + 90 = 248 en 248 dp caben. */
    @Test
    fun f012_loQueOcupaJustoElAnchoCabe() {
        assertTrue(cabenJuntos(listOf(150f, 90f), separacion = 8f, disponible = 248f))
    }

    /** También D-213(2), D-211. Escenario «Recuento junto al título de sección» de F006: 200 + 8 + 80 = 288 en 320 dp. */
    @Test
    fun f006_elRecuentoVaJuntoAlTituloSiCaben() {
        assertTrue(cabenJuntos(listOf(200f, 80f), separacion = 8f, disponible = 320f))
    }

    /** También D-213(2), D-211. Escenario «Recuento debajo del título de sección» de F006: 240 + 8 + 80 = 328 > 320 dp. */
    @Test
    fun f006_elRecuentoVaDebajoDelTituloSiNoCaben() {
        assertFalse(cabenJuntos(listOf(240f, 80f), separacion = 8f, disponible = 320f))
    }

    /** También D-213(4). Escenario «Estado y hora prevista en una línea» de F011: la línea mide 230 dp en 230 dp, cabe. */
    @Test
    fun f011_elEstadoYLaHoraPrevistaVanEnUnaLineaSiCaben() {
        assertTrue(cabenJuntos(listOf(230f), separacion = 0f, disponible = 230f))
    }

    /** También D-213(4). Escenario «Hora prevista en la línea siguiente» de F011: la línea mide 260 dp en 230 dp, no cabe. */
    @Test
    fun f011_laHoraPrevistaPasaALaLineaSiguienteSiNoCabe() {
        assertFalse(cabenJuntos(listOf(260f), separacion = 0f, disponible = 230f))
    }

    // ---------- §4.1: espaciado que cede con letra grande ----------

    /** También D-212(2), §4.1. Escenario «Espaciado de las cabeceras de sección» de F012: con escala 1,3, 20 dp arriba y 10 abajo. */
    @Test
    fun f012_conEscala1coma3LasCabecerasDeSeccionConservanSuMargen() {
        val e = espaciado(1.3f)
        assertEquals(20.dp, e.cabeceraSeccionArriba)
        assertEquals(10.dp, e.cabeceraSeccionAbajo)
    }

    /** También D-212(2), §4.1. Escenario «Espaciado de las cabeceras de sección» de F012: con escala 1,5, 12 dp arriba y 8 abajo. */
    @Test
    fun f012_conEscala1coma5LasCabecerasDeSeccionCedenMargen() {
        val e = espaciado(1.5f)
        assertEquals(12.dp, e.cabeceraSeccionArriba)
        assertEquals(8.dp, e.cabeceraSeccionAbajo)
    }

    /**
     * También D-211(5), D-212(2), §4.1. Escenario «Espaciado de Hoy con letra grande» de F006, con escala 1,3: aviso de
     * tomas sin resolver con 16 dp de margen superior, 14 de relleno vertical y 12 entre icono, texto y ›; tarjeta de
     * atención con 16 de relleno vertical y 14 entre bloques.
     */
    @Test
    fun f006_conEscala1coma3HoyConservaSuEspaciado() {
        val e = espaciado(1.3f)
        assertEquals(16.dp, e.avisoSinResolverArriba)
        assertEquals(14.dp, e.avisoSinResolverVertical)
        assertEquals(12.dp, e.avisoSinResolverHueco)
        assertEquals(16.dp, e.atencionVertical)
        assertEquals(14.dp, e.atencionEntreBloques)
    }

    /**
     * También D-211(5), D-212(2), §4.1. Escenario «Espaciado de Hoy con letra grande» de F006, con escala 1,5: aviso con
     * 12 dp de margen superior, 10 de relleno vertical y 8 entre icono, texto y ›; tarjeta de atención con 12 de relleno
     * vertical y 10 entre bloques.
     */
    @Test
    fun f006_conEscala1coma5HoyCedeEspaciado() {
        val e = espaciado(1.5f)
        assertEquals(12.dp, e.avisoSinResolverArriba)
        assertEquals(10.dp, e.avisoSinResolverVertical)
        assertEquals(8.dp, e.avisoSinResolverHueco)
        assertEquals(12.dp, e.atencionVertical)
        assertEquals(10.dp, e.atencionEntreBloques)
    }

    // ---------- D-213(7): el icono no deja sin caber una palabra (corrección 2) ----------

    /**
     * También D-213(7), D-212(3), UX-28. Escenario «Icono que no deja caber una palabra» de F012: con escala 2, un icono
     * de 14 dp (31 con SV-3), 8 dp de hueco, una palabra de 170 dp y 205 dp de línea: 31 + 8 + 170 = 209 > 205 → 14 dp.
     */
    @Test
    fun f012_elIconoConservaSuTamanoDeHoySiConSv3NoCabeUnaPalabra() {
        assertEquals(14f, tamanoIconoSinPartir(hoy = 14f, sv3 = 31f, hueco = 8f, palabraMasLarga = 170f, disponible = 205f), tolerancia)
    }

    /**
     * También D-213(7), D-212(3). Escenario «Icono con SV-3 cuando la palabra cabe» de F012: palabra de 160 dp en 205 dp:
     * 31 + 8 + 160 = 199 ≤ 205 → 31 dp.
     */
    @Test
    fun f012_elIconoMideSv3SiLaPalabraCabe() {
        assertEquals(31f, tamanoIconoSinPartir(hoy = 14f, sv3 = 31f, hueco = 8f, palabraMasLarga = 160f, disponible = 205f), tolerancia)
    }

    /**
     * También D-213(7), D-213 («no caben juntos»: la suma supera el ancho). Escenario «Lo que ocupa justo el ancho cabe»
     * de F012 aplicado al icono: 31 + 8 + 166 = 205 = 205 → cabe, 31 dp.
     */
    @Test
    fun f012_conSv3LaPalabraQueOcupaJustoElAnchoCabe() {
        assertEquals(31f, tamanoIconoSinPartir(hoy = 14f, sv3 = 31f, hueco = 8f, palabraMasLarga = 166f, disponible = 205f), tolerancia)
    }

    /**
     * También D-213(7) («si tampoco así cabe, se queda el de hoy»). Escenario «Icono que no deja caber una palabra» de
     * F012, caso límite: palabra de 200 dp en 205 dp; ni con 14 dp cabe (14 + 8 + 200 = 222) → 14 dp, nunca menos.
     */
    @Test
    fun f012_elIconoSeQuedaConSuTamanoDeHoyAunqueTampocoAsiQuepaLaPalabra() {
        assertEquals(14f, tamanoIconoSinPartir(hoy = 14f, sv3 = 31f, hueco = 8f, palabraMasLarga = 200f, disponible = 205f), tolerancia)
    }

    /**
     * También D-213(7), D-212(3). Escenario «Icono con letra normal» de F012: con escala ≤ 1 el tamaño de SV-3 es el de
     * hoy (14 dp); aunque la palabra no quepa, el icono sigue midiendo 14 dp: nada cambia con letra normal.
     */
    @Test
    fun f012_conLetraNormalLaExcepcionNoCambiaElIcono() {
        assertEquals(14f, tamanoIconoSinPartir(hoy = 14f, sv3 = 14f, hueco = 8f, palabraMasLarga = 300f, disponible = 205f), tolerancia)
    }
}

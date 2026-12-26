package es.botifam.ui.hoy

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** D-200(2): «Activar» pasa a su propia fila solo si alguna palabra del aviso no cabe entera junto al icono y al botón. */
class AvisoPermisoReglasTest {
    // Ancho del aviso, icono con su separación y «Activar» con su margen, en píxeles.
    private val ancho = 900
    private val icono = 96
    private val boton = 300

    @Test
    fun activarSigueEnLaFilaSiLaPalabraMasLargaCabe() {
        assertFalse(activarEnSuFila(ancho, icono, palabraMasLarga = 400, anchoBoton = boton))
    }

    @Test
    fun activarSigueEnLaFilaSiLaPalabraMasLargaCabeJusta() {
        assertFalse(activarEnSuFila(ancho, icono, palabraMasLarga = ancho - icono - boton, anchoBoton = boton))
    }

    @Test
    fun activarPasaASuFilaSiLaPalabraMasLargaNoCabe() {
        assertTrue(activarEnSuFila(ancho, icono, palabraMasLarga = ancho - icono - boton + 1, anchoBoton = boton))
    }

    /** El caso del móvil: «Muy grande» al 200 % deja al texto menos ancho que «Notificaciones». */
    @Test
    fun conLetraMuyGrandeYUnBotonAnchoPasaASuFila() {
        assertTrue(activarEnSuFila(anchoTotal = 918, anchoIcono = 96, palabraMasLarga = 460, anchoBoton = 450))
    }
}

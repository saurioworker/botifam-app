package es.botifam.ui.hoy

import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.hoy.FilasDePrueba.fila
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests de reglas del reparto de Hoy en secciones y su resumen (BR-076, D-124, D-139). */
class SeccionesHoyReglasTest {
    private val atrasada = fila(15, 8, EstadoToma.Pendiente, atrasada = true)
    private val realizada = fila(15, 9, EstadoToma.Realizada)
    private val omitida = fila(15, 10, EstadoToma.Omitida)
    private val proxima = fila(15, 22, EstadoToma.Pendiente)
    private val filas = listOf(atrasada, realizada, omitida, proxima)

    /** También D-124, D-139. */
    @Test
    fun br076_lasAtrasadasPendientesPidenAtencionYElRestoSigueEnSuOrden() {
        val s = seccionesHoy(filas, esHoy = true)
        assertEquals(listOf(atrasada), s.atencion)
        // Lo pendiente que aún no ha llegado y lo ya registrado van aparte (D-139).
        assertEquals(listOf(proxima), s.proximas)
        assertEquals(listOf(realizada, omitida), s.registradas)
    }

    /** También D-139. */
    @Test
    fun br076_unaResueltaAtrasadaNoPideAtencionYMananaNoTieneSeccionDeAtencion() {
        val resueltaTarde = fila(15, 7, EstadoToma.Realizada, atrasada = true)
        assertEquals(emptyList(), seccionesHoy(listOf(resueltaTarde), esHoy = true).atencion)
        assertEquals(listOf(resueltaTarde), seccionesHoy(listOf(resueltaTarde), esHoy = true).registradas)
        val manana = seccionesHoy(filas, esHoy = false)
        assertEquals(filas, manana.proximas)
        assertEquals(emptyList(), manana.atencion + manana.registradas)
    }

    /** D-139: resumen de las tomas del día de F006. */
    @Test
    fun f006_elResumenCuentaCadaEstado() {
        assertEquals(ResumenDia(realizadas = 1, omitidas = 1, pendientes = 2), resumenDia(filas))
    }

    /**
     * También D-211(1)(2)(3), D-212(4). Escenario «Hoy con letra grande» de F006: con escala 1,5 la cabecera muestra solo
     * la fecha, el aviso de tomas sin resolver solo su primera línea y «+ Toma no pautada» va al final del contenido.
     */
    @Test
    fun f006_conLetraGrandeHoySimplificaCabeceraAvisoYAlta() {
        assertEquals(DisposicionHoy(soloFecha = true, avisoSoloPrimeraLinea = true, altaAlFinal = true), disposicionHoy(1.5f))
    }

    /** También D-211. Escenario «Hoy sin letra grande» de F006: con escala 1,3 la cabecera, el aviso y el alta son como con letra normal. */
    @Test
    fun f006_sinLetraGrandeHoyNoCambia() {
        assertEquals(DisposicionHoy(soloFecha = false, avisoSoloPrimeraLinea = false, altaAlFinal = false), disposicionHoy(1.3f))
    }

    /**
     * También D-213(1). Escenario «Datos de la toma en una fila» de F006: con la columna del valor de 135 dp y la palabra
     * más larga de cada valor de 135 dp como mucho, cada etiqueta va a la izquierda de su valor.
     */
    @Test
    fun f006_siTodasLasPalabrasCabenEnSuColumnaLaEtiquetaVaALaIzquierda() {
        assertFalse(etiquetasEncima(palabraMasLarga = listOf(135f, 90f, 60f), columnaValor = listOf(135f, 135f, 135f)))
    }

    /**
     * También D-213(1). Escenario «Datos de la toma con la etiqueta encima» de F006: si «Paracetamol» mide 150 dp en una
     * columna de 135 dp, todas las filas de la tarjeta ponen la etiqueta encima.
     */
    @Test
    fun f006_siUnaPalabraNoCabeEnSuColumnaTodasLasEtiquetasVanEncima() {
        assertTrue(etiquetasEncima(palabraMasLarga = listOf(60f, 150f, 90f), columnaValor = listOf(135f, 135f, 135f)))
    }

    /**
     * También D-213(1)(5). Escenario «Datos de la toma con la etiqueta encima» de F006: las palabras de un valor se
     * separan por espacios normales; «Paracetamol» es una palabra y una cantidad con espacio de no separación cuenta como
     * una sola.
     */
    @Test
    fun f006_lasPalabrasDeUnValorNoSeSeparanPorElEspacioDeNoSeparacion() {
        assertEquals(listOf("Paracetamol", "1\u00A0g"), palabras("Paracetamol 1\u00A0g"))
    }
}

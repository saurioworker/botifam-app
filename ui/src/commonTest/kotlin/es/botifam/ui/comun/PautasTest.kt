package es.botifam.ui.comun

import es.botifam.dominio.botiquin.Cantidad
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests de diseño interno de [sinSepararCantidades] y [dosisVisible] (D-213(5)). */
class PautasTest {
    private val nbsp = ESPACIO_NO_SEPARABLE

    @Test
    fun unaFraccionSolaSeUneASuUnidad() {
        assertEquals("1/2${nbsp}comprimido", sinSepararCantidades("1/2 comprimido"))
    }

    @Test
    fun conUnaCantidadMixtaSoloSeUneLaFraccionConLaUnidad() {
        // El espacio entre «1» y «1/2» va entre dos cifras: puede partirse (respuesta del usuario a la pregunta 1).
        assertEquals("1 1/2${nbsp}comprimidos", sinSepararCantidades("1 1/2 comprimidos"))
        assertEquals("1 1/2${nbsp}comprimidos", dosisVisible(Cantidad(1500), "comprimido"))
    }

    @Test
    fun losDecimalesYElPorcentajeSeUnenASuUnidad() {
        assertEquals("2,5${nbsp}ml", sinSepararCantidades("2,5 ml"))
        assertEquals("Crema 0,5${nbsp}%", sinSepararCantidades("Crema 0,5 %"))
    }

    @Test
    fun unTextoSinCifrasNoCambia() {
        assertEquals("Paracetamol de saurioworker", sinSepararCantidades("Paracetamol de saurioworker"))
        assertEquals("", sinSepararCantidades(""))
    }

    @Test
    fun aplicarlaDosVecesDaLoMismo() {
        val una = sinSepararCantidades("Omeprazol 20 mg · 1 comprimido")
        assertEquals(una, sinSepararCantidades(una))
        assertEquals("Omeprazol 20${nbsp}mg · 1${nbsp}comprimido", una)
    }

    @Test
    fun unaCifraDelNombreSeUneALaPalabraSiguiente() {
        assertEquals("Omega 3${nbsp}Forte", sinSepararCantidades("Omega 3 Forte"))
    }
}

package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.Formato
import kotlin.test.Test
import kotlin.test.assertEquals

/** Cantidades y unidades según el idioma de la app (D-131). */
class FormatoIdiomaTest {
    private val dos = Cantidad.de(2)
    private val dosYMedio = Cantidad(2500)

    @Test
    fun pluralDeLaUnidadSegunElIdioma() {
        assertEquals("2 comprimidos", cantidadConUnidad(dos, "comprimido", "es"))
        assertEquals("2 comprimidos", cantidadConUnidad(dos, "comprimido", "gl"))
        assertEquals("2 càpsules", cantidadConUnidad(dos, "càpsula", "ca"))
        assertEquals("2 pilula", cantidadConUnidad(dos, "pilula", "eu"))
        assertEquals("2 tablets", cantidadConUnidad(dos, "tablet", "en"))
        assertEquals("2 patches", cantidadConUnidad(dos, "patch", "en"))
        assertEquals("2 comprimés", cantidadConUnidad(dos, "comprimé", "fr"))
        assertEquals("2 Tabletten", cantidadConUnidad(dos, "Tablette", "de"))
        assertEquals("2 Kapseln", cantidadConUnidad(dos, "Kapsel", "de"))
        // Una unidad, en singular, y las abreviaturas no cambian.
        assertEquals("1 tablet", cantidadConUnidad(Cantidad.de(1), "tablet", "en"))
        assertEquals("2 ml", cantidadConUnidad(dos, "ml", "en"))
    }

    @Test
    fun separadorDecimalPuntoSoloEnIngles() {
        val antes = Formato.idioma
        try {
            Formato.idioma = "en"
            assertEquals("2.5 ml", cantidadConUnidad(dosYMedio, "ml"))
            Formato.idioma = "fr"
            assertEquals("2,5 ml", cantidadConUnidad(dosYMedio, "ml"))
        } finally {
            Formato.idioma = antes
        }
        // Al escribir se aceptan los dos separadores.
        assertEquals(2500L, (Cantidad.leer("2.5") as es.botifam.dominio.comun.Validacion.Valido<Cantidad>).valor.milesimas)
        assertEquals(2500L, (Cantidad.leer("2,5") as es.botifam.dominio.comun.Validacion.Valido<Cantidad>).valor.milesimas)
    }
}

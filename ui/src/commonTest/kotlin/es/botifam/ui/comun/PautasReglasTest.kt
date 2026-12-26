package es.botifam.ui.comun

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Medicamento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas del espacio de no separación al mostrar cantidades y fechas (D-213(5)): entre una cantidad y su
 * unidad y entre el día y el mes va U+00A0; lo que se guarda no cambia. Escenario «Cantidad y unidad no se separan» de
 * F006, con sus datos: «Omeprazol» con concentración «20 mg», dosis «1 comprimido» y fecha «19 dic».
 */
class PautasReglasTest {
    private val nbsp = '\u00A0'
    private val omeprazol = Medicamento("om", "g", DatosMedicamento("Omeprazol", "comprimido", concentracion = "20 mg"))

    /** También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: «20» y «mg» van unidos, el resto no cambia. */
    @Test
    fun f006_laConcentracionNoSeSeparaDeSuUnidad() {
        assertEquals("Omeprazol 20${nbsp}mg", sinSepararCantidades("Omeprazol 20 mg"))
    }

    /** También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: el nombre visible une «20» y «mg». */
    @Test
    fun f006_elNombreVisibleDelMedicamentoNoSeparaLaConcentracion() {
        assertEquals("Omeprazol 20${nbsp}mg", omeprazol.nombreVisible)
    }

    /** También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: «1» y «comprimido» van unidos. */
    @Test
    fun f006_laDosisNoSeSeparaDeSuUnidad() {
        assertEquals("1${nbsp}comprimido", dosisVisible(Cantidad.de(1), "comprimido"))
    }

    /**
     * También D-213(5), D-110. Con una fracción («1 1/2 comprimidos»), la cantidad que precede a la unidad («1/2») va
     * unida a ella.
     */
    @Test
    fun f006_unaFraccionNoSeSeparaDeSuUnidad() {
        val texto = dosisVisible(Cantidad(1500), "comprimido")
        assertTrue(texto.endsWith("1/2${nbsp}comprimidos"), "Se esperaba «1/2» unido a «comprimidos»: «$texto»")
    }

    /** También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: «19» y «dic» van unidos. */
    @Test
    fun f006_elDiaNoSeSeparaDelMes() {
        assertEquals("19${nbsp}dic", diaMes(19, "dic"))
    }

    /** También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: lo guardado no cambia. */
    @Test
    fun f006_mostrarSinSepararNoCambiaLoGuardado() {
        omeprazol.nombreVisible
        dosisVisible(Cantidad.de(1), "comprimido")
        assertEquals("20 mg", omeprazol.datos.concentracion)
        assertEquals("Omeprazol 20 mg", omeprazol.nombreCompleto)
    }

    // ---------- D-213(5) ampliada a los intervalos (corrección 2) ----------

    /** También D-213(5). Escenario «Intervalo y su unidad no se separan» de F006: en «cada 8 h», «8» y «h» van unidos. */
    @Test
    fun f006_elIntervaloEnHorasNoSeSeparaDeSuUnidad() {
        assertEquals("cada 8${nbsp}h", sinSepararCantidades("cada 8 h"))
    }

    /** También D-213(5). Escenario «Intervalo y su unidad no se separan» de F006: en «cada 30 min», «30» y «min» van unidos. */
    @Test
    fun f006_elIntervaloEnMinutosNoSeSeparaDeSuUnidad() {
        assertEquals("cada 30${nbsp}min", sinSepararCantidades("cada 30 min"))
    }

    /**
     * También D-213(5). Escenario «Intervalo y su unidad no se separan» de F006, con horas y minutos (`cada_horas_minutos`,
     * plan.md corrección 2): «8» va unido a «h» y «30» a «min».
     */
    @Test
    fun f006_elIntervaloEnHorasYMinutosNoSeparaNingunaCifraDeSuUnidad() {
        val texto = sinSepararCantidades("cada 8 h 30 min")
        assertTrue("8${nbsp}h" in texto && "30${nbsp}min" in texto, "Se esperaba «8» unido a «h» y «30» a «min»: «$texto»")
    }
}

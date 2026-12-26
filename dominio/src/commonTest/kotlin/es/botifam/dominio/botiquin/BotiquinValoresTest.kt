package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

class BotiquinValoresTest {
    @Test
    fun cantidadesConDecimales() {
        assertEquals(Validacion.Valido(Cantidad(120_500)), Cantidad.leer("120,5"))
        assertEquals(Validacion.Valido(Cantidad(2_500)), Cantidad.leer("2.5"))
        assertEquals(Validacion.Valido(Cantidad(125)), Cantidad.leer("0,125"))
        assertEquals("120,5", Cantidad(120_500).texto())
        assertEquals("10", Cantidad(10_000).texto())
        assertEquals("0,125", Cantidad(125).texto())
    }

    @Test
    fun cantidadesInvalidas() {
        assertEquals(Validacion.Invalido(ErrorValidacion.CantidadNegativa), Cantidad.leer("-3"))
        assertEquals(Validacion.Invalido(ErrorValidacion.DemasiadosDecimales), Cantidad.leer("1,2345"))
        assertEquals(Validacion.Invalido(ErrorValidacion.CantidadInvalida), Cantidad.leer("diez"))
        assertEquals(Validacion.Invalido(ErrorValidacion.CantidadInvalida), Cantidad.leer(""))
    }

    @Test
    fun pluralDeUnidades() {
        assertEquals("comprimidos", pluralUnidad("comprimido"))
        assertEquals("cápsulas", pluralUnidad("cápsula"))
        assertEquals("aplicaciones", pluralUnidad("aplicación"))
        assertEquals("inhalaciones", pluralUnidad("inhalación"))
        assertEquals("sobres", pluralUnidad("sobre"))
        // Portugués (D-153).
        assertEquals("comprimidos", pluralUnidad("comprimido", "pt"))
        assertEquals("saquetas", pluralUnidad("saqueta", "pt"))
        assertEquals("aplicações", pluralUnidad("aplicação", "pt"))
        assertEquals("ml", pluralUnidad("ml", "pt"))
        assertEquals("pulverizadores", pluralUnidad("pulverizador", "pt"))
        assertEquals("inhaladores", pluralUnidad("inhalador"))
        assertEquals("dosis", pluralUnidad("dosis"))
        assertEquals("ml", pluralUnidad("ml"))
        assertEquals("UI", pluralUnidad("UI"))
        assertEquals("gotas oftálmicas", pluralUnidad("gota oftálmicas"))
        assertEquals("1 comprimido", cantidadConUnidad(Cantidad.de(1), "comprimido"))
        assertEquals("2,5 ml", cantidadConUnidad(Cantidad(2_500), "ml"))
        assertEquals("10 comprimidos", cantidadConUnidad(Cantidad.de(10), "comprimido"))
    }

    @Test
    fun caducaAlTerminarElMes() {
        val e = envase("e", 10, YearMonth(2026, 11))
        assertFalse(e.caducado(LocalDate(2026, 11, 30)))
        assertTrue(e.caducado(LocalDate(2026, 12, 1)))
    }

    @Test
    fun caducaProntoSegunLaAntelacion() {
        val e = envase("e", 10, YearMonth(2026, 12)) // caduca al terminar el 31-12
        assertFalse(e.caducaPronto(LocalDate(2026, 11, 30), 30))
        assertTrue(e.caducaPronto(LocalDate(2026, 12, 1), 30))
        assertFalse(e.caducaPronto(LocalDate(2027, 1, 1), 30))
    }

    @Test
    fun envaseConUnidadesExigeCaducidad() {
        assertEquals(null to ErrorValidacion.CaducidadObligatoria, Envase.validarCantidadYCaducidad("10", null))
        assertEquals(Cantidad.CERO to null, Envase.validarCantidadYCaducidad("0", null))
    }

    @Test
    fun nombreCompletoYClave() {
        val a = med("a", "Ibuprofeno", "400 mg", "comprimido")
        val b = med("b", "Ibuprofeno 400 mg", "400 mg", null)
        assertEquals("Ibuprofeno 400 mg", a.nombreCompleto)
        assertEquals("Ibuprofeno 400 mg", b.nombreCompleto)
        assertEquals(med("c", "IBUPROFENO", "400 MG", "Comprimido").clave, a.clave)
        assertTrue(med("d", "Ibuprofeno", "600 mg", "comprimido").clave != a.clave)
    }

    @Test
    fun datosObligatorios() {
        val (datos, errores) = DatosMedicamento.crear(" ", "", "", "", "", "")
        assertNull(datos)
        assertEquals(ErrorValidacion.NombreVacio, errores.nombre)
        assertEquals(ErrorValidacion.UnidadVacia, errores.unidad)
        val (ok, _) = DatosMedicamento.crear(" Paracetamol 1 g ", "comprimido", "", "", "", "5")
        assertNotNull(ok)
        assertEquals("Paracetamol 1 g", ok.nombre)
        assertEquals(Cantidad.de(5), ok.umbral)
    }

    @Test
    fun existenciasFisicasYUtilizablesYAvisos() {
        val m = med("m", "Ibuprofeno", "400 mg", null, umbral = 25)
        val hoy = LocalDate(2026, 11, 14)
        val envases = listOf(
            envase("caducado", 5, YearMonth(2026, 9), medId = "m"),
            envase("valido", 20, YearMonth(2027, 11), medId = "m"),
            envase("pronto", 2, YearMonth(2026, 11), medId = "m"),
            envase("retirado", 50, YearMonth(2028, 1), medId = "m", retirado = true),
            envase("otro", 7, YearMonth(2027, 1), medId = "x"),
        )
        val ex = Existencias.calcular(m, envases, hoy, antelacionDias = 30)
        assertEquals(Cantidad.de(27), ex.fisicas)
        assertEquals(Cantidad.de(22), ex.utilizables)
        assertEquals(listOf("caducado", "pronto", "valido"), ex.envases.map { it.id })
        assertTrue(ex.avisos.any { it is AvisoBotiquin.StockBajo })
        assertTrue(ex.avisos.any { it is AvisoBotiquin.Caducado && it.envase.id == "caducado" })
        assertTrue(ex.avisos.any { it is AvisoBotiquin.CaducaPronto && it.envase.id == "pronto" })
        assertFalse(ex.sinExistencias)
    }

    @Test
    fun fefoDesempataPorFechaDeAlta() {
        val m = med("m", "Ibuprofeno", null, null)
        val a = envase("a", 1, YearMonth(2027, 1), medId = "m", alta = "2026-11-02T00:00:00Z")
        val b = envase("b", 1, YearMonth(2027, 1), medId = "m", alta = "2026-11-01T00:00:00Z")
        assertEquals(listOf("b", "a"), Existencias.calcular(m, listOf(a, b), LocalDate(2026, 11, 14), 30).envases.map { it.id })
    }

    @Test
    fun sinEnvasesNoHayExistencias() {
        val ex = Existencias.calcular(med("m", "Vitamina D", null, null), emptyList(), LocalDate(2026, 11, 14), 30)
        assertTrue(ex.sinExistencias)
        assertTrue(ex.avisos.isEmpty())
    }

    private fun med(id: String, nombre: String, conc: String?, pres: String?, umbral: Int? = null) =
        Medicamento(id, "g", DatosMedicamento(nombre, "comprimido", conc, pres, umbral = umbral?.let { Cantidad.de(it) }))

    private fun envase(
        id: String, unidades: Int, cad: YearMonth?, medId: String = "m",
        retirado: Boolean = false, alta: String = "2026-11-01T00:00:00Z",
    ) = Envase(
        id, medId, Cantidad.de(unidades), cad, Instant.parse(alta),
        retiradoEn = if (retirado) Instant.parse("2026-11-10T00:00:00Z") else null,
    )

    @Test
    fun laUnidadNoLlevaCantidadDelante() {
        for (u in listOf("1 pastilla", "2 comprimidos", "½ sobre", " 5 ml")) {
            assertEquals(ErrorValidacion.UnidadConNumero, DatosMedicamento.crear("Ibuprofeno", u, "", "", "", "").second.unidad, u)
        }
        for (u in listOf("pastilla", "ml", "mg/5 ml", "gota")) {
            assertEquals(null, DatosMedicamento.crear("Ibuprofeno", u, "", "", "", "").second.unidad, u)
        }
    }

    @Test
    fun laPresentacionYaNoDistingueMedicamentos() {
        val a = Medicamento("a", "g", DatosMedicamento("Ibuprofeno", "comprimido", "600 mg", presentacion = "cápsula"))
        val b = Medicamento("b", "g", DatosMedicamento("ibuprofeno", "comprimido", "600 mg"))
        assertEquals(a.clave, b.clave) // D-137: nombre y concentración
    }
}

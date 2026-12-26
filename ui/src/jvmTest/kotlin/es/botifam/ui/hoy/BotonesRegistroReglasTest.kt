package es.botifam.ui.hoy

import es.botifam.ui.FuentesDePrueba
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests de reglas sobre el código fuente de Hoy (`hoy/PantallaHoy.kt` y `hoy/Posponer.kt`) del ciclo de botones y
 * estados, con la técnica de `UsoBotonContornoReglasTest` ([FuentesDePrueba]): iconos de los botones de registro
 * (D-209(7), sistema-visual §6.3), de los que confirman las hojas de P04 (D-208(2)(9), D-209(6)) y «Pendiente» sin
 * ámbar (D-208(4)). Cada botón se reconoce por la cadena que muestra (`Res.string.<clave>`). Lo que se ve y el apilado
 * real en cada idioma se comprueban en el móvil (intent.md).
 */
class BotonesRegistroReglasTest {
    private val hoy by lazy { FuentesDePrueba.leer("hoy/PantallaHoy.kt") }
    private val posponer by lazy { FuentesDePrueba.leer("hoy/Posponer.kt") }
    private val tiposDeBoton = listOf("Button", "BotonContorno", "BotonTono")

    /**
     * También §6.3, UX-15(b): los tres «Registrar» que solo abren la hoja (P02, tarjeta de atención; P03; P05) son
     * rellenos y llevan `ico_flecha` detrás del texto, con [IconoBoton] y `detras = true`.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d209_registrarQueAbreLaHojaLlevaLaFlechaDetras() {
        val registrar = cadena("registrar")
        val conRegistrar = botones(hoy, registrar)
        assertEquals(3, conRegistrar.size, "Botones con Res.string.registrar en PantallaHoy.kt:\n" + conRegistrar.joinToString("\n---\n") { it.second })
        val flecha = Regex("""IconoBoton\s*\(\s*(?:Res\.drawable\.)?ico_flecha\s*,(?:[^()]|\([^()]*\))*?\bdetras\s*=\s*true\s*\)""")
        for ((tipo, b) in conRegistrar) {
            assertEquals("Button", tipo, "«Registrar» debe ir relleno:\n$b")
            val icono = flecha.find(b) ?: fail("«Registrar» sin IconoBoton(ico_flecha, detras = true):\n$b")
            assertTrue(icono.range.first > registrar.find(b)!!.range.first, "La flecha debe ir detrás del texto:\n$b")
        }
    }

    /**
     * También §6.3, D-152: «Registrar» de la toma no pautada (P24) confirma, va relleno y lleva ✓ delante del texto.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d209_registrarDeLaTomaNoPautadaLlevaLaMarcaDelante() {
        val texto = cadena("no_pautada_registrar")
        val b = unBoton(hoy, texto, "no_pautada_registrar")
        assertEquals("Button", b.first, "«Registrar» de P24 debe ir relleno:\n${b.second}")
        val icono = Regex("""IconoBoton\s*\(\s*(?:Res\.drawable\.)?ico_realizada\s*[,)]""").find(b.second)
            ?: fail("«Registrar» de P24 sin IconoBoton(ico_realizada):\n${b.second}")
        assertTrue(icono.range.first < (Regex("""(?<![\w.])Text\s*\(""").find(b.second) ?: fail("Sin Text( en el botón:\n${b.second}")).range.first, "La ✓ debe ir delante del texto:\n${b.second}")
    }

    /**
     * También §6.3, UX-15(a): en Hoy, «Omitir», «Posponer», «Cancelar» y «Volver a pendiente» no llevan icono (ni
     * [IconoBoton] ni `Icono`).
     */
    @Test
    fun d209_lasAlternativasYLasCorreccionesNoLlevanIcono() {
        val claves = listOf("omitir", "posponer", "cancelar", "volver_a_pendiente")
        val conIcono = claves.flatMap { clave ->
            botones(hoy, cadena(clave)).filter { (_, b) -> Regex("""(?<![\w.])Icono(?:Boton)?\s*\(""").containsMatchIn(b) }
                .map { (_, b) -> "$clave:\n$b" }
        }
        assertTrue(conIcono.isEmpty(), "Botones con icono que no deben llevarlo:\n" + conIcono.joinToString("\n---\n"))
    }

    /**
     * También D-180, UX-32, §6.3: en P03 (`FilaToma`) los botones ya no van en un `FlowRow`, sino en
     * `FilaBotones(indicePrincipal = 0)`, con «Registrar» primero, como en P02 y P05.
     */
    @Test
    fun d209_lasTomasSinResolverApilanSusBotonesComoP02() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(hoy, "FilaToma")
        assertFalse("FlowRow" in cuerpo, "FilaToma sigue usando FlowRow")
        val fila = FuentesDePrueba.llamadas(cuerpo, "FilaBotones").singleOrNull()
            ?: fail("FilaToma debe tener una FilaBotones")
        assertTrue(Regex("""indicePrincipal\s*=\s*0\b""").containsMatchIn(fila), "FilaBotones de P03 sin indicePrincipal = 0:\n$fila")
        val r = cadena("registrar").find(fila) ?: fail("«Registrar» fuera de la FilaBotones de P03")
        val o = cadena("omitir").find(fila) ?: fail("«Omitir» fuera de la FilaBotones de P03")
        assertTrue(r.range.first < o.range.first, "«Registrar» debe ir antes que «Omitir» en P03")
    }

    /**
     * También D-208(2)(9), §6.2, UX-26b: el botón que confirma la hoja de P04 va relleno y lleva delante el icono del
     * estado en que deja la toma: `ico_realizada` al registrar, `ico_omitida` al omitir.
     */
    @Test
    fun d208_confirmarLaHojaDeRegistrarLlevaElIconoDelEstado() {
        val texto = cadena("realizada")
        val b = unBoton(hoy, texto, "realizada")
        assertEquals("Button", b.first, "El confirmar de P04 debe ir relleno:\n${b.second}")
        val icono = Regex("""IconoBoton\s*\(""").find(b.second) ?: fail("El confirmar de P04 sin IconoBoton:\n${b.second}")
        assertTrue("ico_realizada" in b.second, "Falta ico_realizada al registrar:\n${b.second}")
        assertTrue("ico_omitida" in b.second, "Falta ico_omitida al omitir:\n${b.second}")
        assertTrue(icono.range.first < texto.find(b.second)!!.range.first, "El icono debe ir delante del texto:\n${b.second}")
    }

    /**
     * También D-209(6), SV-9, §6.2: la hoja de posponer (`HojaPosponerToma`, común a P04 y P21) confirma con un relleno
     * con `ico_reloj` delante del texto.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d208_confirmarLaHojaDePosponerLlevaElReloj() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(posponer, "HojaPosponerToma")
        val texto = cadena("posponer")
        val b = unBoton(cuerpo, texto, "posponer")
        assertEquals("Button", b.first, "El confirmar de la hoja de posponer debe ir relleno:\n${b.second}")
        val icono = Regex("""IconoBoton\s*\(\s*(?:Res\.drawable\.)?ico_reloj\s*[,)]""").find(b.second)
            ?: fail("El confirmar de la hoja de posponer sin IconoBoton(ico_reloj):\n${b.second}")
        assertTrue(icono.range.first < (Regex("""(?<![\w.])Text\s*\(""").find(b.second) ?: fail("Sin Text( en el botón:\n${b.second}")).range.first, "El reloj debe ir delante del texto:\n${b.second}")
    }

    /**
     * También SV-4, §7.1, #46: en P02, P03 y P18 ninguna línea de estado (`LineaEstado`) se pinta en ámbar
     * (`tertiary`), que queda para los avisos.
     */
    @Test
    fun d208_ningunaLineaDeEstadoDeHoyVaEnAmbar() {
        val lineas = FuentesDePrueba.llamadas(hoy, "LineaEstado")
        assertTrue(lineas.isNotEmpty(), "PantallaHoy.kt no usa LineaEstado")
        val enAmbar = lineas.filter { "tertiary" in it }
        assertTrue(enAmbar.isEmpty(), "LineaEstado en tertiary:\n" + enAmbar.joinToString("\n"))
    }

    /** `Res.string.<clave>` exacta (no `Res.string.<clave>_otra`). */
    private fun cadena(clave: String) = Regex("""Res\.string\.${Regex.escape(clave)}\b""")

    /** Botones (tipo y bloque) de [texto] que muestran [cadena]. */
    private fun botones(texto: String, cadena: Regex): List<Pair<String, String>> =
        tiposDeBoton.flatMap { tipo -> FuentesDePrueba.llamadas(texto, tipo).map { tipo to it } }
            .filter { (_, b) -> cadena.containsMatchIn(b) }

    private fun unBoton(texto: String, cadena: Regex, clave: String): Pair<String, String> {
        val lista = botones(texto, cadena)
        return lista.singleOrNull() ?: fail("Se esperaba un botón con Res.string.$clave y hay ${lista.size}:\n" + lista.joinToString("\n---\n") { it.second })
    }
}

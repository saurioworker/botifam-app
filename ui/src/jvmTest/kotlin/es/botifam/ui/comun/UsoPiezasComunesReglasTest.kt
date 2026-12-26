package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas sobre el código fuente de las piezas comunes del ciclo de botones y estados, con la técnica de
 * [UsoBotonContornoReglasTest] ([FuentesDePrueba]): altas fijas con tono y borde (D-208(1)), icono de los botones a
 * 16 dp (D-209(5)) y hojas a pantalla completa con las barras del sistema (D-209(3)(4)). Lo que se ve, los contrastes
 * reales y la ausencia de franja se comprueban en el móvil (intent.md).
 */
class UsoPiezasComunesReglasTest {
    private val botones by lazy { FuentesDePrueba.leer("comun/Botones.kt") }
    private val relleno = Regex("""(?<![\w.])Button\s*\(""")

    /**
     * También SV-1, §6.1, UX-26b: el botón de `ConBotonInferior` (las cinco altas fijas) no es un relleno (`Button(`),
     * sino un tono con el borde común ([colorBordeTono]).
     */
    @Test
    fun d208_lasAltasFijasVanConTonoYBorde() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(botones, "ConBotonInferior")
        assertFalse(relleno.containsMatchIn(cuerpo), "ConBotonInferior sigue usando Button(")
        val tono = "BotonTono(" in cuerpo || ("FilledTonalButton(" in cuerpo && "colorBordeTono(" in cuerpo)
        assertTrue(tono, "ConBotonInferior debe usar FilledTonalButton con colorBordeTono, o BotonTono")
    }

    /** También D-208(2), UX-26b: `BotonTono` toma su borde de [colorBordeTono]. */
    @Test
    fun d208_elBotonConTonoUsaElBordeComun() {
        assertTrue("colorBordeTono(" in FuentesDePrueba.cuerpoFuncion(botones, "BotonTono"), "BotonTono no usa colorBordeTono")
    }

    /** También D-209(7), §6.2, §6.3: el icono de un botón mide 16 dp fijos y queda a 8 dp del texto. */
    @Test
    fun d209_elIconoDeUnBotonMide16dpA8dpDelTexto() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(botones, "IconoBoton")
        assertTrue(Regex("""\b16\.dp\b""").containsMatchIn(cuerpo), "IconoBoton no fija 16.dp")
        assertTrue(Regex("""\b8\.dp\b""").containsMatchIn(cuerpo), "IconoBoton no fija el hueco de 8.dp")
    }

    /** También UX-32: `FilaBotones` decide si apila con [cabenEnFila], la regla probada en `BotonesReglasTest`. */
    @Test
    fun d180_filaBotonesDecideElApiladoConCabenEnFila() {
        assertTrue("cabenEnFila(" in FuentesDePrueba.cuerpoFuncion(botones, "FilaBotones"), "FilaBotones no usa cabenEnFila")
    }

    /**
     * También D-209(4), SV-7, UX-26: `HojaCompleta` usa las propiedades de la plataforma y fija los iconos de las barras
     * según su fondo ([iconosOscurosSobre]).
     */
    @Test
    fun d209_laHojaCompletaFijaLasBarrasSegunSuFondo() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("comun/HojaCompleta.kt"), "HojaCompleta")
        assertTrue("propiedadesHojaCompleta()" in cuerpo, "HojaCompleta no usa propiedadesHojaCompleta()")
        assertTrue("BarrasSistemaHoja(" in cuerpo, "HojaCompleta no llama a BarrasSistemaHoja")
        assertTrue("iconosOscurosSobre(" in cuerpo, "HojaCompleta no decide los iconos con iconosOscurosSobre")
    }

    /**
     * También D-209(4), SV-7: en Android, la hoja dibuja detrás de las barras (`decorFitsSystemWindows = false`, sin
     * franja) y fija el color de los iconos de la barra de estado y de la de navegación.
     */
    @Test
    fun d209_enAndroidLaHojaOcupaLasBarrasYColoreaSusIconos() {
        val android = FuentesDePrueba.leerArchivo(File("src/androidMain/kotlin/es/botifam/ui/comun/HojaCompleta.android.kt"))
        assertTrue(Regex("""decorFitsSystemWindows\s*=\s*false""").containsMatchIn(android), "Falta decorFitsSystemWindows = false")
        assertTrue("isAppearanceLightStatusBars" in android, "No fija los iconos de la barra de estado")
        assertTrue("isAppearanceLightNavigationBars" in android, "No fija los iconos de la barra de navegación")
    }
}

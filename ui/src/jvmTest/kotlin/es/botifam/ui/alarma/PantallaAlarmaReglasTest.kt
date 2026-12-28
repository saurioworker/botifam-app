package es.botifam.ui.alarma

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests de reglas sobre el código fuente de la alarma de toma (P21, `alarma/PantallaAlarma.kt`, y `AlarmaActivity` de
 * `:androidApp`) del ciclo de botones y estados, con la técnica de `UsoBotonContornoReglasTest` ([FuentesDePrueba]):
 * líneas de estado con icono dibujado (D-209(2)), «Pendiente» neutro con reloj (D-208(4), #46), iconos de los botones
 * (D-208(2)(9)), «Silenciar» con tono y `ico_silenciar` (D-208(2)) y barras del sistema según el tema (D-208(7), #45).
 * Los botones de la tarjeta se reconocen por su acción (`alRealizar`, `alPosponer`, `alOmitir`). Lo que se ve,
 * TalkBack y las barras sobre el bloqueo se comprueban en el móvil (intent.md). Del ciclo de alarmas unidas (D-234):
 * «Cerrar» bloqueado durante el medio segundo sin toques, la capa que consume los toques, el desplazamiento y el anuncio.
 */
class PantallaAlarmaReglasTest {
    private val alarma by lazy { FuentesDePrueba.leer("alarma/PantallaAlarma.kt") }
    private val tarjeta by lazy { FuentesDePrueba.cuerpoFuncion(alarma, "TarjetaToma") }

    /**
     * También UX-08, §7: el estado de la tarjeta se muestra como línea de estado (`LineaEstado`, con icono dibujado),
     * no como texto suelto.
     */
    @Test
    fun d209_elEstadoDeLaTarjetaEsUnaLineaConIcono() {
        assertTrue(FuentesDePrueba.llamadas(tarjeta, "LineaEstado").isNotEmpty(), "TarjetaToma no usa LineaEstado")
        assertFalse(Regex("""\bText\s*\(\s*textoEstado\s*\(""").containsMatchIn(tarjeta), "El estado sigue como Text(textoEstado(...))")
    }

    /**
     * También SV-4, DV-C7, §7, #46: el icono y el color del estado de P21 salen de [es.botifam.ui.comun.iconoEstadoToma]
     * y [es.botifam.ui.comun.colorEstadoToma], los mismos de P02, P03 y P18 (Pendiente con reloj y neutro).
     */
    @Test
    fun d208_elEstadoDeLaAlarmaUsaElIconoYElColorComunes() {
        assertTrue("iconoEstadoToma(" in alarma, "PantallaAlarma.kt no usa iconoEstadoToma")
        assertTrue("colorEstadoToma(" in alarma, "PantallaAlarma.kt no usa colorEstadoToma")
    }

    /**
     * También §6.2, UX-29: «Realizada» va rellena y lleva ✓ delante del texto, y conserva su descripción para TalkBack.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d208_realizadaDeLaAlarmaLlevaLaMarcaDelante() {
        val (tipo, b) = botonDe("alRealizar")
        assertEquals("Button", tipo, "«Realizada» debe ir rellena:\n$b")
        conIconoDelante(b, "ico_realizada")
        assertTrue("contentDescription" in b, "«Realizada» pierde su contentDescription:\n$b")
    }

    /**
     * También SV-9, §6.2, UX-29: «Posponer» va con contorno y lleva el reloj delante del texto.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d208_posponerDeLaAlarmaLlevaElRelojDelante() {
        val (tipo, b) = botonDe("alPosponer")
        assertEquals("BotonContorno", tipo, "«Posponer» debe ir con contorno:\n$b")
        conIconoDelante(b, "ico_reloj")
        assertTrue("contentDescription" in b, "«Posponer» pierde su contentDescription:\n$b")
    }

    /**
     * También SV-9, §6.2, UX-29: «Omitida» va con contorno y lleva `ico_omitida` delante del texto.
     * Expresión adaptada a IconoBoton(icono, texto, …) por D-213(7); decisión del usuario del 2026-12-20.
     */
    @Test
    fun d208_omitidaDeLaAlarmaLlevaIcoOmitidaDelante() {
        val (tipo, b) = botonDe("alOmitir")
        assertEquals("BotonContorno", tipo, "«Omitida» debe ir con contorno:\n$b")
        conIconoDelante(b, "ico_omitida")
        assertTrue("contentDescription" in b, "«Omitida» pierde su contentDescription:\n$b")
    }

    /**
     * También SV-2, §6.2, UX-26b: el botón fijo («Silenciar» o «Cerrar») es un tono con borde (`BotonTono`), no un
     * relleno, y «Silenciar» lleva `ico_silenciar`.
     */
    @Test
    fun d208_silenciarVaConTonoYCampanaTachada() {
        val rellenos = FuentesDePrueba.llamadas(alarma, "Button").filter { "silenciar(" in it || "alCerrar" in it }
        assertTrue(rellenos.isEmpty(), "El botón fijo sigue siendo un relleno:\n" + rellenos.joinToString("\n---\n"))
        val tono = FuentesDePrueba.llamadas(alarma, "BotonTono").singleOrNull { "silenciar(" in it }
            ?: fail("No hay un BotonTono que silencie la alarma")
        assertTrue("ico_silenciar" in tono, "«Silenciar» sin ico_silenciar:\n$tono")
    }

    /** También SV-2, §7: «Silenciada» es una línea de estado con `ico_silenciar`, sin borde, no un texto suelto. */
    @Test
    fun d208_silenciadaEsUnaLineaConLaCampanaTachada() {
        val linea = FuentesDePrueba.llamadas(alarma, "LineaEstado").singleOrNull { "alarma_silenciada" in it }
            ?: fail("«Silenciada» no es una LineaEstado")
        assertTrue("ico_silenciar" in linea, "«Silenciada» sin ico_silenciar:\n$linea")
    }

    /** También SV-9, §6.2: «Posponer» de P21 abre la misma hoja que P04 (`HojaPosponerToma`). */
    @Test
    fun d209_laHojaDePosponerDeLaAlarmaEsLaDeHoy() {
        assertTrue(FuentesDePrueba.llamadas(alarma, "HojaPosponerToma").isNotEmpty(), "PantallaAlarma no usa HojaPosponerToma")
    }

    /**
     * También SV-7, D-209(4), UX-26, #45: `AlarmaActivity` dibuja de borde a borde (`enableEdgeToEdge()`, como
     * `MainActivity`) antes de mostrar P21, para que los iconos de las dos barras sigan el tema. Lee el fuente de
     * `:androidApp`, que no tiene pruebas en la JVM.
     */
    @Test
    fun d208_laAlarmaColoreaLasBarrasSegunElTema() {
        val actividad = FuentesDePrueba.leerArchivo(File("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaActivity.kt"))
        val bordeABorde = Regex("""\benableEdgeToEdge\s*\(""").find(actividad) ?: fail("AlarmaActivity no llama a enableEdgeToEdge()")
        val superOnCreate = Regex("""\bsuper\.onCreate\s*\(""").find(actividad) ?: fail("Sin super.onCreate en AlarmaActivity")
        val contenido = Regex("""\bsetContent\s*\{""").find(actividad) ?: fail("Sin setContent en AlarmaActivity")
        assertTrue(bordeABorde.range.first > superOnCreate.range.first, "enableEdgeToEdge() debe ir después de super.onCreate")
        assertTrue(bordeABorde.range.first < contenido.range.first, "enableEdgeToEdge() debe ir antes de setContent")
    }

    /**
     * D-234(14), plan (riesgo 8, decisión del usuario del 2026-12-26): «Cerrar» tampoco responde mientras la pantalla no
     * atiende toques, también con TalkBack, porque no pasa por el ViewModel: cada llamada a `alCerrar()` de
     * `PantallaAlarma.kt` está condicionada a `sinToques`, en el mismo `BotonTono` o en las tres líneas anteriores.
     * Escenario «Toques justo después de añadirse una tarjeta» de F010.
     */
    @Test
    fun d234_cerrarNoRespondeDuranteElMedioSegundoSinToques() {
        val llamadas = Regex("""(?<![\w.])alCerrar\s*\(\s*\)""").findAll(alarma).toList()
        assertTrue(llamadas.isNotEmpty(), "PantallaAlarma no llama a alCerrar()")
        val tonos = FuentesDePrueba.llamadas(alarma, "BotonTono").map { b -> alarma.indexOf(b).let { it until it + b.length } to b }
        for (m in llamadas) {
            val enTono = tonos.firstOrNull { m.range.first in it.first }?.second
            val inicioLineas = alarma.lastIndexOf('\n', m.range.first).let { l ->
                var i = l
                repeat(3) { if (i > 0) i = alarma.lastIndexOf('\n', i - 1) }
                maxOf(0, i)
            }
            val cerca = alarma.substring(inicioLineas, m.range.last + 1)
            assertTrue(
                "sinToques" in (enTono ?: "") || "sinToques" in cerca,
                "alCerrar() no está condicionado a sinToques:\n${enTono ?: cerca}",
            )
        }
    }

    /**
     * Escenario «Toques justo después de añadirse una tarjeta» de F010: una capa por encima de la pantalla consume los
     * toques de puntero (`pointerInput`) mientras `sinToques`. También D-234(5), (14).
     */
    @Test
    fun d234_unaCapaConsumeLosToquesMientrasLaPantallaNoLosAtiende() {
        assertTrue("sinToques" in alarma, "PantallaAlarma no usa estado.sinToques")
        assertTrue(Regex("""\bpointerInput\s*\(""").containsMatchIn(alarma), "PantallaAlarma no tiene una capa que consuma los toques")
    }

    /**
     * Escenario «Llega otra alarma con la pantalla abierta» de F010: la lista se desplaza hasta `desplazarA` con
     * `animateScrollToItem` y avisa al ViewModel al terminar (`desplazado(`). También D-234(4), (5).
     */
    @Test
    fun d234_laListaSeDesplazaHastaLaTarjetaQueLlega() {
        assertTrue("desplazarA" in alarma, "PantallaAlarma no usa estado.desplazarA")
        assertTrue(Regex("""\banimateScrollToItem\s*\(""").containsMatchIn(alarma), "PantallaAlarma no desplaza la lista")
        assertTrue(Regex("""\.desplazado\s*\(""").containsMatchIn(alarma), "PantallaAlarma no avisa de que terminó el desplazamiento")
    }

    /**
     * Parte comprobable en la fuente del escenario «TalkBack anuncia una alarma nueva en la pantalla» de F010: el
     * anuncio va en una región viva educada (`LiveRegionMode.Polite`), que no mueve el foco, con el texto
     * `alarma_nueva_anuncio`. También D-234(6), UX-29.
     */
    @Test
    fun d234_lasTarjetasNuevasSeAnuncianSinMoverElFoco() {
        assertTrue("LiveRegionMode.Polite" in alarma, "PantallaAlarma no anuncia con una región viva educada")
        assertTrue("alarma_nueva_anuncio" in alarma, "PantallaAlarma no usa el texto alarma_nueva_anuncio")
        assertTrue(Regex("""\.anuncio\b""").containsMatchIn(alarma), "PantallaAlarma no usa estado.anuncio")
    }

    /** Botón (tipo y bloque) de la tarjeta cuyo `onClick` es [accion]. */
    private fun botonDe(accion: String): Pair<String, String> {
        val lista = listOf("Button", "BotonContorno", "BotonTono")
            .flatMap { t -> FuentesDePrueba.llamadas(tarjeta, t).map { t to it } }
            .filter { (_, b) -> Regex("""onClick\s*=\s*$accion\b""").containsMatchIn(b) }
        return lista.singleOrNull() ?: fail("Se esperaba un botón con onClick = $accion en TarjetaToma y hay ${lista.size}")
    }

    /** El bloque lleva `IconoBoton([icono])` antes de su `Text(`. */
    private fun conIconoDelante(b: String, icono: String) {
        val i = Regex("""IconoBoton\s*\(\s*(?:Res\.drawable\.)?$icono\s*[,)]""").find(b) ?: fail("Sin IconoBoton($icono):\n$b")
        val t = Regex("""(?<![\w.])Text\s*\(""").find(b) ?: fail("Sin Text( en el botón:\n$b")
        assertTrue(i.range.first < t.range.first, "IconoBoton($icono) debe ir delante del texto:\n$b")
    }
}

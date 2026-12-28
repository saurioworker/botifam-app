package es.botifam.ui.alarma

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests de reglas sobre el código fuente de `AlarmaActivity` (`:androidApp`, `avisos/AlarmaActivity.kt`), que no tiene
 * pruebas en la JVM, con la técnica de [FuentesDePrueba]: una sola pantalla con todas las alarmas de la bandeja
 * (D-234(1)), llegadas con la pantalla abierta, volumen sobre todas las alarmas y desde la hoja de posponer
 * (D-195, D-234(3), (7)) y restauración (#15). Lo que hace Android de verdad se comprueba en el móvil (plan, riesgo 4).
 */
class AlarmaActivityReglasTest {
    private val actividad by lazy {
        FuentesDePrueba.leerArchivo(File("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaActivity.kt"))
    }

    /**
     * Escenario «Tocar una notificación abre todas las alarmas» de F010: la pantalla lee todas las notificaciones de
     * alarma de la bandeja (`AlarmaToma.leerTodas`), no solo la tocada (`AlarmaToma.leer`). También D-234(1), UX-38.
     */
    @Test
    fun d234_alAbrirSeLeenTodasLasAlarmasDeLaBandeja() {
        assertTrue(Regex("""\bleerTodas\s*\(""").containsMatchIn(actividad), "AlarmaActivity no usa AlarmaToma.leerTodas")
        assertFalse(Regex("""\bAlarmaToma\.leer\s*\(""").containsMatchIn(actividad), "AlarmaActivity sigue leyendo una sola alarma")
    }

    /**
     * Escenario «Llega otra alarma con la pantalla abierta» de F010: con la pantalla abierta (`singleTop`), una
     * notificación nueva llega por `onNewIntent`, que fija el intent nuevo. También D-234(1), (4).
     */
    @Test
    fun d234_unaAlarmaQueLlegaConLaPantallaAbiertaLlegaALaPantalla() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(actividad, "onNewIntent")
        assertTrue(Regex("""\bsetIntent\s*\(""").containsMatchIn(cuerpo), "onNewIntent no llama a setIntent:\n$cuerpo")
        assertTrue(Regex("""\bllegadas\b""").containsMatchIn(actividad), "AlarmaActivity no observa AlarmaToma.llegadas")
    }

    /**
     * D-234(1), D2 (prueba 10 en el móvil): con la pantalla abierta, la alarma que llega se añade con los datos de su
     * aviso de llegada, sin depender de que su notificación ya figure en `activeNotifications`, donde
     * `NotificationManager.notify` la deja de forma asíncrona. Con `llegadas.collect { reconciliar() }`, que solo vuelve
     * a leer la bandeja, la tarjeta de Luis no se añadía en 1 de cada 6 llegadas y nada volvía a leerla.
     *
     * Se exige que lo que recoge `llegadas` (`collect`, `collectLatest` u `onEach`) use el valor que recibe (con nombre
     * o `it`, o pasándolo a una función por referencia) y que ese camino llegue a `anadirAlarma(`, directamente o en
     * una función de la actividad a la que se llama desde ahí. No se impone el tipo del aviso ni que se deje de
     * reconciliar con la bandeja. Se comprueba en la fuente porque `AlarmaActivity` no tiene pruebas en la JVM; la
     * llegada real se comprueba en el móvil. También D-234(4). Escenario «Llega otra alarma con la pantalla abierta» de
     * F010.
     */
    @Test
    fun d234_laPantallaAbiertaAnadeLaAlarmaQueLlegaSinEsperarALaBandeja() {
        val recogida = Regex("""\bllegadas\b[\s\S]{0,80}?\.(collect|collectLatest|onEach)\b""").find(actividad)
            ?: fail("AlarmaActivity no recoge AlarmaToma.llegadas con collect, collectLatest u onEach")
        var i = recogida.range.last + 1
        while (i < actividad.length && actividad[i].isWhitespace()) i++
        val (usaValor, camino) = when {
            actividad.startsWith("(::", i) || Regex("""^\(\s*::""").containsMatchIn(actividad.substring(i)) -> {
                val nombre = Regex("""^\(\s*::\s*(\w+)""").find(actividad.substring(i))!!.groupValues[1]
                true to cuerpoOVacio(nombre)
            }
            else -> {
                val abre = actividad.indexOf('{', i)
                if (abre < 0) fail("La recogida de llegadas no tiene lambda:\n${actividad.substring(recogida.range.first, i)}")
                val lambda = actividad.substring(abre + 1, cierreLlave(actividad, abre))
                val parametro = Regex("""^\s*(\w+)\s*->""").find(lambda)?.groupValues?.get(1)
                val cuerpo = if (parametro != null) lambda.substringAfter("->") else lambda
                val usa = Regex("""\b${parametro ?: "it"}\b""").containsMatchIn(cuerpo) ||
                    Regex("""\(\s*::\w+\s*\)""").containsMatchIn(cuerpo)
                val llamadas = Regex("""(?<![\w.])(\w+)\s*\(""").findAll(cuerpo).map { it.groupValues[1] }.toSet()
                usa to (cuerpo + llamadas.joinToString("\n") { cuerpoOVacio(it) })
            }
        }
        assertTrue(
            usaValor,
            "La pantalla no usa el valor de cada llegada: solo vuelve a leer la bandeja, donde la notificación nueva " +
                "puede no estar aún (D2):\n${actividad.substring(recogida.range.first, minOf(actividad.length, i + 200))}",
        )
        assertTrue(
            Regex("""\banadirAlarma\s*\(""").containsMatchIn(camino),
            "La llegada no se pasa a anadirAlarma desde la recogida de llegadas:\n$camino",
        )
    }

    /** Cuerpo de la función [nombre] de la actividad, o vacío si no es una función suya. */
    private fun cuerpoOVacio(nombre: String): String =
        runCatching { FuentesDePrueba.cuerpoFuncion(actividad, nombre) }.getOrDefault("")

    private fun cierreLlave(texto: String, desde: Int): Int {
        var nivel = 0
        for (i in desde until texto.length) {
            when (texto[i]) {
                '{' -> nivel++
                '}' -> if (--nivel == 0) return i
            }
        }
        fail("Llave sin cerrar en AlarmaActivity")
    }

    /**
     * Escenario «El botón de volumen silencia todas las alarmas de la pantalla» de F010: el volumen silencia con
     * `silenciarConVolumen` (todas las alarmas, también en el medio segundo sin toques) y decide si la alarma está
     * silenciada con `todasSilenciadas`, no con el instante de una sola alarma. También D-195, D-234(3), (14).
     */
    @Test
    fun d234_elVolumenSilenciaTodasLasAlarmasDeLaPantalla() {
        assertTrue(Regex("""\bsilenciarConVolumen\s*\(""").containsMatchIn(actividad), "El volumen no usa silenciarConVolumen")
        assertTrue(Regex("""\btodasSilenciadas\s*\(""").containsMatchIn(actividad), "El volumen no usa todasSilenciadas")
        assertFalse(
            Regex("""\binstante\s+in\s+AlarmaToma\.silenciadas""").containsMatchIn(actividad),
            "El volumen sigue mirando el silencio de una sola alarma",
        )
    }

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: la pantalla da `LocalReenvioTeclas` para
     * que la hoja de posponer y su selector de hora le pasen las teclas de volumen. También D-195, D-234(7).
     */
    @Test
    fun d234_laPantallaRecibeLasTeclasDeLaHojaDePosponer() {
        assertTrue(
            Regex("""\bLocalReenvioTeclas\s+provides\b""").containsMatchIn(actividad),
            "AlarmaActivity no da LocalReenvioTeclas a su contenido",
        )
    }

    /**
     * Parte comprobable en la fuente del escenario «La pantalla de alarma restaurada conserva su estado» de F010 (#15):
     * al guardar se anota la alarma de cada tarjeta, y al restaurar se recuerdan las silenciadas cuya notificación ya
     * no está (`AlarmaToma.recordarSilenciadas`). También D-234(1), (11), D-178(3).
     */
    @Test
    fun d234_laPantallaRestauradaRecuerdaLasAlarmasSilenciadas() {
        val guardar = FuentesDePrueba.cuerpoFuncion(actividad, "onSaveInstanceState")
        assertTrue(Regex("""\.alarma\b""").containsMatchIn(guardar), "onSaveInstanceState no guarda la alarma de cada tarjeta:\n$guardar")
        assertTrue(Regex("""\brecordarSilenciadas\s*\(""").containsMatchIn(actividad), "AlarmaActivity no usa AlarmaToma.recordarSilenciadas")
    }
}

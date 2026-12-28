package es.botifam.ui.alarma

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests de reglas sobre el código fuente de `AlarmaToma` (`:androidApp`, `avisos/AlarmaToma.kt`), que no tiene pruebas
 * en la JVM, con la técnica de [FuentesDePrueba]: la rama de `revisar` que silencia no repone una notificación deslizada
 * (#14, D-178(12), D-234(13)), la lectura de todas las alarmas de la bandeja anota las silenciadas (#15, D-234(1)) y cada
 * alarma que suena avisa a la pantalla abierta (D-234(1)). Lo que hace Android de verdad (deslizar, muerte del proceso)
 * se comprueba en el móvil: escenarios «Deslizar la notificación de alarma mientras suena» y «La pantalla de alarma
 * restaurada conserva su estado» de F010.
 */
class AlarmaTomaReglasTest {
    private val fuente by lazy {
        FuentesDePrueba.leerArchivo(File("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaToma.kt"))
    }

    /**
     * Texto del miembro de `AlarmaToma` que empieza con [cabecera]: hasta la siguiente línea con la sangría de los
     * miembros del objeto (4 espacios), que es su `}` de cierre o el miembro siguiente. Vale para cuerpos con llaves y
     * para cuerpos de expresión.
     */
    private fun miembro(cabecera: Regex): String {
        val m = cabecera.find(fuente) ?: fail("No se encuentra «${cabecera.pattern}» en AlarmaToma.kt")
        val finLinea = fuente.indexOf('\n', m.range.first).let { if (it < 0) fuente.length else it }
        val fin = Regex("""\n {4}\S""").find(fuente, finLinea)?.range?.first ?: fuente.length
        return fuente.substring(m.range.first, fin)
    }

    /**
     * #14, D-234(13): en `revisar`, toda publicación de una notificación de alarma, también la de la rama que silencia,
     * se hace dentro de `synchronized(cerrojo)` y después de volver a leer la notificación visible (`visible(`), para
     * que una notificación deslizada mientras suena no reaparezca silenciada. También D-178(2), (12), BR-096.
     */
    @Test
    fun d178_unaAlarmaDeslizadaMientrasSuenaNoReapareceAlRevisar() {
        val revisar = miembro(Regex("""\bsuspend\s+fun\s+revisar\s*\("""))
        val publicaciones = Regex("""(?<![\w.])publicar\s*\(""").findAll(revisar).map { it.range.first }.toList()
        assertTrue(publicaciones.isNotEmpty(), "revisar no publica ninguna notificación:\n$revisar")
        val bloques = Regex("""\bsynchronized\s*\(\s*cerrojo\s*\)""").findAll(revisar).map { m ->
            val texto = FuentesDePrueba.llamadas(revisar.substring(m.range.first), "synchronized").first()
            m.range.first until m.range.first + texto.length
        }.toList()
        for (p in publicaciones) {
            val bloque = bloques.firstOrNull { p in it }
                ?: fail("Un publicar( de revisar está fuera de synchronized(cerrojo):\n${contexto(revisar, p)}")
            val antes = revisar.substring(bloque.first, p)
            assertTrue(
                Regex("""(?<![\w.])visible\s*\(""").containsMatchIn(antes),
                "Dentro del cerrojo, revisar publica sin volver a leer la notificación visible:\n${contexto(revisar, p)}",
            )
        }
    }

    /**
     * #15, D-234(1): `leerTodas` lee las notificaciones de alarma de la bandeja y anota en `silenciadas` las que están
     * silenciadas (su extra `EXTRA_SILENCIADA`), para que la pantalla abierta o restaurada no muestre «Silenciar» con
     * una alarma ya silenciada. También D-178(3).
     */
    @Test
    fun d234_leerTodasLasAlarmasAnotaLasSilenciadasDeLaBandeja() {
        val leerTodas = miembro(Regex("""\bfun\s+leerTodas\s*\("""))
        assertTrue("EXTRA_SILENCIADA" in leerTodas, "leerTodas no lee si cada notificación está silenciada:\n$leerTodas")
        assertTrue("_silenciadas" in leerTodas, "leerTodas no anota las silenciadas en silenciadas:\n$leerTodas")
        assertTrue("TAG_ALARMA" in leerTodas || "visible(" in leerTodas, "leerTodas no lee las notificaciones de alarma:\n$leerTodas")
    }

    /**
     * #15: `recordarSilenciadas` anota en `silenciadas` los instantes guardados y no contradice la bandeja: comprueba
     * qué notificaciones siguen visibles, que mandan. También D-234(3), (11).
     */
    @Test
    fun d234_recordarSilenciadasNoContradiceLasNotificacionesVisibles() {
        val recordar = miembro(Regex("""\bfun\s+recordarSilenciadas\s*\("""))
        assertTrue("_silenciadas" in recordar, "recordarSilenciadas no anota en silenciadas:\n$recordar")
        assertTrue(
            "visible(" in recordar || "activeNotifications" in recordar || "leerTodas(" in recordar,
            "recordarSilenciadas no comprueba las notificaciones visibles:\n$recordar",
        )
    }

    /**
     * Escenario «Llega otra alarma con la pantalla abierta» de F010: `sonar` avisa a la pantalla (`llegadas`) después
     * de publicar la notificación, para que la pantalla la lea y añada su tarjeta. También D-234(1), (4).
     */
    @Test
    fun d234_cadaAlarmaQueSuenaAvisaALaPantallaTrasPublicarse() {
        val sonar = miembro(Regex("""\bsuspend\s+fun\s+sonar\s*\("""))
        val publica = Regex("""(?<![\w.])publicar\s*\(""").find(sonar) ?: fail("sonar no publica la notificación:\n$sonar")
        val aviso = Regex("""\b_?llegadas\b""").findAll(sonar).lastOrNull() ?: fail("sonar no incrementa llegadas:\n$sonar")
        assertTrue(aviso.range.first > publica.range.first, "sonar avisa a la pantalla antes de publicar:\n$sonar")
    }

    /**
     * D-234(1), D2 (prueba 10 en el móvil): el aviso de llegada que da `sonar` después de publicar lleva el instante de
     * la alarma (`ms`) y las tomas que lista (`listadas`), para que la pantalla abierta añada sus tarjetas sin leer la
     * bandeja. `NotificationManager.notify` publica de forma asíncrona, así que la notificación recién publicada puede no
     * estar aún en `activeNotifications` cuando la pantalla la lee; con un aviso que solo cuenta llegadas, la tarjeta no
     * se añadía (1 de 6 llegadas). Se acepta que la sentencia que avisa (la última que nombra `llegadas` o
     * `_llegadas`) nombre `ms` y `listadas`, o un valor local de `sonar` cuya definición los nombre; no se impone el tipo
     * del aviso. Se comprueba en la fuente porque `AlarmaToma` no tiene pruebas en la JVM. También D-234(4). Escenario
     * «Llega otra alarma con la pantalla abierta» de F010.
     */
    @Test
    fun d234_elAvisoDeLlegadaLlevaElInstanteYLasTomasDeLaAlarma() {
        val sonar = miembro(Regex("""\bsuspend\s+fun\s+sonar\s*\("""))
        val publica = Regex("""(?<![\w.])publicar\s*\(""").find(sonar) ?: fail("sonar no publica la notificación:\n$sonar")
        val aviso = Regex("""\b_?llegadas\b""").findAll(sonar).lastOrNull { it.range.first > publica.range.first }
            ?: fail("sonar no avisa de la llegada (llegadas) después de publicar:\n$sonar")
        val sentencia = sentenciaDesde(sonar, aviso.range.first)
        val locales = Regex("""\bval\s+(\w+)\s*(?::[^=\n]+)?=([^\n]*)""").findAll(sonar)
            .associate { it.groupValues[1] to it.groupValues[2] }
        fun nombra(texto: String, nombre: String) = Regex("""\b$nombre\b""").containsMatchIn(texto)
        fun llevaDatos(texto: String) = nombra(texto, "ms") && nombra(texto, "listadas")
        val conDatos = llevaDatos(sentencia) || Regex("""\b\w+\b""").findAll(sentencia)
            .mapNotNull { locales[it.value] }.any(::llevaDatos)
        assertTrue(
            conDatos,
            "El aviso de llegada de sonar no lleva el instante (ms) ni las tomas listadas (listadas); la pantalla " +
                "depende de leer la bandeja, donde la notificación puede no estar aún:\n$sentencia",
        )
    }

    /**
     * Sentencia de [texto] que empieza en [desde]: hasta el final de la línea, alargada mientras haya paréntesis o
     * llaves sin cerrar.
     */
    private fun sentenciaDesde(texto: String, desde: Int): String {
        var nivel = 0
        for (i in desde until texto.length) {
            when (texto[i]) {
                '(', '{', '[' -> nivel++
                ')', '}', ']' -> nivel--
                '\n' -> if (nivel <= 0) return texto.substring(desde, i)
            }
        }
        return texto.substring(desde)
    }

    /**
     * BR-096: resolver, posponer o eliminar por otra vía la última toma pendiente de una alarma también la silencia,
     * aunque su notificación se retire por quedarse sin pendientes. En `revisar`, cuando `revisarAlarma` pide silenciar
     * (`r.silenciar`), el instante se anota en `_silenciadas` también en la rama que retira la notificación
     * (`r.pendientes.isEmpty()`), o antes de elegir rama; si no, la pantalla abierta con otra alarma ofrece «Cerrar» sin
     * «Silenciada» y el primer botón de volumen se consume. La anotación depende de `r.silenciar`: que venza la última
     * toma no silencia la alarma (D-178(13), D-195(1)). También D-178(6), (8), D-234(10), (11), D-195(1).
     */
    @Test
    fun br096_alarmaRetiradaPorResolverseSuUltimaTomaPorOtraViaQuedaSilenciada() {
        val revisar = miembro(Regex("""\bsuspend\s+fun\s+revisar\s*\("""))
        val rama = Regex("""\br\.pendientes\.isEmpty\(\)\s*->\s*\{""").find(revisar)
            ?: fail("revisar no tiene la rama `r.pendientes.isEmpty() -> { ... }` que retira la notificación:\n$revisar")
        val abre = rama.range.last
        val cuerpo = revisar.substring(abre, cierreLlave(revisar, abre) + 1)
        val desde = Regex("""\brevisarAlarma\s*\(""").find(revisar)?.range?.first ?: abre
        val hasta = Regex("""\bwhen\b""").findAll(revisar).lastOrNull { it.range.first < abre }?.range?.first ?: abre
        val antesDeElegir = if (hasta > desde) revisar.substring(desde, hasta) else ""
        val anota = Regex("""\br\.silenciar\b[\s\S]*\b_silenciadas\b[\s\S]*\bms\b""")
        assertTrue(
            anota.containsMatchIn(cuerpo) || anota.containsMatchIn(antesDeElegir),
            "La rama de revisar que retira la notificación por quedarse sin pendientes no anota el instante en " +
                "_silenciadas cuando r.silenciar:\n$cuerpo",
        )
    }

    private fun cierreLlave(texto: String, desde: Int): Int {
        var nivel = 0
        for (i in desde until texto.length) {
            when (texto[i]) {
                '{' -> nivel++
                '}' -> if (--nivel == 0) return i
            }
        }
        fail("Llave sin cerrar en revisar")
    }

    private fun contexto(texto: String, en: Int): String =
        texto.substring(maxOf(0, en - 300), minOf(texto.length, en + 120))
}

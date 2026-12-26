package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas sobre el código fuente de las piezas de letra grande (D-208(3)(5)(8), D-211, D-212, D-213), con la
 * técnica de [FuentesDePrueba]: comprueban que las pantallas usan las reglas puras probadas en `TemaReglasTest`,
 * `CabeceraReglasTest`, `ComponentesReglasTest`, `PautasReglasTest`, `FondoDecorativoReglasTest` y
 * `SeccionesHoyReglasTest`, tal como fija la tabla «Escenarios y su pieza» de plan.md. Cómo se ve con letra máxima
 * (DV-C5, «Einnahmewecker», contraste) se comprueba en el móvil (intent.md).
 */
class UsoLetraGrandeReglasTest {
    private val componentes by lazy { FuentesDePrueba.leer("comun/Componentes.kt") }
    private val cabecera by lazy { FuentesDePrueba.leer("comun/Cabecera.kt") }
    private val tema by lazy { FuentesDePrueba.leer("comun/Tema.kt") }
    private val botones by lazy { FuentesDePrueba.leer("comun/Botones.kt") }
    private val fondo by lazy { FuentesDePrueba.leer("comun/FondoDecorativo.kt") }
    private val pautas by lazy { FuentesDePrueba.leer("comun/Pautas.kt") }
    private val fechas by lazy { FuentesDePrueba.leer("comun/Fechas.kt") }
    private val hoy by lazy { FuentesDePrueba.leer("hoy/PantallaHoy.kt") }

    private fun llama(texto: String, funcion: String) = Regex("""(?<![\w.])${Regex.escape(funcion)}\s*\(""").containsMatchIn(texto)

    /**
     * También D-213(2), D-211. Escenarios «Recuento junto al título de sección» y «Recuento debajo del título de sección»
     * de F006: `CabeceraSeccion` decide con [cabenJuntos] y la separación [SEPARACION_RECUENTO].
     */
    @Test
    fun f006_laCabeceraDeSeccionDecideElRecuentoConCabenJuntos() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(componentes, "CabeceraSeccion")
        assertTrue(llama(cuerpo, "cabenJuntos"), "CabeceraSeccion no usa cabenJuntos")
        assertTrue("SEPARACION_RECUENTO" in cuerpo, "CabeceraSeccion no usa SEPARACION_RECUENTO")
    }

    /** También D-212(2), §4.1. Escenario «Espaciado de las cabeceras de sección» de F012: `CabeceraSeccion` toma sus márgenes de [espaciado]. */
    @Test
    fun f012_laCabeceraDeSeccionTomaSusMargenesDelEspaciado() {
        assertTrue(llama(FuentesDePrueba.cuerpoFuncion(componentes, "CabeceraSeccion"), "espaciado"), "CabeceraSeccion no usa espaciado(")
    }

    /**
     * También D-213(4). Escenarios «Estado y hora prevista en una línea» y «Hora prevista en la línea siguiente» de
     * F011: `FilaCompacta` decide con [cabenJuntos] si «prevista HH:mm» pasa a la línea siguiente.
     */
    @Test
    fun f011_laFilaCompactaDecideLaHoraPrevistaConCabenJuntos() {
        assertTrue(llama(FuentesDePrueba.cuerpoFuncion(hoy, "FilaCompacta"), "cabenJuntos"), "FilaCompacta no usa cabenJuntos")
    }

    /** También D-211(1)–(3). Escenarios «Hoy con letra grande» y «Hoy sin letra grande» de F006: Hoy usa [es.botifam.ui.hoy.disposicionHoy]. */
    @Test
    fun f006_hoyDecideSuDisposicionConDisposicionHoy() {
        assertTrue(llama(hoy, "disposicionHoy"), "PantallaHoy.kt no usa disposicionHoy")
    }

    /**
     * También D-211(3). Escenario «Hoy con letra grande» de F006: Hoy pasa `alFinal` a su `ConBotonInferior`, y
     * `ConBotonInferior` usa `alFinal` para no fijar el botón abajo.
     */
    @Test
    fun f006_conLetraGrandeLaTomaNoPautadaVaAlFinalDelContenido() {
        val llamadas = FuentesDePrueba.llamadas(hoy, "ConBotonInferior")
        assertEquals(1, llamadas.size, "Se esperaba una sola llamada a ConBotonInferior( en PantallaHoy.kt")
        assertTrue(Regex("""\balFinal\s*=""").containsMatchIn(llamadas.single()), "Hoy no pasa alFinal a ConBotonInferior")
        val cuerpo = FuentesDePrueba.cuerpoFuncion(botones, "ConBotonInferior")
        assertTrue(Regex("""\balFinal\b""").containsMatchIn(cuerpo), "ConBotonInferior no usa alFinal")
    }

    /**
     * También D-211(5), D-212(2), §4.1. Escenario «Espaciado de Hoy con letra grande» de F006: el aviso de tomas sin
     * resolver y la tarjeta de atención toman su espaciado de [espaciado].
     */
    @Test
    fun f006_hoyTomaSuEspaciadoDelEspaciado() {
        assertTrue(llama(hoy, "espaciado"), "PantallaHoy.kt no usa espaciado(")
    }

    /**
     * También D-213(1). Escenarios «Datos de la toma en una fila» y «… con la etiqueta encima» de F006: P05 decide la
     * disposición de sus datos con [es.botifam.ui.hoy.etiquetasEncima] y [es.botifam.ui.hoy.palabras].
     */
    @Test
    fun f006_elDetalleDeTomaDecideLaEtiquetaConEtiquetasEncima() {
        assertTrue(llama(hoy, "etiquetasEncima"), "PantallaHoy.kt no usa etiquetasEncima")
        assertTrue(llama(hoy, "palabras"), "PantallaHoy.kt no usa palabras")
    }

    /**
     * También D-208(5), D-212(1)(4), H3. Escenarios «Tope de los títulos sobre el tamaño final», «… con escala lineal»,
     * «Título por debajo de su tope» y «Estilos sin tope» de F012: `TemaBotiFam` aplica [conTopes] a la tipografía.
     */
    @Test
    fun f012_elTemaAplicaLosTopesALaTipografia() {
        assertTrue(llama(FuentesDePrueba.cuerpoFuncion(tema, "TemaBotiFam"), "conTopes"), "TemaBotiFam no usa conTopes")
    }

    /** También SV-5, D-212(4). Escenario «Tope del antetítulo» de F012: `Antetitulo` usa [estiloAntetitulo]. */
    @Test
    fun f012_elAntetituloUsaSuEstiloConTope() {
        assertTrue(llama(FuentesDePrueba.cuerpoFuncion(cabecera, "Antetitulo"), "estiloAntetitulo"), "Antetitulo no usa estiloAntetitulo")
    }

    /**
     * También D-208(3), D-212(3), §5.1 (filas `IconoBoton`); supera el «16 dp fijos» de D-209(5). Escenarios «Icono …» de
     * F012: el icono de los botones toma su tamaño de [tamanoIcono].
     */
    @Test
    fun f012_elIconoDeLosBotonesCreceConSuTexto() {
        assertTrue(llama(FuentesDePrueba.cuerpoFuncion(botones, "IconoBoton"), "tamanoIcono"), "IconoBoton no usa tamanoIcono")
    }

    /**
     * También D-208(8), D-212(4), SV-8. Escenario «Fondo más tenue con letra grande» de F013: `FondoDecorativo` pasa la
     * escala de letra (`fontScale`) a [opacidadFondo].
     */
    @Test
    fun f013_elFondoPasaLaEscalaDeLetraASuOpacidad() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(fondo, "FondoDecorativo")
        assertTrue(llama(cuerpo, "opacidadFondo"), "FondoDecorativo no usa opacidadFondo")
        assertTrue("fontScale" in cuerpo, "FondoDecorativo no usa fontScale")
    }

    /**
     * También D-213(5). Escenario «Cantidad y unidad no se separan» de F006: las fechas cortas (`fechaDia`, `fechaLarga`
     * y `fechaCorta`) unen el día y el mes con [diaMes].
     */
    @Test
    fun f006_lasFechasCortasUnenDiaYMesConDiaMes() {
        for ((texto, funcion) in listOf(pautas to "fechaDia", pautas to "fechaLarga", fechas to "fechaCorta")) {
            assertTrue(llama(FuentesDePrueba.cuerpoFuncion(texto, funcion), "diaMes"), "$funcion no usa diaMes")
        }
    }

    // ---------- Añadidos en la verificación ----------

    /** Archivos de pantallas y componentes de `:ui` (sin ViewModels), donde se muestran los textos. */
    private val pantallas by lazy {
        FuentesDePrueba.raiz.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.name.endsWith("ViewModel.kt") }
            .associate { it.relativeTo(FuentesDePrueba.raiz).path to FuentesDePrueba.leerArchivo(it) }
    }

    /**
     * También D-213(5), plan.md respuesta 1 A («en cada punto de la interfaz donde se muestran»). Escenario «Cantidad y
     * unidad no se separan» de F006: ninguna pantalla muestra `nombreCompleto` ni `cantidadConUnidad(` directamente;
     * pasan por `nombreVisible` y `dosisVisible` (solo `comun/Pautas.kt` los define a partir de ellos). Las
     * ordenaciones con `comparable(` quedan fuera: no se muestran.
     */
    @Test
    fun f006_lasPantallasMuestranNombreYDosisSinSepararCantidades() {
        val directos = pantallas.filterKeys { it != "comun/Pautas.kt" }.flatMap { (ruta, texto) ->
            texto.lines().mapIndexedNotNull { i, l ->
                // Las ordenaciones (`comparable(…nombreCompleto)`) no se muestran y no cambian (plan.md, respuesta 1 A).
                val mostrado = Regex("""\bnombreCompleto\b""").containsMatchIn(l) && !Regex("""comparable\([^)]*nombreCompleto""").containsMatchIn(l)
                if (mostrado || llama(l, "cantidadConUnidad")) "$ruta:${i + 1}" else null
            }
        }
        assertTrue(directos.isEmpty(), "Muestran nombre o dosis sin sinSepararCantidades: $directos")
    }

    /**
     * También D-213(5), plan.md respuesta 1 A (a). Escenario «Cantidad y unidad no se separan» de F006: el diálogo de
     * retirar un miembro con tratamientos activos (P16) lista el nombre completo del medicamento
     * (`TratamientoActivo.medicamento`, que es `nombreCompleto`) sin separar su concentración.
     */
    @Test
    fun f006_elDialogoDeRetirarMiembroNoSeparaLaConcentracion() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("miembros/PantallasMiembros.kt"), "DialogoRetirada")
        val lineas = cuerpo.lines().filter { Regex("""\bit\.medicamento\b""").containsMatchIn(it) }
        assertTrue(lineas.isNotEmpty(), "DialogoRetirada ya no muestra it.medicamento: revisar el test")
        assertTrue(lineas.all { llama(it, "sinSepararCantidades") }, "DialogoRetirada muestra it.medicamento sin sinSepararCantidades")
    }

    /**
     * También D-213(5), plan.md respuesta 1 A (a). Escenario «Cantidad y unidad no se separan» de F006: el aviso de que
     * no se puede reactivar un medicamento retirado (`reactivar_med_repetido`) muestra su nombre completo sin separar la
     * concentración: lo guarda el ViewModel con `nombreVisible` o la pantalla lo pasa por `sinSepararCantidades`.
     */
    @Test
    fun f006_elAvisoDeReactivacionRechazadaNoSeparaLaConcentracion() {
        val vm = FuentesDePrueba.leer("botiquin/BotiquinViewModel.kt")
        val enViewModel = Regex("""_reactivacionRechazada\.value\s*=\s*\w+\.nombreVisible\b""").containsMatchIn(vm)
        val llamada = FuentesDePrueba.llamadas(FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("botiquin/PantallasBotiquin.kt"), "PantallaMedicamentosRetirados"), "stringResource")
            .single { "reactivar_med_repetido" in it }
        val enPantalla = llama(llamada, "sinSepararCantidades")
        assertTrue(enViewModel || enPantalla, "El aviso reactivar_med_repetido muestra el nombre sin sinSepararCantidades")
    }

    /**
     * También D-208(3), D-212(3), §5.1, plan.md respuesta 2 A. Escenarios «Icono …» de F012: cada pieza de la tabla de
     * §5.1 da a su icono el tamaño de SV-3, con `IconoConTexto`, `Icono(…, estiloTexto = …)` o `IconoBoton`.
     */
    @Test
    fun f012_losIconosDeLaTablaDeSV3CrecenConSuTexto() {
        fun crece(cuerpo: String) = llama(cuerpo, "IconoConTexto") || Regex("""\bestiloTexto\s*=""").containsMatchIn(cuerpo) || llama(cuerpo, "IconoBoton")
        val piezas = listOf(
            "comun/Componentes.kt" to "LineaEstado", "comun/Componentes.kt" to "Distintivo", "comun/Componentes.kt" to "Chip",
            "comun/Componentes.kt" to "SegmentadoHorizontal", "comun/Componentes.kt" to "SegmentadoVertical",
            "hoy/PantallaHoy.kt" to "PantallaHoy", "hoy/PantallaHoy.kt" to "TarjetaAtencion", "hoy/PantallaHoy.kt" to "AvisoPermiso",
            "hoy/PantallaHoy.kt" to "AvisosFila", "hoy/Posponer.kt" to "HojaPosponerToma",
            "botiquin/PantallasBotiquin.kt" to "Aviso",
            "botiquin/PantallasBotiquin.kt" to "PantallaDetalleMedicamento", "tratamientos/PantallasTratamientos.kt" to "PantallaTratamientos",
            "alarma/PantallaAlarma.kt" to "PantallaAlarma",
        )
        val sinSv3 = piezas.filterNot { (ruta, funcion) -> crece(FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer(ruta), funcion)) }
        assertTrue(sinSv3.isEmpty(), "Piezas de §5.1 sin icono de SV-3: $sinSv3")
        for (funcion in listOf("FilaCompacta", "FilaToma")) {
            assertTrue(llama(FuentesDePrueba.cuerpoFuncion(hoy, funcion), "AvisosFila"), "$funcion no usa AvisosFila para sus avisos")
        }
    }

    /**
     * También D-212(3), §5.1 «Quedan fijos», plan.md respuesta 2 A. Escenarios «Icono …» de F012: chevron, «‹», el
     * recuadro del medicamento, la ayuda de las pautas y «Quitar horario» no toman el tamaño de SV-3.
     */
    @Test
    fun f012_losIconosFijosNoCrecenConLaLetra() {
        val fijos = Regex("""ico_(chevron|atras|ayuda)\b""")
        val crecen = pantallas.flatMap { (ruta, texto) ->
            (FuentesDePrueba.llamadas(texto, "Icono") + FuentesDePrueba.llamadas(texto, "IconoConTexto"))
                .filter { fijos.containsMatchIn(it) && (Regex("""\bestiloTexto\s*=""").containsMatchIn(it) || it.startsWith("IconoConTexto")) }
                .map { "$ruta: ${it.take(60)}" }
        }
        assertTrue(crecen.isEmpty(), "Iconos fijos que crecen: $crecen")
        // El recuadro del medicamento (dentro de un Box centrado) y «Quitar horario» siguen con su tamaño en dp.
        val recuadros = pantallas.values.flatMap { FuentesDePrueba.llamadas(it, "Icono") }.filter { "ico_medicamento" in it }
        assertTrue(recuadros.isNotEmpty() && recuadros.none { Regex("""\bestiloTexto\s*=""").containsMatchIn(it) }, "El icono del recuadro del medicamento crece")
        val quitar = FuentesDePrueba.llamadas(FuentesDePrueba.leer("tratamientos/PantallasTratamientos.kt"), "Icono").filter { "quitar_horario" in it }
        assertTrue(quitar.size == 1 && Regex("""\b18\.dp\b""").containsMatchIn(quitar.single()) && "estiloTexto" !in quitar.single(), "«Quitar horario» no queda fijo en 18 dp")
    }

    // ---------- Corrección 2: D-213(7) e intervalos sin separar ----------

    /** Argumentos de primer nivel de una [llamada] (lo que va entre su primer paréntesis y el que lo cierra). */
    private fun argumentos(llamada: String): List<String> {
        val inicio = llamada.indexOf('(')
        val args = mutableListOf<String>()
        var nivel = 0
        val actual = StringBuilder()
        for (i in inicio + 1 until llamada.length) {
            val ch = llamada[i]
            when (ch) {
                '(', '{', '[' -> nivel++
                ')', '}', ']' -> if (nivel == 0) break else nivel--
            }
            if (ch == ',' && nivel == 0) { args += actual.toString().trim(); actual.clear() } else actual.append(ch)
        }
        if (actual.isNotBlank()) args += actual.toString().trim()
        return args
    }

    private val nombrado = Regex("""^(\w+)\s*=(?!=)""")

    /** Valor del argumento de [llamada] llamado [nombre] o, si va por posición, el de la posición [posicion] (desde 0). */
    private fun argumento(llamada: String, nombre: String, posicion: Int): String? {
        val args = argumentos(llamada)
        args.firstOrNull { nombrado.find(it)?.groupValues?.get(1) == nombre }?.let { return it.substringAfter('=').trim() }
        val posicionales = args.filter { nombrado.find(it) == null }
        return posicionales.getOrNull(posicion)
    }

    /** Desde `fun nombre(` hasta la siguiente declaración de primer nivel de [texto]. */
    private fun declaracion(texto: String, nombre: String): String {
        val m = Regex("""\bfun\s+(?:[\w.]+\.)?${Regex.escape(nombre)}\s*\(""").find(texto)
            ?: throw AssertionError("No se encuentra la función $nombre")
        val siguiente = Regex("""\n[@\p{L}]""").find(texto, m.range.last)?.range?.first ?: texto.length
        return texto.substring(m.range.first, siguiente)
    }

    /**
     * También D-213(7), D-212(3), plan.md corrección 2. Escenarios «Icono que no deja caber una palabra» e «Icono con
     * SV-3 cuando la palabra cabe» de F012: `IconoConTexto` decide el tamaño de su icono con [tamanoIconoSinPartir], a
     * partir de la palabra más larga de `textoMedido` (`anchoPalabraMasLarga`).
     */
    @Test
    fun f012_iconoConTextoDecideSuTamanoConTamanoIconoSinPartir() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(componentes, "IconoConTexto")
        assertTrue(llama(cuerpo, "tamanoIconoSinPartir"), "IconoConTexto no usa tamanoIconoSinPartir")
        assertTrue(llama(cuerpo, "anchoPalabraMasLarga"), "IconoConTexto no usa anchoPalabraMasLarga")
        assertTrue(Regex("""\btextoMedido\b""").containsMatchIn(cuerpo), "IconoConTexto no usa textoMedido")
    }

    /**
     * También D-213(7), plan.md corrección 2 («Cómo se mide»). Escenarios «Icono que no deja caber una palabra» e «Icono
     * con SV-3 cuando la palabra cabe» de F012: la palabra más larga sale de [es.botifam.ui.hoy.palabras] (U+00A0 no
     * separa), medida en una sola línea (`maxLines = 1`, `softWrap = false`).
     */
    @Test
    fun f012_laPalabraMasLargaSeMideConPalabrasEnUnaLinea() {
        val decl = declaracion(componentes, "anchoPalabraMasLarga")
        assertTrue(llama(decl, "palabras"), "anchoPalabraMasLarga no parte el texto con palabras(")
        assertTrue(Regex("""\bmaxLines\s*=\s*1\b""").containsMatchIn(decl), "anchoPalabraMasLarga no mide con maxLines = 1")
        assertTrue(Regex("""\bsoftWrap\s*=\s*false\b""").containsMatchIn(decl), "anchoPalabraMasLarga no mide con softWrap = false")
    }

    /**
     * También D-213(7), plan.md corrección 2 (tabla, fila `IconoConTexto`). Escenarios «Icono que no deja caber una
     * palabra» e «Icono con SV-3 cuando la palabra cabe» de F012: cada llamada a `IconoConTexto` pasa el texto que
     * acompaña (`textoMedido`, por nombre o en su posición), no vacío.
     */
    @Test
    fun f012_todasLasLlamadasAIconoConTextoPasanSuTexto() {
        val llamadas = pantallas.flatMap { (ruta, texto) -> FuentesDePrueba.llamadas(texto, "IconoConTexto").map { ruta to it } }
        assertTrue(llamadas.isNotEmpty(), "No se encuentran llamadas a IconoConTexto: revisar el test")
        val sinTexto = llamadas.filter { (_, l) -> argumento(l, "textoMedido", 5).let { it == null || it == "\"\"" } }
            .map { (ruta, l) -> "$ruta: ${l.take(90).replace('\n', ' ')}" }
        assertTrue(sinTexto.isEmpty(), "Llamadas a IconoConTexto sin textoMedido (${sinTexto.size}):\n${sinTexto.joinToString("\n")}")
    }

    /**
     * También D-213(7), plan.md corrección 2 (tabla, fila `IconoBoton`). Escenarios «Icono que no deja caber una
     * palabra» e «Icono con SV-3 cuando la palabra cabe» de F012: `IconoBoton` decide con [tamanoIconoSinPartir].
     */
    @Test
    fun f012_iconoBotonDecideSuTamanoConTamanoIconoSinPartir() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(botones, "IconoBoton")
        assertTrue(llama(cuerpo, "tamanoIconoSinPartir"), "IconoBoton no usa tamanoIconoSinPartir")
        assertTrue(llama(cuerpo, "anchoPalabraMasLarga") || llama(cuerpo, "palabras"), "IconoBoton no mide la palabra más larga de su texto")
    }

    /**
     * También D-213(7), plan.md corrección 2 (tabla, fila `IconoBoton`). Escenarios «Icono que no deja caber una
     * palabra» e «Icono con SV-3 cuando la palabra cabe» de F012: cada llamada a `IconoBoton` pasa la etiqueta del
     * botón (`texto`, por nombre o en su posición), no vacía.
     */
    @Test
    fun f012_todasLasLlamadasAIconoBotonPasanSuTexto() {
        val llamadas = pantallas.flatMap { (ruta, texto) -> FuentesDePrueba.llamadas(texto, "IconoBoton").map { ruta to it } }
        assertTrue(llamadas.isNotEmpty(), "No se encuentran llamadas a IconoBoton: revisar el test")
        val sinTexto = llamadas.filter { (_, l) -> argumento(l, "texto", 1).let { it == null || it == "\"\"" } }
            .map { (ruta, l) -> "$ruta: ${l.take(90).replace('\n', ' ')}" }
        assertTrue(sinTexto.isEmpty(), "Llamadas a IconoBoton sin texto (${sinTexto.size}):\n${sinTexto.joinToString("\n")}")
    }

    /**
     * También D-213(7), plan.md corrección 2 (tabla, fila `Icono(…, estiloTexto)`). Escenarios «Icono que no deja caber
     * una palabra» e «Icono con SV-3 cuando la palabra cabe» de F012: `SegmentadoVertical` y `AvisoPermiso` deciden su
     * icono con [tamanoIconoSinPartir].
     */
    @Test
    fun f012_segmentadoVerticalYAvisoPermisoDecidenSuIconoConTamanoIconoSinPartir() {
        val piezas = listOf(componentes to "SegmentadoVertical", hoy to "AvisoPermiso")
        val sin = piezas.filterNot { (texto, f) -> llama(FuentesDePrueba.cuerpoFuncion(texto, f), "tamanoIconoSinPartir") }.map { it.second }
        assertTrue(sin.isEmpty(), "No usan tamanoIconoSinPartir: $sin")
    }

    /**
     * También D-213(7), plan.md corrección 2 («Ninguna llamada a `Icono(…, estiloTexto = …)` va sin `tamanoFinal`»).
     * Escenarios «Icono que no deja caber una palabra» e «Icono con SV-3 cuando la palabra cabe» de F012.
     */
    @Test
    fun f012_losIconosQueAcompananAUnTextoRecibenSuTamanoFinal() {
        val conEstilo = pantallas.flatMap { (ruta, texto) ->
            FuentesDePrueba.llamadas(texto, "Icono").filter { argumento(it, "estiloTexto", 5) != null }.map { ruta to it }
        }
        assertTrue(conEstilo.isNotEmpty(), "No se encuentran llamadas a Icono(…, estiloTexto = …): revisar el test")
        val sinFinal = conEstilo.filter { (_, l) -> argumento(l, "tamanoFinal", 6).let { it == null || it == "null" } }
            .map { (ruta, l) -> "$ruta: ${l.take(90).replace('\n', ' ')}" }
        assertTrue(sinFinal.isEmpty(), "Icono(…, estiloTexto = …) sin tamanoFinal (${sinFinal.size}):\n${sinFinal.joinToString("\n")}")
    }

    /**
     * También D-213(5) (precisión del 2026-12-20), plan.md corrección 2. Escenario «Intervalo y su unidad no se separan»
     * de F006: en `resumenPauta` y `partesPauta`, el texto del intervalo pasa por [sinSepararCantidades].
     */
    @Test
    fun f006_losIntervalosDeLasPautasPasanPorSinSepararCantidades() {
        for (funcion in listOf("resumenPauta", "partesPauta")) {
            val cuerpo = FuentesDePrueba.cuerpoFuncion(pautas, funcion)
            val desde = cuerpo.indexOf("is Pauta.Intervalo")
            assertTrue(desde >= 0, "$funcion ya no tiene la rama Pauta.Intervalo: revisar el test")
            val hasta = cuerpo.indexOf("is Pauta.", desde + 1).let { if (it < 0) cuerpo.length else it }
            val rama = cuerpo.substring(desde, hasta)
            assertTrue(llama(rama, "sinSepararCantidades"), "$funcion no pasa el intervalo por sinSepararCantidades:\n$rama")
        }
    }

    /**
     * También D-213(5), plan.md corrección 2 («ya da “cada 8 h” y “cada 30 min” … en los 8 idiomas»). Escenario
     * «Intervalo y su unidad no se separan» de F006: con `cada_horas` (8), `cada_minutos` (30) y `cada_horas_minutos`
     * (8, 30) de cada idioma, [sinSepararCantidades] une cada cifra con lo que la sigue.
     */
    @Test
    fun f006_enLosOchoIdiomasElIntervaloNoSeparaLaCifraDeSuUnidad() {
        val idiomas = listOf("values", "values-ca", "values-de", "values-en", "values-eu", "values-fr", "values-gl", "values-pt")
        val fallos = idiomas.flatMap { idioma ->
            val xml = java.io.File("src/commonMain/composeResources/$idioma/strings.xml")
            assertTrue(xml.isFile, "No existe ${xml.absolutePath}")
            val textos = xml.readText()
            fun cadena(nombre: String) = Regex("""<string name="$nombre">([^<]*)</string>""").find(textos)?.groupValues?.get(1)
                ?: throw AssertionError("Falta $nombre en $idioma")
            listOf(
                cadena("cada_horas").replace("%1\$d", "8") to listOf("8"),
                cadena("cada_minutos").replace("%1\$d", "30") to listOf("30"),
                cadena("cada_horas_minutos").replace("%1\$d", "8").replace("%2\$d", "30") to listOf("8", "30"),
            ).mapNotNull { (texto, cifras) ->
                val r = sinSepararCantidades(texto)
                if (cifras.all { "$it${'\u00A0'}" in r }) null else "$idioma: «$r»"
            }
        }
        assertTrue(fallos.isEmpty(), "Intervalos con la cifra separada de su unidad: $fallos")
    }
}

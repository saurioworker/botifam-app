package es.botifam.ui.historial

import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.hoy.FilasDePrueba
import es.botifam.ui.hoy.FilasDePrueba.ana
import es.botifam.ui.hoy.FilasDePrueba.fila
import es.botifam.ui.hoy.FilasDePrueba.ibu
import es.botifam.ui.hoy.FilasDePrueba.medicamento
import es.botifam.ui.hoy.FilasDePrueba.miembro
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Tests de reglas de los registros del historial y la limpieza (F011). */
class LimpiezaReglasTest {
    private val viejaA = fila(10, 8, EstadoToma.Realizada, tratamiento = "a")
    private val nuevaA = fila(14, 8, EstadoToma.Omitida, tratamiento = "a")
    private val nuevaB = fila(14, 9, EstadoToma.Realizada, tratamiento = "b")
    private val pendiente = fila(15, 8, EstadoToma.Pendiente, tratamiento = "b")
    private val todos = registros(listOf(viejaA, pendiente, nuevaB, nuevaA))
    private val zona = FilasDePrueba.madrid

    /** También D-155. Apartado «Historial» de F011. */
    @Test
    fun br080_elHistorialExcluyeLasPendientesYVaDeLaMasRecienteALaMasAntigua() {
        assertEquals(listOf(nuevaB, nuevaA, viejaA), todos)
    }

    /** También D-079. Los tres alcances con el filtro en «Todos»; apartado «Limpieza» de F011. */
    @Test
    fun br084_cadaAlcanceSeleccionaSusRegistros() {
        assertEquals(listOf(viejaA), seleccionLimpieza(todos, miembroId = null, alcance = Alcance.AntesDe, LocalDate(2026, 11, 14), null, zona))
        assertEquals(listOf(nuevaA, viejaA), seleccionLimpieza(todos, miembroId = null, alcance = Alcance.Tratamiento, LocalDate(2026, 11, 14), "a", zona))
        assertEquals(emptyList(), seleccionLimpieza(todos, miembroId = null, alcance = Alcance.Tratamiento, LocalDate(2026, 11, 14), null, zona))
        assertEquals(3, seleccionLimpieza(todos, miembroId = null, alcance = Alcance.Todo, LocalDate(2026, 11, 14), null, zona).size)
    }

    private fun realizadaA(f: es.botifam.ui.hoy.HoyViewModel.Fila, dia: Int, hh: Int, mm: Int) =
        f.copy(toma = f.toma.copy(horaReal = LocalDateTime(2026, 11, dia, hh, mm).toInstant(zona)))

    // Prevista el 13 a las 23:30 y realizada el 14 a las 00:10: cuenta como del 14 (D-155).
    private val tardia = realizadaA(fila(13, 23, EstadoToma.Realizada, tratamiento = "c").let { it.copy(toma = it.toma.copy(previsto = LocalDateTime(2026, 11, 13, 23, 30).toInstant(zona))) }, 14, 0, 10)
    // Omitida, prevista el 13 a las 23:30: cuenta como del 13.
    private val omitidaLimite = fila(13, 23, EstadoToma.Omitida, tratamiento = "d").let { it.copy(toma = it.toma.copy(previsto = LocalDateTime(2026, 11, 13, 23, 30).toInstant(zona))) }
    // Prevista el 14 a las 00:30 y realizada antes, el 13 a las 23:50: cuenta como del 13.
    private val adelantada = realizadaA(fila(14, 0, EstadoToma.Realizada, tratamiento = "e").let { it.copy(toma = it.toma.copy(previsto = LocalDateTime(2026, 11, 14, 0, 30).toInstant(zona))) }, 13, 23, 50)

    /** También D-155. Escenarios «Toma realizada al día siguiente de su hora prevista» y «Toma omitida en el límite» de F011. */
    @Test
    fun br084_unaRealizadaCuentaPorSuHoraRealYUnaOmitidaPorLaPrevista() {
        assertEquals(LocalDate(2026, 11, 14), momento(tardia.toma).toLocalDateTime(zona).date)
        assertEquals(LocalDate(2026, 11, 13), momento(omitidaLimite.toma).toLocalDateTime(zona).date)
        assertEquals(LocalDate(2026, 11, 13), momento(adelantada.toma).toLocalDateTime(zona).date)
    }

    /** D-155. Apartado «Historial» de F011. */
    @Test
    fun f011_elOrdenSigueLaHoraReal() {
        assertEquals(listOf(tardia, adelantada, omitidaLimite), registros(listOf(omitidaLimite, tardia, adelantada)))
    }

    /** También D-155. Escenarios «Limpiar por fecha», «Toma realizada al día siguiente de su hora prevista» y «Toma omitida en el límite» de F011. */
    @Test
    fun br084_limpiarPorFechaUsaLaHoraRealYConservaElPropioDia() {
        val limite = registros(listOf(tardia, omitidaLimite, adelantada))
        assertEquals(listOf(adelantada, omitidaLimite), seleccionLimpieza(limite, miembroId = null, alcance = Alcance.AntesDe, LocalDate(2026, 11, 14), null, zona))
    }

    // --- Limpieza por miembro (D-158, D-159) ---------------------------------------------------------------

    private val luis = miembro("luis", "Luis")
    private val marta = miembro("marta", "Marta", retirado = true)
    private val aspirina = medicamento("asp", "Aspirina")
    private val primeroDeOctubre = LocalDate(2026, 10, 1)

    // Ana: tratamiento de aspirina «ta»; Luis: ibuprofeno «tl»; Marta (retirada): ibuprofeno finalizado «tm».
    private val anaVieja1 = fila(20, 8, EstadoToma.Realizada, tratamiento = "ta", medicamento = aspirina, mes = 9)
    private val anaVieja2 = fila(25, 8, EstadoToma.Omitida, tratamiento = "ta", medicamento = aspirina, mes = 9)
    private val anaNueva = fila(5, 8, EstadoToma.Realizada, tratamiento = "ta", medicamento = aspirina, mes = 10)
    private val anaPendiente = fila(7, 8, EstadoToma.Pendiente, tratamiento = "ta", medicamento = aspirina, mes = 10)
    private val luisVieja = fila(22, 9, EstadoToma.Realizada, tratamiento = "tl", miembro = luis, mes = 9)
    private val luisNueva = fila(6, 9, EstadoToma.Realizada, tratamiento = "tl", miembro = luis, mes = 10)
    private val martaVieja = fila(15, 9, EstadoToma.Realizada, tratamiento = "tm", miembro = marta, finalizado = true, mes = 9)

    /** Historial con todos los miembros, de la más reciente a la más antigua. */
    private val historial = registros(listOf(anaVieja1, luisVieja, anaPendiente, martaVieja, anaNueva, anaVieja2, luisNueva))

    private fun seleccion(miembroId: String?, alcance: Alcance, tratamientoId: String? = null) =
        seleccionLimpieza(historial, miembroId = miembroId, alcance = alcance, primeroDeOctubre, tratamientoId, zona)

    /** También D-077, D-158. Escenario «Filtrar el historial por miembro» de F011. */
    @Test
    fun br075_conUnMiembroFiltradoElHistorialSoloMuestraSusRegistros() {
        assertEquals(listOf(anaNueva, anaVieja2, anaVieja1), deMiembro(historial, "ana"))
    }

    /** También D-158: con «Todos», también los registros de los miembros retirados. */
    @Test
    fun br075_conElFiltroEnTodosElHistorialMuestraLosDeTodosLosMiembrosIncluidosLosRetirados() {
        assertEquals(historial, deMiembro(historial, null))
    }

    /** También D-155, D-158. Escenario «Limpiar por fecha con un miembro filtrado» de F011. */
    @Test
    fun br084_limpiarPorFechaConUnMiembroFiltradoSoloSeleccionaSusRegistrosAnteriores() {
        assertEquals(listOf(anaVieja2, anaVieja1), seleccion("ana", Alcance.AntesDe))
    }

    /** También D-158. Escenario «Limpiar por fecha con un miembro filtrado» de F011: se conservan los de Luis. */
    @Test
    fun br084_limpiarPorFechaConUnMiembroFiltradoConservaLosDeOtroMiembro() {
        val sel = seleccion("ana", Alcance.AntesDe)
        assertTrue(luisVieja !in sel && martaVieja !in sel)
    }

    /** También D-079, D-158. Escenario «Limpieza general con un miembro filtrado» de F011. */
    @Test
    fun br084_limpiezaGeneralConUnMiembroFiltradoSoloSeleccionaSusRegistros() {
        assertEquals(listOf(anaNueva, anaVieja2, anaVieja1), seleccion("ana", Alcance.Todo))
    }

    /** También D-079, D-158. Escenario «Limpieza general» de F011: el recuento abarca a todos los miembros. */
    @Test
    fun br084_limpiezaGeneralConElFiltroEnTodosSeleccionaTodoElHistorial() {
        assertEquals(6, seleccion(null, Alcance.Todo).size)
    }

    /** También D-158, BR-081. Escenario «Limpiar por fecha registros de un miembro retirado» de F011. */
    @Test
    fun br084_limpiarPorFechaConElFiltroEnTodosIncluyeLosDeUnMiembroRetirado() {
        assertEquals(listOf(anaVieja2, luisVieja, anaVieja1, martaVieja), seleccion(null, Alcance.AntesDe))
    }

    /** También D-158. Escenario «Limpiar un tratamiento con el filtro en «Todos»» de F011. */
    @Test
    fun br084_limpiarUnTratamientoConElFiltroEnTodosSoloSeleccionaLosDeEseTratamiento() {
        assertEquals(listOf(anaNueva, anaVieja2, anaVieja1), seleccion(null, Alcance.Tratamiento, "ta"))
    }

    /** También D-158: los registros de un miembro retirado se limpian por tratamiento. */
    @Test
    fun br084_limpiarElTratamientoDeUnMiembroRetiradoConElFiltroEnTodosLoSelecciona() {
        assertEquals(listOf(martaVieja), seleccion(null, Alcance.Tratamiento, "tm"))
    }

    /** También D-158: una selección de tratamiento que queda fuera del filtro no elimina nada de otro miembro. */
    @Test
    fun br084_limpiarUnTratamientoDeOtroMiembroQueElFiltradoNoSeleccionaNada() {
        assertEquals(emptyList(), seleccion("ana", Alcance.Tratamiento, "tl"))
    }

    /** También BR-080, D-158: una pendiente no es un registro y nunca se limpia. */
    @Test
    fun br084_laLimpiezaConUnMiembroFiltradoNuncaSeleccionaPendientes() {
        val conPendiente = listOf(anaPendiente, anaNueva, luisNueva)
        assertEquals(listOf(anaNueva), seleccionLimpieza(conPendiente, miembroId = "ana", alcance = Alcance.Todo, primeroDeOctubre, null, zona))
    }

    // Selector de tratamientos (D-158, D-159): Ana tiene aspirina pautada (4 registros y 1 pendiente), 3 no
    // pautadas de aspirina y un ibuprofeno finalizado con 1; Luis, ibuprofeno con 2; Marta (retirada), 1.
    private val opcionesBase = buildList {
        (1..4).forEach { add(fila(it, 8, EstadoToma.Realizada, tratamiento = "ta", medicamento = aspirina)) }
        add(fila(5, 8, EstadoToma.Pendiente, tratamiento = "ta", medicamento = aspirina))
        (1..3).forEach { add(fila(it, 12, EstadoToma.Realizada, tratamiento = "tad", medicamento = aspirina, aDemanda = true)) }
        add(fila(2, 9, EstadoToma.Omitida, tratamiento = "tf", medicamento = ibu, finalizado = true))
        (1..2).forEach { add(fila(it, 10, EstadoToma.Realizada, tratamiento = "tl", miembro = luis)) }
        add(fila(1, 11, EstadoToma.Realizada, tratamiento = "tm", miembro = marta, finalizado = true))
    }
    private val paraSelector = registros(opcionesBase)

    /** También D-158. Escenario «Tratamientos ofrecidos con un miembro filtrado» de F011. */
    @Test
    fun br084_conUnMiembroFiltradoSoloSeOfrecenSusTratamientos() {
        assertEquals(setOf("ta", "tad", "tf"), tratamientosOfrecidos(paraSelector, "ana").map { it.tratamiento.id }.toSet())
    }

    /** También D-158. Apartado «Limpieza» de F011: activos o finalizados, siempre que tengan registros. */
    @Test
    fun br084_seOfreceUnTratamientoFinalizadoConRegistros() {
        val finalizado = tratamientosOfrecidos(paraSelector, "ana").single { it.tratamiento.id == "tf" }
        assertEquals(1, finalizado.registros)
    }

    /** También D-158, BR-081. Escenario «Tratamientos de un miembro retirado en el selector» de F011. */
    @Test
    fun br084_conElFiltroEnTodosSeOfreceElTratamientoFinalizadoDeUnMiembroRetirado() {
        val deMarta = tratamientosOfrecidos(paraSelector, null).single { it.tratamiento.id == "tm" }
        assertEquals(Triple(marta, ibu, 1), Triple(deMarta.miembro, deMarta.medicamento, deMarta.registros))
    }

    /** También D-159, D-152. Escenario «Limpiar solo las tomas no pautadas» de F011: dos opciones, con su recuento. */
    @Test
    fun br088_lasTomasNoPautadasSeOfrecenAparteConElDistintivoNoPautadas() {
        val deAspirina = tratamientosOfrecidos(paraSelector, "ana").filter { it.medicamento == aspirina }
        assertEquals(listOf(Triple("ta", 4, false), Triple("tad", 3, true)), deAspirina.map { Triple(it.tratamiento.id, it.registros, it.noPautadas) })
    }

    /** También BR-080. El recuento de cada opción no cuenta las pendientes. */
    @Test
    fun br084_elRecuentoDeCadaTratamientoOfrecidoNoCuentaPendientes() {
        val pautado = tratamientosOfrecidos(opcionesBase, "ana").single { it.tratamiento.id == "ta" }
        assertEquals(4, pautado.registros)
    }

    /**
     * También D-159. Orden de `plan.md`: medicamento, miembro y, a igualdad, el pautado antes que el «a demanda»
     * (como en el escenario «Limpiar solo las tomas no pautadas» de F011).
     */
    @Test
    fun br084_losTratamientosOfrecidosVanPorMedicamentoYMiembroConElPautadoPrimero() {
        assertEquals(listOf("ta", "tad", "tf", "tl", "tm"), tratamientosOfrecidos(paraSelector, null).map { it.tratamiento.id })
    }

    /** También BR-088, BR-085, D-159. Escenario «Limpiar solo las tomas no pautadas» de F011: se eliminan solo esas tres. */
    @Test
    fun br088_limpiarElTratamientoANoPautadasSoloSeleccionaLasTomasNoPautadas() {
        val sel = seleccionLimpieza(paraSelector, miembroId = "ana", alcance = Alcance.Tratamiento, primeroDeOctubre, "tad", zona)
        assertEquals(3, sel.size)
        assertTrue(sel.all { it.tratamiento.id == "tad" })
    }

    // A quién afecta (D-158, D-159).
    private val opcionAspirina = OpcionTratamiento(anaNueva.tratamiento, ana, aspirina, 4)
    private val opcionNoPautadas = OpcionTratamiento(
        fila(1, 12, EstadoToma.Realizada, tratamiento = "tad", medicamento = aspirina, aDemanda = true).tratamiento, ana, aspirina, 3,
    )

    /** También D-158. Escenario «Limpieza general» de F011: «de todos los miembros». */
    @Test
    fun br084_conElFiltroEnTodosLaExplicacionNombraATodosLosMiembros() {
        assertEquals(Afectado.TodosLosMiembros, afectadoDelFiltro(null))
    }

    /** También D-158. Escenario «Filtro elegido en Hoy» de F011. */
    @Test
    fun br084_conUnMiembroFiltradoLaExplicacionNombraAEseMiembro() {
        assertEquals(Afectado.DeMiembro(ana), afectadoDelFiltro(ana))
    }

    /** También D-158. Escenario «Limpiar por fecha con un miembro filtrado» de F011: «10 registros de Ana». */
    @Test
    fun br084_laConfirmacionDeLimpiarPorFechaNombraAlMiembroFiltrado() {
        assertEquals(Afectado.DeMiembro(ana), afectadoConfirmacion(Alcance.AntesDe, ana, null))
    }

    /** También D-158. Escenario «Limpiar por fecha registros de un miembro retirado» de F011. */
    @Test
    fun br084_laConfirmacionDeLimpiarPorFechaConElFiltroEnTodosNombraATodosLosMiembros() {
        assertEquals(Afectado.TodosLosMiembros, afectadoConfirmacion(Alcance.AntesDe, null, null))
    }

    /** También D-079, D-158. Escenario «Limpieza general» de F011: «124 registros de todos los miembros». */
    @Test
    fun br084_laConfirmacionDeLaLimpiezaGeneralConElFiltroEnTodosNombraATodosLosMiembros() {
        assertEquals(Afectado.TodosLosMiembros, afectadoConfirmacion(Alcance.Todo, null, null))
    }

    /** También D-079, D-158. Escenario «Limpieza general con un miembro filtrado» de F011: «30 registros de Ana». */
    @Test
    fun br084_laConfirmacionDeLaLimpiezaGeneralConUnMiembroFiltradoNombraAEseMiembro() {
        assertEquals(Afectado.DeMiembro(ana), afectadoConfirmacion(Alcance.Todo, ana, null))
    }

    /** También D-158. Escenario «Limpiar un tratamiento con el filtro en «Todos»» de F011: «Aspirina de Ana». */
    @Test
    fun br084_laConfirmacionDeUnTratamientoConElFiltroEnTodosNombraElTratamientoConSuMiembro() {
        assertEquals(Afectado.DeTratamiento(opcionAspirina), afectadoConfirmacion(Alcance.Tratamiento, null, opcionAspirina))
    }

    /** También D-158: con un miembro filtrado, la confirmación de un tratamiento también nombra el tratamiento. */
    @Test
    fun br084_laConfirmacionDeUnTratamientoConUnMiembroFiltradoNombraElTratamiento() {
        assertEquals(Afectado.DeTratamiento(opcionAspirina), afectadoConfirmacion(Alcance.Tratamiento, ana, opcionAspirina))
    }

    /** También BR-084, D-159. Escenario «Limpiar solo las tomas no pautadas» de F011: «Aspirina de Ana · No pautadas». */
    @Test
    fun br088_laConfirmacionDeLasTomasNoPautadasLlevaElDistintivo() {
        val afectado = afectadoConfirmacion(Alcance.Tratamiento, null, opcionNoPautadas)
        assertEquals(Afectado.DeTratamiento(opcionNoPautadas), afectado)
        assertTrue((afectado as Afectado.DeTratamiento).opcion.noPautadas)
    }

    // --- Historial de un tratamiento (P23, D-185) ---------------------------------------------------------

    /** Todas las filas, en cualquier estado y desordenadas, como llegan a la pantalla. */
    private val todasLasFilas = listOf(anaVieja1, luisVieja, anaPendiente, martaVieja, anaNueva, anaVieja2, luisNueva)

    /** También BR-080, D-155. Escenario «Ver el historial de un tratamiento» de F011: solo las suyas, de la más reciente a la más antigua. */
    @Test
    fun d185_elHistorialDeUnTratamientoSoloMuestraSusRealizadasYOmitidasDeLaMasRecienteALaMasAntigua() {
        assertEquals(listOf(anaNueva, anaVieja2, anaVieja1), deTratamiento(todasLasFilas, "ta"))
    }

    /** También D-077, D-158. El historial de un tratamiento no tiene filtro de miembro: incluye el de un miembro retirado. */
    @Test
    fun d185_elHistorialDeUnTratamientoNoSeFiltraPorMiembro() {
        assertEquals(listOf(martaVieja), deTratamiento(todasLasFilas, "tm"))
        assertEquals(listOf(luisNueva, luisVieja), deTratamiento(todasLasFilas, "tl"))
    }

    /** D-155. El orden del historial de un tratamiento sigue la hora real de las realizadas, como Más › Historial. */
    @Test
    fun d185_elHistorialDeUnTratamientoOrdenaPorLaHoraReal() {
        val omitida = fila(13, 23, EstadoToma.Omitida, tratamiento = "x").let { it.copy(toma = it.toma.copy(previsto = LocalDateTime(2026, 11, 13, 23, 30).toInstant(zona))) }
        val tardia = realizadaA(fila(13, 22, EstadoToma.Realizada, tratamiento = "x"), 14, 0, 10)
        val adelantada = realizadaA(fila(14, 1, EstadoToma.Realizada, tratamiento = "x"), 13, 23, 50)
        assertEquals(listOf(tardia, adelantada, omitida), deTratamiento(listOf(omitida, tardia, adelantada), "x"))
    }

    /** Escenario «Historial de un tratamiento vacío» de F011: sin realizadas ni omitidas no hay registros, aunque tenga pendientes. */
    @Test
    fun f011_elHistorialDeUnTratamientoSinRegistrosEstaVacio() {
        assertEquals(emptyList(), deTratamiento(listOf(anaPendiente, luisNueva), "ta"))
    }
}

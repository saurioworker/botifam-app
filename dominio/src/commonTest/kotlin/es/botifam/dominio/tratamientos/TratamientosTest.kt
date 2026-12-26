package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.botiquin.cantidadConUnidad
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.RepositorioGrupoEnMemoria
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.miembros.RepositorioMiembrosEnMemoria
import es.botifam.dominio.miembros.TratamientosFalsos
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Doble en memoria; si recibe las tomas, borra las pendientes como lo hace la base de datos. */
class RepositorioTratamientosEnMemoria(
    var tomas: MutableStateFlow<List<es.botifam.dominio.tomas.Toma>>? = null,
    /** Marcas del doble de tomas (`RepositorioTomasEnMemoria.marcas`), para imitar el disparador de D-160. */
    var marcas: MutableList<Pair<String, Instant>>? = null,
    /** Consumos del doble de tomas (`RepositorioTomasEnMemoria.consumos`), que `eliminar` borra con sus tomas. */
    var consumos: MutableList<es.botifam.dominio.tomas.Consumo>? = null,
) : RepositorioTratamientos {
    val lista = MutableStateFlow<List<Tratamiento>>(emptyList())
    override fun observar(): Flow<List<Tratamiento>> = lista
    override suspend fun todos() = lista.value
    override suspend fun insertar(tratamiento: Tratamiento) { lista.value += tratamiento }

    private fun cambiar(id: String, f: (Tratamiento) -> Tratamiento) { lista.value = lista.value.map { if (it.id == id) f(it) else it } }
    private fun borrarPendientes(id: String, desde: Instant) {
        tomas?.let { t ->
            val borradas = t.value.filter { it.tratamientoId == id && it.estado == es.botifam.dominio.tomas.EstadoToma.Pendiente && it.previsto >= desde }
            marcas?.let { es.botifam.dominio.tomas.marcarPospuestas(it, borradas) }
            t.value = t.value - borradas.toSet()
        }
    }

    /** Un cambio de pauta borra las marcas de tomas pospuestas desde su entrada en vigor (D-160, F009). */
    private fun quitarMarcasPospuestasDesde(id: String, desde: Instant) {
        tomas?.let { t -> t.value = t.value.map { if (it.tratamientoId == id && it.previstoPauta?.let { p -> p >= desde } == true) it.copy(previstoPauta = null) else it } }
    }
    override suspend fun actualizarDescriptivos(id: String, motivo: String?, observaciones: String?, conAlarma: Boolean) =
        cambiar(id) { it.copy(motivo = motivo, observaciones = observaciones, conAlarma = conAlarma) }
    override suspend fun cambiarFin(id: String, fin: LocalDate?, borrarDesde: Instant?) {
        cambiar(id) { it.copy(fin = fin) }
        borrarDesde?.let { borrarPendientes(id, it) }
    }
    override suspend fun cambiarPauta(id: String, pauta: Pauta, desde: Instant, omitirAtrasadas: Boolean) {
        cambiar(id) { it.copy(pauta = pauta, programada = null) }
        quitarMarcasPospuestasDesde(id, desde)
        borrarPendientes(id, desde)
        if (omitirAtrasadas) tomas?.let { t ->
            t.value = t.value.map { if (it.tratamientoId == id && it.estado == es.botifam.dominio.tomas.EstadoToma.Pendiente) it.copy(estado = es.botifam.dominio.tomas.EstadoToma.Omitida) else it }
        }
    }
    override suspend fun programarPauta(id: String, programada: PautaProgramada) {
        cambiar(id) { it.copy(programada = programada) }
        quitarMarcasPospuestasDesde(id, programada.desde)
        borrarPendientes(id, programada.desde)
    }
    override suspend fun cancelarProgramada(id: String) {
        val desde = lista.value.first { it.id == id }.programada!!.desde
        cambiar(id) { it.copy(programada = null) }
        borrarPendientes(id, desde)
    }
    override suspend fun promoverProgramada(id: String) = cambiar(id) { it.copy(pauta = it.programada!!.pauta, programada = null) }
    override suspend fun finalizar(id: String, en: Instant) {
        cambiar(id) { it.copy(finalizadoEn = en) }
        borrarPendientes(id, en)
    }
    /** Como la base de datos (BR-027a): el tratamiento, sus tomas con sus consumos y sus marcas; nada si es «a demanda». */
    override suspend fun eliminar(id: String) {
        if (lista.value.none { it.id == id && !it.aDemanda }) return
        tomas?.let { t ->
            val suyas = t.value.filter { it.tratamientoId == id }.map { it.id }.toSet()
            consumos?.removeAll { it.tomaId in suyas }
            t.value = t.value.filterNot { it.id in suyas }
        }
        marcas?.removeAll { it.first == id }
        lista.value = lista.value.filterNot { it.id == id }
    }
    override suspend fun suspender(id: String, suspension: Suspension) {
        cambiar(id) { it.copy(suspensiones = it.suspensiones + suspension) }
        borrarPendientes(id, suspension.desde)
    }
    override suspend fun cancelarSuspension(id: String, suspensionId: String) =
        cambiar(id) { t -> t.copy(suspensiones = t.suspensiones.filterNot { it.id == suspensionId }) }
    override suspend fun reanudar(id: String, suspensionId: String, en: Instant, primeraToma: Instant?) {
        cambiar(id) { t -> t.copy(suspensiones = t.suspensiones.map { if (it.id == suspensionId) it.copy(reanudadaEn = en, primeraToma = primeraToma) else it }) }
        borrarPendientes(id, en)
    }
}

class TratamientosTest {
    private val reloj = RelojFijo() // 2026-11-14 11:00 en Madrid
    private val grupo = RepositorioGrupoEnMemoria()
    private val miembros = RepositorioMiembrosEnMemoria()
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val repo = RepositorioTratamientosEnMemoria()
    private var n = 0
    private val gestion = GestionTratamientos(repo, miembros, botiquin, { "t${++n}" }, reloj)
    private lateinit var ana: Miembro
    private lateinit var ibu: Medicamento

    private val hoy = LocalDate(2026, 11, 14)
    private fun h(hh: Int, mm: Int = 0, dosis: Int = 1) = Horario(LocalTime(hh, mm), Cantidad.de(dosis))
    private val diaria = Pauta.HorariosDiarios(listOf(h(8), h(20)))

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo) { "g" }.completar("Familia", "Ana")
        ana = assertIs<GestionMiembros.Resultado.Hecho>(
            GestionMiembros(miembros, grupo, TratamientosFalsos(), { "ana" }, reloj).crear("Ana"),
        ).miembro
        val datos = assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)
        ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            GestionBotiquin(botiquin, grupo, TratamientosDeMedicamentosVacios, { "ibu" }, reloj).crear(datos),
        ).valor
    }

    private fun borrador(pauta: Pauta? = diaria, inicio: LocalDate = hoy, fin: LocalDate? = null) =
        GestionTratamientos.Borrador(ana.id, ibu.id, inicio, fin, pauta)

    @Test
    fun crearSinFinQuedaActivoYSinAlarma() = runTest {
        val t = assertIs<GestionTratamientos.Resultado.Creado>(gestion.crear(borrador())).tratamiento
        assertEquals(Tratamiento.Estado.Activo, t.estado(hoy))
        assertFalse(t.conAlarma)
        assertEquals(listOf(t), repo.todos())
    }

    @Test
    fun finAnteriorAlInicioOEnElPasadoSeRechaza() = runTest {
        assertEquals(
            GestionTratamientos.Resultado.Rechazado(listOf(ErrorValidacion.FinAnteriorAlInicio)),
            gestion.crear(borrador(inicio = LocalDate(2026, 11, 20), fin = LocalDate(2026, 11, 18))),
        )
        val r = assertIs<GestionTratamientos.Resultado.Rechazado>(gestion.crear(borrador(inicio = LocalDate(2026, 11, 1), fin = LocalDate(2026, 11, 13))))
        assertEquals(listOf(ErrorValidacion.FinEnElPasado), r.errores)
    }

    @Test
    fun sinPautaSeRechaza() = runTest {
        assertIs<GestionTratamientos.Resultado.Rechazado>(gestion.crear(borrador(pauta = null)))
    }

    @Test
    fun medicamentoRetiradoNoSeOfrece() = runTest {
        botiquin.retirarMedicamento(ibu.id, reloj.instante, hoy)
        val r = assertIs<GestionTratamientos.Resultado.Rechazado>(gestion.crear(borrador()))
        assertEquals(listOf(ErrorValidacion.MedicamentoNoDisponible), r.errores)
    }

    @Test
    fun inicioFuturoFiguraComoPendienteDeInicio() = runTest {
        val t = assertIs<GestionTratamientos.Resultado.Creado>(gestion.crear(borrador(inicio = LocalDate(2026, 11, 17)))).tratamiento
        assertEquals(Tratamiento.Estado.PendienteDeInicio, t.estado(hoy))
        assertTrue(t.noFinalizado(hoy))
    }

    @Test
    fun finPasadoLoDaPorFinalizado() {
        val t = Tratamiento("t", "a", "m", LocalDate(2026, 9, 6), LocalDate(2026, 9, 13), pauta = diaria)
        assertEquals(Tratamiento.Estado.Finalizado, t.estado(hoy))
        assertEquals(Tratamiento.Estado.Activo, t.estado(LocalDate(2026, 9, 13)))
    }

    @Test
    fun mismoMedicamentoSeAdvierteSinImpedir() = runTest {
        assertNull(gestion.yaTieneElMedicamento(ana.id, ibu.id))
        gestion.crear(borrador())
        assertNotNull(gestion.yaTieneElMedicamento(ana.id, ibu.id))
        assertIs<GestionTratamientos.Resultado.Creado>(gestion.crear(borrador()))
        assertEquals(2, repo.todos().size)
    }

    @Test
    fun validacionDeModalidades() {
        val inicio = Instant.parse("2026-11-13T23:00:00Z")
        assertEquals(emptyList(), Pauta.validar(diaria, inicio))
        assertEquals(listOf(ErrorValidacion.HorarioRepetido), Pauta.validar(Pauta.HorariosDiarios(listOf(h(8), h(8))), inicio))
        assertEquals(listOf(ErrorValidacion.DosisInvalida), Pauta.validar(Pauta.HorariosDiarios(listOf(h(8, dosis = 0))), inicio))
        assertEquals(listOf(ErrorValidacion.SinDias), Pauta.validar(Pauta.DiasSemana(emptySet(), listOf(h(8))), inicio))
        assertEquals(emptyList(), Pauta.validar(Pauta.DiasSemana(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), listOf(h(8))), inicio))
        assertEquals(listOf(ErrorValidacion.IntervaloNulo), Pauta.validar(Pauta.Intervalo(0, Cantidad.de(1), inicio), inicio))
        assertEquals(
            listOf(ErrorValidacion.PrimeraTomaAnteriorAlInicio),
            Pauta.validar(Pauta.Intervalo(480, Cantidad.de(1), Instant.parse("2026-11-13T22:00:00Z")), inicio),
        )
        assertEquals(listOf(ErrorValidacion.CicloFueraDeLimites), Pauta.validar(Pauta.Ciclo(32, hoy, mapOf(1 to listOf(h(8)))), inicio))
        assertEquals(listOf(ErrorValidacion.SinHorarios), Pauta.validar(Pauta.Ciclo(2, hoy, mapOf(1 to emptyList(), 2 to emptyList())), inicio))
        assertEquals(emptyList(), Pauta.validar(Pauta.Ciclo(2, hoy, mapOf(1 to listOf(h(8)), 2 to emptyList())), inicio))
    }

    @Test
    fun validacionDelCalendario() {
        val inicio = Instant.parse("2026-11-13T23:00:00Z")
        val hoy = LocalDate(2026, 11, 15)
        fun cal(vararg f: LocalDate) = Pauta.Calendario(f.toSet(), listOf(h(8), h(20)))
        assertEquals(emptyList(), Pauta.validar(cal(LocalDate(2026, 11, 15), LocalDate(2026, 12, 1)), inicio, hoy))
        // Sin fechas, o solo pasadas: no habría ninguna toma.
        assertEquals(listOf(ErrorValidacion.CalendarioSinDiasFuturos), Pauta.validar(cal(), inicio, hoy))
        assertEquals(listOf(ErrorValidacion.CalendarioSinDiasFuturos), Pauta.validar(cal(LocalDate(2026, 11, 10)), inicio, hoy))
        // Un cambio que entra en vigor el 20 necesita alguna fecha desde el 20.
        assertEquals(
            listOf(ErrorValidacion.CalendarioSinDiasFuturos),
            Pauta.validar(cal(LocalDate(2026, 11, 16)), inicio, hoy, primerDia = LocalDate(2026, 11, 20)),
        )
        // Hasta 12 meses por delante.
        assertEquals(emptyList(), Pauta.validar(cal(LocalDate(2027, 11, 15)), inicio, hoy))
        assertEquals(listOf(ErrorValidacion.CalendarioDemasiadoLejano), Pauta.validar(cal(LocalDate(2027, 11, 16)), inicio, hoy))
        assertEquals(listOf(ErrorValidacion.SinHorarios), Pauta.validar(Pauta.Calendario(setOf(hoy), emptyList()), inicio, hoy))
    }

    @Test
    fun fraccionesEnLaDosis() {
        assertEquals(Validacion.Valido(Cantidad(500)), Cantidad.leer("1/2"))
        assertEquals(Validacion.Valido(Cantidad(1_500)), Cantidad.leer("1 1/2"))
        assertEquals(Validacion.Valido(Cantidad(750)), Cantidad.leer("¾"))
        assertEquals(Validacion.Valido(Cantidad(250)), Cantidad.leer("1/4"))
        assertEquals(Validacion.Invalido(ErrorValidacion.CantidadInvalida), Cantidad.leer("1/3"))
        assertEquals("1/2 comprimido", cantidadConUnidad(Cantidad(500), "comprimido"))
        assertEquals("1 1/2 comprimidos", cantidadConUnidad(Cantidad(1_500), "comprimido"))
        assertEquals("2,5 ml", cantidadConUnidad(Cantidad(2_500), "ml"))
        assertEquals("0,5 ml", cantidadConUnidad(Cantidad(500), "ml"))
        assertEquals("1 comprimido", cantidadConUnidad(Cantidad(1_000), "comprimido"))
        // Sin unidad no falla: la pauta puede definirse antes de elegir el medicamento.
        assertEquals("1/2", cantidadConUnidad(Cantidad(500), ""))
        assertEquals("", es.botifam.dominio.botiquin.pluralUnidad(" "))
    }

    @Test
    fun vinculadosDanLosActivosConNombres() = runTest {
        gestion.crear(borrador())
        gestion.crear(GestionTratamientos.Borrador(ana.id, ibu.id, LocalDate(2026, 9, 1), LocalDate(2026, 9, 5), diaria))
        val vinculados = TratamientosVinculados(repo, miembros, botiquin, reloj, es.botifam.dominio.tomas.RepositorioTomasEnMemoria(botiquin))
        val deAna = vinculados.activosDe(ana.id)
        assertEquals(1, deAna.size)
        assertEquals("Ibuprofeno 400 mg", deAna.single().medicamento)
        assertEquals("Ana", vinculados.observarActivosPorMedicamento().first().getValue(ibu.id).single().miembro)
        assertTrue(vinculados.loUsaAlgunTratamiento(ibu.id))
    }

    /** El doble borra como la base de datos: tomas, consumos y marcas del tratamiento, y nada de otro. */
    @Test
    fun elDobleEliminaTomasConsumosYMarcasDelTratamiento() = runTest {
        val tomas = es.botifam.dominio.tomas.RepositorioTomasEnMemoria(botiquin)
        val doble = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas, tomas.consumos)
        val en = Instant.parse("2026-11-14T07:00:00Z")
        doble.insertar(Tratamiento("a", ana.id, ibu.id, hoy, pauta = diaria))
        doble.insertar(Tratamiento("b", ana.id, ibu.id, hoy, pauta = diaria))
        fun toma(id: String, t: String) = es.botifam.dominio.tomas.Toma(id, t, en, Cantidad.de(1), "comprimido", es.botifam.dominio.tomas.EstadoToma.Realizada, horaReal = en)
        tomas.lista.value = listOf(toma("ta", "a"), toma("tb", "b"))
        tomas.consumos += listOf(es.botifam.dominio.tomas.Consumo("ta", "e", Cantidad.de(1), en), es.botifam.dominio.tomas.Consumo("tb", "e", Cantidad.de(1), en))
        tomas.marcas += listOf("a" to en, "b" to en)
        doble.eliminar("a")
        assertEquals(listOf("b"), doble.todos().map { it.id })
        assertEquals(listOf("tb"), tomas.lista.value.map { it.id })
        assertEquals(listOf("tb"), tomas.consumos.map { it.tomaId })
        assertEquals(listOf("b" to en), tomas.marcas)
    }
}

private object TratamientosDeMedicamentosVacios : es.botifam.dominio.botiquin.TratamientosDeMedicamentos {
    override fun observarActivosPorMedicamento() = kotlinx.coroutines.flow.flowOf(emptyMap<String, List<es.botifam.dominio.miembros.TratamientoActivo>>())
    override suspend fun activosDelMedicamento(medicamentoId: String) = emptyList<es.botifam.dominio.miembros.TratamientoActivo>()
    override suspend fun loUsaAlgunTratamiento(medicamentoId: String) = false
}

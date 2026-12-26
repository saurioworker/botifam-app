package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.RepositorioGrupoEnMemoria
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.miembros.TratamientoActivo
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.YearMonth

class RepositorioBotiquinEnMemoria : RepositorioBotiquin {
    val meds = MutableStateFlow<List<Medicamento>>(emptyList())
    val envases = MutableStateFlow<List<Envase>>(emptyList())
    override fun observarMedicamentos() = meds
    override fun observarEnvases() = envases
    override suspend fun medicamentos() = meds.value
    override suspend fun envasesDe(medicamentoId: String) = envases.value.filter { it.medicamentoId == medicamentoId }
    override suspend fun insertarMedicamento(medicamento: Medicamento) { meds.value += medicamento }
    override suspend fun actualizarMedicamento(medicamento: Medicamento) { meds.value = meds.value.map { if (it.id == medicamento.id) medicamento else it } }
    override suspend fun retirarMedicamento(id: String, en: Instant, hoy: kotlinx.datetime.LocalDate) {
        meds.value = meds.value.map { if (it.id == id) it.copy(retiradoEn = en) else it }
        envases.value = envases.value.map { if (it.medicamentoId == id && it.retiradoEn == null) it.copy(retiradoEn = en) else it }
    }
    override suspend fun reactivarMedicamento(id: String) { meds.value = meds.value.map { if (it.id == id) it.copy(retiradoEn = null) else it } }
    override suspend fun borrarMedicamento(id: String) {
        meds.value = meds.value.filterNot { it.id == id }
        envases.value = envases.value.filterNot { it.medicamentoId == id }
    }
    override suspend fun insertarEnvase(envase: Envase) { envases.value += envase }
    override suspend fun actualizarEnvase(envase: Envase) { envases.value = envases.value.map { if (it.id == envase.id) envase else it } }
}

class TratamientosDeMedicamentosFalsos(
    var activos: Map<String, List<TratamientoActivo>> = emptyMap(),
    var usados: Set<String> = emptySet(),
) : TratamientosDeMedicamentos {
    override fun observarActivosPorMedicamento() = kotlinx.coroutines.flow.flowOf(activos)
    override suspend fun activosDelMedicamento(medicamentoId: String) = activos[medicamentoId].orEmpty()
    override suspend fun loUsaAlgunTratamiento(medicamentoId: String) = medicamentoId in usados
}

class GestionBotiquinTest {
    private val grupo = RepositorioGrupoEnMemoria()
    private val repo = RepositorioBotiquinEnMemoria()
    private val tratamientos = TratamientosDeMedicamentosFalsos()
    private val reloj = RelojFijo()
    private var n = 0
    private val gestion = GestionBotiquin(repo, grupo, tratamientos, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest { ConfiguracionInicial(grupo) { "g" }.completar("Familia", "Ana") }

    private fun datos(nombre: String, conc: String = "", pres: String = "", unidad: String = "comprimido") =
        assertNotNull(DatosMedicamento.crear(nombre, unidad, conc, pres, "", "").first)

    private suspend fun crear(nombre: String, conc: String = "", pres: String = "") =
        assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(gestion.crear(datos(nombre, conc, pres))).valor

    @Test
    fun registrarConDosEnvases() = runTest {
        val ibu = crear("Ibuprofeno", "400 mg")
        gestion.anadirEnvase(ibu.id, "5", YearMonth(2027, 1))
        gestion.anadirEnvase(ibu.id, "20", YearMonth(2028, 3))
        assertEquals(listOf(Cantidad.de(5), Cantidad.de(20)), repo.envasesDe(ibu.id).map { it.cantidad })
    }

    @Test
    fun envaseSinCaducidadONegativoSeRechaza() = runTest {
        val ibu = crear("Ibuprofeno")
        assertEquals(ErrorValidacion.CaducidadObligatoria, gestion.anadirEnvase(ibu.id, "10", null).second)
        assertEquals(ErrorValidacion.CantidadNegativa, gestion.anadirEnvase(ibu.id, "-3", YearMonth(2027, 1)).second)
        assertTrue(repo.envasesDe(ibu.id).isEmpty())
    }

    @Test
    fun mismaSustanciaConDistintaConcentracion() = runTest {
        crear("Ibuprofeno", "400 mg", "comprimido")
        crear("Ibuprofeno", "600 mg", "comprimido")
        assertEquals(GestionBotiquin.Resultado.Repetido, gestion.crear(datos("ibuprofeno", "400 MG", "Comprimido")))
        assertEquals(2, repo.meds.value.size)
    }

    @Test
    fun editarNoPuedeDuplicar() = runTest {
        crear("Ibuprofeno", "400 mg")
        val otro = crear("Ibuprofeno", "600 mg")
        assertEquals(GestionBotiquin.Resultado.Repetido, gestion.editar(otro.id, datos("Ibuprofeno", "400 mg")))
    }

    @Test
    fun retirarConStockRetiraTambienSusEnvases() = runTest {
        val p = crear("Paracetamol")
        gestion.anadirEnvase(p.id, "10", YearMonth(2027, 1))
        assertIs<GestionBotiquin.Resultado.Hecho<Unit>>(gestion.retirar(p.id))
        assertEquals(reloj.instante, repo.meds.value.single().retiradoEn)
        assertTrue(repo.envasesDe(p.id).all { it.retiradoEn != null })
    }

    @Test
    fun tratamientosActivosDelMedicamento() = runTest {
        val ibu = crear("Ibuprofeno")
        val activo = TratamientoActivo(
            es.botifam.dominio.tratamientos.Tratamiento(
                "t", "ana", ibu.id, kotlinx.datetime.LocalDate(2026, 11, 1),
                pauta = es.botifam.dominio.tratamientos.Pauta.HorariosDiarios(emptyList()),
            ),
            "Ana", "Ibuprofeno", "comprimido",
        )
        tratamientos.activos = mapOf(ibu.id to listOf(activo))
        assertEquals(1, gestion.tratamientosActivos(ibu.id).size)
    }

    @Test
    fun reactivarVuelveSinEnvases() = runTest {
        val p = crear("Paracetamol")
        gestion.anadirEnvase(p.id, "10", YearMonth(2027, 1))
        gestion.retirar(p.id)
        assertIs<GestionBotiquin.Resultado.Hecho<Unit>>(gestion.reactivar(p.id))
        assertNull(repo.meds.value.single().retiradoEn)
        assertTrue(repo.envasesDe(p.id).none { it.retiradoEn == null })
    }

    @Test
    fun noSeReactivaSiChocaConUnoActivo() = runTest {
        val p = crear("Paracetamol", "1 g")
        gestion.retirar(p.id)
        crear("paracetamol", "1 G")
        assertEquals(GestionBotiquin.Resultado.Repetido, gestion.reactivar(p.id))
    }

    @Test
    fun borradoSoloSiNuncaSeUso() = runTest {
        val jarabe = crear("Jarabe para la tos")
        val amoxi = crear("Amoxicilina")
        assertFalse(gestion.puedeBorrarse(jarabe.id))
        gestion.retirar(jarabe.id)
        gestion.retirar(amoxi.id)
        tratamientos.usados = setOf(amoxi.id)
        assertTrue(gestion.puedeBorrarse(jarabe.id))
        assertFalse(gestion.puedeBorrarse(amoxi.id))
        assertIs<GestionBotiquin.Resultado.Hecho<Unit>>(gestion.borrar(jarabe.id))
        assertEquals(GestionBotiquin.Resultado.NoEncontrado, gestion.borrar(amoxi.id))
        assertEquals(listOf(amoxi.id), repo.meds.value.map { it.id })
    }

    @Test
    fun ajustarRegistraElInstanteYRetirarEnvaseNoTocaLosDemas() = runTest {
        val ibu = crear("Ibuprofeno")
        val a = assertNotNull(gestion.anadirEnvase(ibu.id, "5", YearMonth(2027, 1)).first)
        val b = assertNotNull(gestion.anadirEnvase(ibu.id, "20", YearMonth(2028, 1)).first)
        assertNull(gestion.ajustarEnvase(a, "2", YearMonth(2027, 3)))
        val ajustado = repo.envasesDe(ibu.id).first { it.id == a.id }
        assertEquals(Cantidad.de(2), ajustado.cantidad)
        assertEquals(reloj.instante, ajustado.ajustadoEn)
        gestion.retirarEnvase(ajustado)
        assertEquals(b, repo.envasesDe(ibu.id).first { it.id == b.id })
        assertNotNull(repo.envasesDe(ibu.id).first { it.id == a.id }.retiradoEn)
    }
}

package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.miembros.RepositorioMiembrosEnMemoria
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.RepositorioTomasEnMemoria
import es.botifam.dominio.tomas.Toma
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Tests de reglas del criterio de borrado definitivo de un medicamento (BR-019a, D-187(3)): lo usa un tratamiento
 * existente, pautado en cualquier estado, o el «a demanda» mientras tenga registros. Los escenarios con la
 * eliminación de un tratamiento están en `RepositorioBotiquinSqlReglasTest` (datos).
 */
class TratamientosVinculadosReglasTest {
    private val reloj = RelojFijo() // 2026-11-14 11:00 en Madrid
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tratamientos = RepositorioTratamientosEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val vinculados = TratamientosVinculados(tratamientos, RepositorioMiembrosEnMemoria(), botiquin, reloj, tomas)
    private val diaria = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))

    private suspend fun pautado(id: String, medicamentoId: String = "ibu", finalizadoEn: Instant? = null) =
        tratamientos.insertar(Tratamiento(id, "eva", medicamentoId, LocalDate(2026, 11, 1), finalizadoEn = finalizadoEn, pauta = diaria))

    private suspend fun aDemanda(id: String, medicamentoId: String = "ibu") =
        tratamientos.insertar(Tratamiento(id, "eva", medicamentoId, LocalDate(2026, 11, 10), pauta = Pauta.ADemanda, aDemanda = true))

    private fun tomaRealizada(tratamientoId: String) {
        val en = Instant.parse("2026-11-10T09:00:00Z")
        tomas.lista.value += Toma("toma-$tratamientoId", tratamientoId, en, Cantidad.de(1), "comprimido", EstadoToma.Realizada, horaReal = en)
    }

    /** Escenario «Borrar un medicamento que ningún tratamiento usa» de F003, sin tratamientos. */
    @Test
    fun br019a_sinTratamientosNoLoUsaNinguno() = runTest {
        assertFalse(vinculados.loUsaAlgunTratamiento("ibu"))
    }

    /** También D-187(3). Escenario «Borrado no disponible» de F003 (activo). */
    @Test
    fun br019a_unTratamientoActivoLoUsa() = runTest {
        pautado("t")
        assertTrue(vinculados.loUsaAlgunTratamiento("ibu"))
    }

    /** También D-187(3). Escenario «Borrado no disponible» de F003 (finalizado). */
    @Test
    fun br019a_unTratamientoFinalizadoLoUsa() = runTest {
        pautado("t", finalizadoEn = Instant.parse("2026-11-12T10:00:00Z"))
        assertTrue(vinculados.loUsaAlgunTratamiento("ibu"))
    }

    /** También D-187(3). Escenario «Borrado no disponible por tomas no pautadas» de F003. */
    @Test
    fun br019a_elADemandaConRegistrosLoUsa() = runTest {
        aDemanda("d")
        tomaRealizada("d")
        assertTrue(vinculados.loUsaAlgunTratamiento("ibu"))
    }

    /** También D-187(3). Escenario «Borrar un medicamento que ningún tratamiento usa» de F003: su historial no pautado se limpió. */
    @Test
    fun br019a_elADemandaSinRegistrosNoLoUsa() = runTest {
        aDemanda("d")
        assertFalse(vinculados.loUsaAlgunTratamiento("ibu"))
    }

    /** Solo cuentan los tratamientos y tomas del medicamento consultado. */
    @Test
    fun br019a_losTratamientosDeOtroMedicamentoNoCuentan() = runTest {
        pautado("t", medicamentoId = "para")
        aDemanda("d", medicamentoId = "para")
        tomaRealizada("d")
        assertFalse(vinculados.loUsaAlgunTratamiento("ibu"))
    }
}

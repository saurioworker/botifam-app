package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.grupo.RepositorioGrupoEnMemoria
import es.botifam.dominio.miembros.RelojFijo
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.YearMonth

class AvisosBotiquinTest {
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val marcas = object : RepositorioMarcasAviso {
        var guardadas = emptySet<String>()
        override suspend fun todas() = guardadas
        override suspend fun reemplazar(claves: Set<String>) { guardadas = claves }
    }
    private val gestion = GestionAvisosBotiquin(botiquin, RepositorioGrupoEnMemoria(), marcas, RelojFijo())
    private val alta = Instant.parse("2026-11-01T00:00:00Z")

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido", umbral = Cantidad.de(10))))
        botiquin.insertarEnvase(Envase("a", "ibu", Cantidad.de(20), YearMonth(2027, 6), alta))
    }

    @Test
    fun seNotificaUnaVezCuandoAparece() = runTest {
        assertTrue(gestion.revisar(false).notificar.isEmpty())
        botiquin.actualizarEnvase(Envase("a", "ibu", Cantidad.de(8), YearMonth(2027, 6), alta))
        assertEquals(listOf("stock:ibu"), gestion.revisar(false).notificar.map { it.clave })
        assertTrue(gestion.revisar(false).notificar.isEmpty())
    }

    @Test
    fun conLaAppVisibleSeMarcaSinNotificar() = runTest {
        botiquin.actualizarEnvase(Envase("a", "ibu", Cantidad.de(8), YearMonth(2027, 6), alta))
        assertTrue(gestion.revisar(appVisible = true).notificar.isEmpty())
        assertTrue(gestion.revisar(false).notificar.isEmpty())
    }

    @Test
    fun alDesaparecerSeRetiraYSiVuelveSeNotificaDeNuevo() = runTest {
        botiquin.actualizarEnvase(Envase("a", "ibu", Cantidad.de(8), YearMonth(2027, 6), alta))
        gestion.revisar(false)
        botiquin.insertarEnvase(Envase("b", "ibu", Cantidad.de(20), YearMonth(2028, 1), alta))
        assertEquals(setOf("stock:ibu"), gestion.revisar(false).retirar)
        botiquin.actualizarEnvase(Envase("b", "ibu", Cantidad.CERO, YearMonth(2028, 1), alta))
        assertEquals(listOf("stock:ibu"), gestion.revisar(false).notificar.map { it.clave })
    }

    @Test
    fun caducidadPorEnvase() = runTest {
        botiquin.insertarEnvase(Envase("c", "ibu", Cantidad.de(5), YearMonth(2026, 9), alta))
        botiquin.insertarEnvase(Envase("p", "ibu", Cantidad.de(5), YearMonth(2026, 11), alta))
        assertEquals(setOf("caducado:c", "pronto:p"), gestion.revisar(false).notificar.map { it.clave }.toSet())
    }

    @Test
    fun unMedicamentoRetiradoNoAvisa() = runTest {
        botiquin.actualizarEnvase(Envase("a", "ibu", Cantidad.de(8), YearMonth(2027, 6), alta))
        botiquin.retirarMedicamento("ibu", alta, kotlinx.datetime.LocalDate(2026, 11, 14))
        assertTrue(gestion.revisar(false).notificar.isEmpty())
    }
}

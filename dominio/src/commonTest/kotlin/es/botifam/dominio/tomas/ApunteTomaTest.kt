package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientosEnMemoria
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant

/** Apunte opcional de una toma (D-128): se guarda al resolverla, se edita después y sobrevive a la reversión. */
class ApunteTomaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, 14, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(11))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomasRepo, tratamientos, botiquin, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("para", "g", DatosMedicamento("Paracetamol", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "para", Cantidad.de(20), YearMonth(2028, 1), en(0)))
        val pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)), Horario(LocalTime(14, 0), Cantidad.de(1))))
        tratamientos.insertar(Tratamiento("t", "luis", "para", LocalDate(2026, 11, 14), pauta = pauta))
        gestion.actualizarVentana()
    }

    private fun toma(hh: Int) = tomasRepo.lista.value.single { it.previsto == en(hh) }

    @Test
    fun realizarConApunteLoGuardaSinEspaciosSobrantes() = runTest {
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(toma(8).id, en(8, 5), null, "  38,2 °C antes de la toma "))
        assertEquals("38,2 °C antes de la toma", toma(8).apunte)
    }

    @Test
    fun omitirConApunteYApunteVacioEsNulo() = runTest {
        gestion.omitir(toma(8).id, "Vomitó la anterior")
        assertEquals("Vomitó la anterior", toma(8).apunte)
        gestion.realizar(toma(14).id, en(11), null, "   ")
        assertNull(toma(14).apunte)
    }

    @Test
    fun rechazaUnApunteDeMasDe200Caracteres() = runTest {
        val largo = "x".repeat(Toma.APUNTE_MAX + 1)
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.TextoDemasiadoLargo), gestion.realizar(toma(8).id, en(8), null, largo))
        assertEquals(EstadoToma.Pendiente, toma(8).estado)
        assertEquals(ErrorValidacion.TextoDemasiadoLargo, gestion.cambiarApunte(toma(8).id, largo))
        assertNull(gestion.cambiarApunte(toma(8).id, "x".repeat(Toma.APUNTE_MAX)))
    }

    @Test
    fun seCambiaDespuesYSeConservaAlVolverAPendiente() = runTest {
        gestion.realizar(toma(8).id, en(8), null, "38,5 °C")
        assertNull(gestion.cambiarApunte(toma(8).id, "38,4 °C"))
        assertTrue(gestion.volverAPendiente(toma(8).id))
        assertEquals(EstadoToma.Pendiente, toma(8).estado)
        assertEquals("38,4 °C", toma(8).apunte)
        // Al volver a registrarla sin escribir nada, se mantiene el apunte que tenía.
        gestion.realizar(toma(8).id, en(8, 10), null)
        assertEquals("38,4 °C", toma(8).apunte)
    }
}

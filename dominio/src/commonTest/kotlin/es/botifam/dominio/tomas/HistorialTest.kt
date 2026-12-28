package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientosEnMemoria
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** F011: eliminar del historial (BR-083..086; D-079, D-132). */
class HistorialTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 11))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomasRepo, tratamientos, botiquin, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("para", "g", DatosMedicamento("Paracetamol", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "para", Cantidad.de(20), YearMonth(2028, 1), en(1, 0)))
    }

    private fun horas() = tomasRepo.lista.value.sortedBy { it.previsto }
        .map { it.previsto.toLocalDateTime(madrid).let { l -> "${l.day} ${l.hour}" } + " " + it.estado.name.first() }

    private fun toma(d: Int, hh: Int) = tomasRepo.lista.value.single { it.previsto == en(d, hh) }

    @Test
    fun eliminarUnaDeHoyNoLaRegeneraNiDevuelveExistencias() = runTest {
        tratamientos.insertar(Tratamiento("t", "luis", "para", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))))
        gestion.actualizarVentana()
        gestion.realizar(toma(14, 8).id, en(14, 8), null)
        assertEquals(19_000L, botiquin.envasesDe("para").single().cantidad.milesimas)
        assertEquals(1, gestion.eliminarDelHistorial(listOf(toma(14, 8).id)))
        gestion.actualizarVentana()
        // No reaparece como pendiente (D-132) y las existencias no vuelven (BR-085).
        assertEquals(listOf("15 8 P", "16 8 P"), horas())
        assertEquals(19_000L, botiquin.envasesDe("para").single().cantidad.milesimas)
        assertTrue(tomasRepo.consumos.isEmpty())
        assertEquals(1, tomasRepo.marcas.size)
    }

    @Test
    fun lasPendientesNoSeEliminanYLasAnterioresAlMargenNoDejanMarca() = runTest {
        tratamientos.insertar(Tratamiento("t", "luis", "para", LocalDate(2026, 11, 11), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))))
        reloj.instante = en(11, 9)
        gestion.actualizarVentana()
        gestion.omitir(toma(11, 8).id)
        reloj.instante = en(14, 11)
        gestion.actualizarVentana()
        val ids = tomasRepo.lista.value.map { it.id }
        // Solo cuenta la omitida del día 11 (hoy − 3, fuera del margen de D-236); las pendientes se quedan.
        assertEquals(1, gestion.eliminarDelHistorial(ids))
        assertEquals(listOf("12 8 P", "13 8 P", "14 8 P", "15 8 P", "16 8 P"), horas())
        assertTrue(tomasRepo.marcas.isEmpty())
    }

    @Test
    fun enUnIntervaloLaMarcaContinuaLaSerie() = runTest {
        tratamientos.insertar(Tratamiento("t", "luis", "para", LocalDate(2026, 11, 14), pauta = Pauta.Intervalo(48 * 60, Cantidad.de(1), en(14, 7))))
        gestion.actualizarVentana()
        // Cada 48 h: la siguiente cae fuera de la ventana, así que tras realizarla no hay pendiente.
        gestion.realizar(toma(14, 7).id, en(14, 7), null)
        assertEquals(listOf("14 7 R", "16 7 P"), horas())
        gestion.volverAPendiente(toma(14, 7).id)
        gestion.realizar(toma(14, 7).id, en(14, 7), null)
        tomasRepo.lista.value = tomasRepo.lista.value.filterNot { it.estado == EstadoToma.Pendiente }
        gestion.eliminarDelHistorial(listOf(toma(14, 7).id))
        gestion.actualizarVentana()
        // La serie sigue desde la hora prevista de la eliminada, sin regenerarla.
        assertEquals(listOf("16 7 P"), horas())
    }

    @Test
    fun alActualizarSeBorranLasPendientesPosterioresDeUnTratamientoFinalizado() = runTest {
        // Datos que dejó la retirada antes de la corrección: finalizado pero con pendientes posteriores.
        tratamientos.insertar(Tratamiento("t", "luis", "para", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)), Horario(LocalTime(20, 0), Cantidad.de(1))))))
        gestion.actualizarVentana()
        tratamientos.lista.value = tratamientos.lista.value.map { it.copy(finalizadoEn = en(14, 11)) }
        gestion.actualizarVentana()
        // La de las 08:00 era anterior a la finalización y sigue pendiente; las posteriores desaparecen.
        assertEquals(listOf("14 8 P"), horas())
    }
}

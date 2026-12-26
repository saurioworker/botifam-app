package es.botifam.ui.hoy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Tests de reglas de la hora resultante que muestra la hoja de posponer (D-160). */
class PosponerReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val hoy = LocalDate(2026, 11, 14)

    /** Escenario «Elegir hora muestra la fecha» de F007: las 00:30 se muestran como «mañana, 00:30». También BR-046b. */
    @Test
    fun f007_unaHoraPasadaLaMedianocheSeMuestraComoDeManana() {
        val instante = LocalDateTime(2026, 11, 15, 0, 30).toInstant(madrid)
        assertEquals(HoraResultante(manana = true, hora = LocalTime(0, 30)), horaResultante(instante, hoy, madrid))
    }

    /** Escenario «Elegir hora muestra la fecha» de F007: una hora de hoy no se marca como de mañana. */
    @Test
    fun f007_unaHoraDeHoyNoSeMuestraComoDeManana() {
        val instante = LocalDateTime(2026, 11, 14, 23, 0).toInstant(madrid)
        assertEquals(HoraResultante(manana = false, hora = LocalTime(23, 0)), horaResultante(instante, hoy, madrid))
    }
}

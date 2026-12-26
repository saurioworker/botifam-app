package es.botifam.ui.hoy

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Filas de Hoy para probar la presentación sin interfaz. */
object FilasDePrueba {
    val madrid = TimeZone.of("Europe/Madrid")
    val ana = miembro("ana", "Ana")
    val ibu = medicamento("ibu", "Ibuprofeno")

    /** Miembro de prueba; con `retirado`, retirado el 2026-11-01 a las 00:00 en Madrid. */
    fun miembro(id: String, nombre: String, retirado: Boolean = false) = Miembro(
        id, "g", Nombre.crear(nombre).valorValido(),
        retiradoEn = if (retirado) LocalDateTime(2026, 11, 1, 0, 0).toInstant(madrid) else null,
    )

    fun medicamento(id: String, nombre: String) = Medicamento(id, "g", DatosMedicamento(nombre, "comprimido"))

    private fun tratamiento(id: String, miembro: Miembro, medicamento: Medicamento, aDemanda: Boolean, finalizado: Boolean) =
        Tratamiento(
            id, miembro.id, medicamento.id, LocalDate(2026, 11, 1),
            finalizadoEn = if (finalizado) LocalDateTime(2026, 11, 20, 12, 0).toInstant(madrid) else null,
            pauta = if (aDemanda) Pauta.ADemanda else Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))),
            aDemanda = aDemanda,
        )

    fun fila(
        dia: Int,
        hh: Int,
        estado: EstadoToma,
        atrasada: Boolean = false,
        tratamiento: String = "t",
        miembro: Miembro = ana,
        medicamento: Medicamento = ibu,
        aDemanda: Boolean = false,
        finalizado: Boolean = false,
        mes: Int = 11,
    ) = HoyViewModel.Fila(
        Toma("$tratamiento-$mes-$dia-$hh", tratamiento, LocalDateTime(2026, mes, dia, hh, 0).toInstant(madrid), Cantidad.de(1), "comprimido", estado),
        tratamiento(tratamiento, miembro, medicamento, aDemanda, finalizado), miembro, medicamento, emptyList(), atrasada,
    )
}

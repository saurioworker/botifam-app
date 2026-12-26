package es.botifam.dominio.miembros

import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.grupo.FranjaAlarma
import kotlin.time.Instant

/** Persona gestionada dentro del grupo. La retirada es una marca con fecha (D-096). */
data class Miembro(
    val id: String,
    val grupoId: String,
    val nombre: Nombre,
    val retiradoEn: Instant? = null,
    /** Franja de alarma de este miembro (D-146): desactivada y 23:00–07:00 al darlo de alta. */
    val franja: FranjaAlarma = FranjaAlarma.PROPUESTA,
)

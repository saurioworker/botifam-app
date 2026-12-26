package es.botifam.dominio.comun

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** Reloj y zona inyectables para que el dominio sea determinista en los tests (ADR-005). */
interface Reloj {
    fun ahora(): Instant
    fun zona(): TimeZone
}

/** Reloj del sistema: hora actual y zona actual del dispositivo (D-100). */
object RelojDelSistema : Reloj {
    override fun ahora(): Instant = Clock.System.now()
    override fun zona(): TimeZone = TimeZone.currentSystemDefault()
}

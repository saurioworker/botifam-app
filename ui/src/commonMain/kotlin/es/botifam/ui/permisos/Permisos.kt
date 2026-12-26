package es.botifam.ui.permisos

/** Estado de los permisos del sistema que usa BotiFam (F001, F010). */
data class EstadoPermisos(
    val notificaciones: Boolean,
    val alarmasExactas: Boolean,
    val pantallaCompleta: Boolean,
)

enum class Permiso { Notificaciones, AlarmasExactas, PantallaCompleta }

/** Consulta y solicitud de permisos; la implementa la plataforma. */
interface Permisos {
    fun estado(): EstadoPermisos

    /** Pide seguidos los permisos de notificaciones y alarmas exactas que falten (D-099, D-105). */
    fun solicitarIniciales(alTerminar: () -> Unit)

    /** Abre los ajustes del dispositivo para ese permiso (D-083). */
    fun abrirAjustes(permiso: Permiso)
}

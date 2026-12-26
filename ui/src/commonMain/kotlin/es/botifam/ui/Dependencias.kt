package es.botifam.ui

import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tratamientos.GestionTratamientos
import kotlinx.coroutines.flow.MutableStateFlow
import es.botifam.ui.permisos.Permisos

/** Lo que la interfaz necesita del resto de la app; lo crea el contenedor de `:androidApp` (ADR-006). */
class Dependencias(
    val configuracionInicial: ConfiguracionInicial,
    val ajustesGrupo: AjustesGrupo,
    val gestionMiembros: GestionMiembros,
    val gestionBotiquin: GestionBotiquin,
    val gestionTratamientos: GestionTratamientos,
    val gestionTomas: GestionTomas,
    val gestionAvisos: GestionAvisos,
    val reloj: Reloj,
    val permisos: Permisos,
    /** Abre direcciones en otra app, para «Código fuente» de «Acerca de» (F015, BR-101). */
    val enlaces: es.botifam.ui.acerca.Enlaces,
    /** Idioma, modo claro u oscuro, tamaño de letra y fondo decorativo de este dispositivo (D-129, D-130, D-179, D-182). */
    val preferencias: es.botifam.ui.preferencias.PreferenciasDispositivo,
    /** Debe sobrevivir a la recreación de la actividad, igual que los ViewModel que lo observan. */
    private val compartido: EstadoCompartido = EstadoCompartido(),
    /** Versión de la app, para «Acerca de» (D-144). */
    val version: String = "",
    /** Tiempo mínimo de la presentación (P00): 2 s al abrir desde el icono, cero en otro caso (D-204). */
    val presentacionMinima: kotlin.time.Duration = kotlin.time.Duration.ZERO,
) {
    /** Filtro por miembro común a Hoy y Tratamientos (D-048, BR-075): nulo es «Todos». Empieza en «Todos» al abrir la app. */
    val filtroMiembro get() = compartido.filtroMiembro

    /** Toma que se pidió realizar u omitir desde una notificación (D-088); Hoy la atiende y la borra. */
    val peticionToma get() = compartido.peticionToma

    /** Medicamento que se pidió abrir desde un aviso del botiquín (D-089). */
    val peticionMedicamento get() = compartido.peticionMedicamento
}

/**
 * Estado de la interfaz compartido entre pantallas. Lo guarda la aplicación, no la actividad: al cambiar
 * de modo claro u oscuro, de tamaño de letra o de idioma, Android recrea la actividad pero conserva los
 * ViewModel, que deben seguir observando los mismos flujos.
 */
class EstadoCompartido {
    val filtroMiembro = MutableStateFlow<String?>(null)
    val peticionToma = MutableStateFlow<PeticionToma?>(null)
    val peticionMedicamento = MutableStateFlow<String?>(null)
}

/** Acción pedida desde una notificación sobre una toma (D-088, D-161). */
enum class AccionPeticion { Realizar, Omitir, Posponer }

/** Toma y acción pedidas desde una notificación (D-088, D-161). */
data class PeticionToma(val tomaId: String, val accion: AccionPeticion)

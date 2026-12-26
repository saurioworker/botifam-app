package es.botifam.ui.arranque

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.ConfiguracionInicial
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlin.time.Duration

/**
 * Arranque de la app: presentación (P00), configuración inicial (P01) y permisos (F001).
 *
 * [presentacionMinima] es el tiempo mínimo de la presentación en la primera carga: 2 s al abrir desde el icono,
 * cero al llegar desde un aviso o al recrearse la actividad (D-204).
 */
class ArranqueViewModel(
    private val configuracion: ConfiguracionInicial,
    private val presentacionMinima: Duration = Duration.ZERO,
) : ViewModel() {

    sealed interface Etapa {
        data object Cargando : Etapa
        data object ErrorCarga : Etapa
        data class Configuracion(
            val nombreGrupo: String = "",
            val nombreMiembro: String = "",
            val errorGrupo: ErrorValidacion? = null,
            val errorMiembro: ErrorValidacion? = null,
            val enviando: Boolean = false,
        ) : Etapa
        data object Permisos : Etapa
        data object Principal : Etapa
    }

    private val _etapa = MutableStateFlow<Etapa>(Etapa.Cargando)
    val etapa: StateFlow<Etapa> = _etapa.asStateFlow()

    // Declaradas antes de init: cargar() las usa en la primera carga.
    private var primeraCarga = true

    /** Toque que cierra la presentación; solo existe mientras se espera con los datos ya cargados (D-204(4)). */
    private var toque: CompletableDeferred<Unit>? = null

    init {
        cargar()
    }

    /**
     * Precarga: abre la base de datos y lee el grupo. Si falla, no continúa (D-086) y el fallo se muestra en cuanto
     * ocurre. En la primera carga, la presentación dura al menos [presentacionMinima] desde que empieza, salvo un
     * toque con los datos ya cargados; «Reintentar» no vuelve a esperar (D-204).
     */
    fun cargar() {
        _etapa.value = Etapa.Cargando
        val minima = if (primeraCarga) presentacionMinima else Duration.ZERO
        primeraCarga = false
        viewModelScope.launch {
            val plazo = async { delay(minima) }
            val siguiente = try {
                if (configuracion.estaConfigurada()) Etapa.Principal else Etapa.Configuracion()
            } catch (e: Exception) {
                Etapa.ErrorCarga
            }
            if (siguiente != Etapa.ErrorCarga && plazo.isActive) {
                val esperado = CompletableDeferred<Unit>().also { toque = it }
                select { plazo.onAwait {}; esperado.onAwait {} }
                toque = null
            }
            plazo.cancel()
            _etapa.value = siguiente
        }
    }

    /** Un toque en la presentación: la cierra si los datos ya están cargados; si no, no hace nada (D-204(4)). */
    fun tocarPresentacion() {
        toque?.complete(Unit)
    }

    fun cambiarNombreGrupo(texto: String) = editar { it.copy(nombreGrupo = texto, errorGrupo = null) }

    fun cambiarNombreMiembro(texto: String) = editar { it.copy(nombreMiembro = texto, errorMiembro = null) }

    fun empezar() {
        val actual = _etapa.value as? Etapa.Configuracion ?: return
        if (actual.enviando) return
        editar { it.copy(enviando = true) }
        viewModelScope.launch {
            _etapa.value = when (val r = configuracion.completar(actual.nombreGrupo, actual.nombreMiembro)) {
                is ConfiguracionInicial.Resultado.Completada -> Etapa.Permisos
                ConfiguracionInicial.Resultado.YaConfigurada -> Etapa.Principal
                is ConfiguracionInicial.Resultado.Rechazada ->
                    actual.copy(errorGrupo = r.errorGrupo, errorMiembro = r.errorMiembro, enviando = false)
            }
        }
    }

    /** Tras pedir los permisos o aplazarlos se abre la navegación principal (BR-093). */
    fun permisosResueltos() {
        _etapa.value = Etapa.Principal
    }

    private fun editar(cambio: (Etapa.Configuracion) -> Etapa.Configuracion) {
        _etapa.update { if (it is Etapa.Configuracion) cambio(it) else it }
    }
}

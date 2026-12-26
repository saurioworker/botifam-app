package es.botifam.ui

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.ui.arranque.ArranqueViewModel
import es.botifam.ui.arranque.ArranqueViewModel.Etapa
import es.botifam.ui.arranque.PantallaConfiguracion
import es.botifam.ui.arranque.PantallaPermisos
import es.botifam.ui.arranque.PantallaPresentacion
import es.botifam.ui.comun.TemaBotiFam
import es.botifam.ui.principal.Principal

/** Raíz de la interfaz: arranque (F001) y, después, la navegación principal. */
@Composable
fun App(dependencias: Dependencias) {
    TemaBotiFam {
        Surface(Modifier.fillMaxSize()) {
            val vm = viewModel { ArranqueViewModel(dependencias.configuracionInicial, dependencias.presentacionMinima) }
            val etapa by vm.etapa.collectAsStateWithLifecycle()
            when (val e = etapa) {
                Etapa.Cargando -> PantallaPresentacion(error = false, alReintentar = vm::cargar, alTocar = vm::tocarPresentacion)
                Etapa.ErrorCarga -> PantallaPresentacion(error = true, alReintentar = vm::cargar, alTocar = vm::tocarPresentacion)
                is Etapa.Configuracion -> PantallaConfiguracion(e, vm::cambiarNombreGrupo, vm::cambiarNombreMiembro, vm::empezar)
                Etapa.Permisos -> PantallaPermisos(
                    alContinuar = { dependencias.permisos.solicitarIniciales(vm::permisosResueltos) },
                    alAplazar = vm::permisosResueltos,
                )
                Etapa.Principal -> Principal(dependencias)
            }
        }
    }
}

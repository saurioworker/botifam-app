package es.botifam.ui.ajustes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.botifam.ui.Dependencias
import es.botifam.ui.comun.BotonContorno
import es.botifam.ui.comun.Interruptor
import es.botifam.ui.comun.camposSobreFondo
import es.botifam.ui.comun.mensaje
import es.botifam.ui.permisos.Permiso
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.ajustes_abrir_ajustes
import es.botifam.ui.recursos.ajustes_antelacion
import es.botifam.ui.recursos.ajustes_concedido
import es.botifam.ui.recursos.ajustes_dias
import es.botifam.ui.recursos.ajustes_escalado
import es.botifam.ui.recursos.ajustes_escalado_esperar
import es.botifam.ui.recursos.ajustes_escalado_explicacion
import es.botifam.ui.recursos.ajustes_minutos
import es.botifam.ui.recursos.ajustes_no_concedido
import es.botifam.ui.recursos.ajustes_permiso_alarmas
import es.botifam.ui.recursos.ajustes_permiso_notificaciones
import es.botifam.ui.recursos.ajustes_permiso_pantalla
import es.botifam.ui.recursos.ajustes_seccion_alarma
import es.botifam.ui.recursos.ajustes_seccion_botiquin
import es.botifam.ui.recursos.ajustes_seccion_grupo
import es.botifam.ui.recursos.ajustes_seccion_permisos
import es.botifam.ui.recursos.ajustes_sin_alarmas_exactas
import es.botifam.ui.recursos.config_nombre_grupo
import es.botifam.ui.recursos.mas_ajustes
import es.botifam.ui.recursos.volver
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** P20 Ajustes del grupo (F001, F010). */
@Composable
fun PantallaAjustes(dependencias: Dependencias, alVolver: () -> Unit) {
    val vm = viewModel { AjustesViewModel(dependencias.ajustesGrupo, dependencias.permisos) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    val foco = LocalFocusManager.current
    LifecycleResumeEffect(Unit) {
        vm.refrescarPermisos()
        onPauseOrDispose { }
    }
    DisposableEffect(Unit) { onDispose { vm.confirmarTodo() } }
    val grupo = estado.grupo
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        es.botifam.ui.comun.Cabecera(stringResource(Res.string.mas_ajustes), alVolver)
        if (grupo == null) return@Column

        Seccion(Res.string.ajustes_seccion_grupo)
        OutlinedTextField(
            value = estado.nombre,
            onValueChange = vm::editarNombre,
            label = { Text(stringResource(Res.string.config_nombre_grupo)) },
            isError = estado.errorNombre != null,
            supportingText = estado.errorNombre?.let { { Text(mensaje(it)) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { foco.clearFocus() }),
            colors = camposSobreFondo(),
            modifier = Modifier.fillMaxWidth().alPerderFoco(vm::confirmarNombre),
        )

        Seccion(Res.string.ajustes_seccion_alarma)
        Interruptor(stringResource(Res.string.ajustes_escalado), grupo.escalado.activo, vm::cambiarEscaladoActivo)
        if (grupo.escalado.activo) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.ajustes_escalado_esperar))
                CampoNumero(estado.minutosEscalado, stringResource(Res.string.ajustes_minutos), estado.errorEscalado?.let { mensaje(it) }, vm::editarMinutosEscalado, vm::confirmarMinutosEscalado)
            }
        }
        Text(
            stringResource(Res.string.ajustes_escalado_explicacion),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Seccion(Res.string.ajustes_seccion_botiquin)
        Text(stringResource(Res.string.ajustes_antelacion))
        CampoNumero(estado.diasAntelacion, stringResource(Res.string.ajustes_dias), estado.errorAntelacion?.let { mensaje(it) }, vm::editarDiasAntelacion, vm::confirmarDiasAntelacion)

        Seccion(Res.string.ajustes_seccion_permisos)
        estado.permisos?.let { p ->
            FilaPermiso(Res.string.ajustes_permiso_notificaciones, p.notificaciones) { vm.abrirAjustes(Permiso.Notificaciones) }
            FilaPermiso(Res.string.ajustes_permiso_alarmas, p.alarmasExactas) { vm.abrirAjustes(Permiso.AlarmasExactas) }
            FilaPermiso(Res.string.ajustes_permiso_pantalla, p.pantallaCompleta) { vm.abrirAjustes(Permiso.PantallaCompleta) }
            if (!p.alarmasExactas) {
                Text(stringResource(Res.string.ajustes_sin_alarmas_exactas), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Llama a [accion] cuando el campo pierde el foco tras haberlo tenido. */
private fun Modifier.alPerderFoco(accion: () -> Unit): Modifier = composed {
    var teniaFoco by remember { mutableStateOf(false) }
    onFocusChanged {
        if (teniaFoco && !it.isFocused) accion()
        teniaFoco = it.isFocused
    }
}

@Composable
private fun Seccion(titulo: StringResource) = es.botifam.ui.comun.CabeceraSeccion(stringResource(titulo))

@Composable
private fun CampoNumero(valor: String, unidad: String, error: String?, alCambiar: (String) -> Unit, alConfirmar: () -> Unit) {
    val foco = LocalFocusManager.current
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        suffix = { Text(unidad) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { foco.clearFocus() }),
        colors = camposSobreFondo(),
        modifier = Modifier.width(180.dp).alPerderFoco(alConfirmar),
    )
}

@Composable
private fun FilaPermiso(nombre: StringResource, concedido: Boolean, alAbrir: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(nombre))
            Text(
                stringResource(if (concedido) Res.string.ajustes_concedido else Res.string.ajustes_no_concedido),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        BotonContorno(shape = MaterialTheme.shapes.small, onClick = alAbrir, containerColor = MaterialTheme.colorScheme.surface) { Text(stringResource(Res.string.ajustes_abrir_ajustes)) }
    }
}

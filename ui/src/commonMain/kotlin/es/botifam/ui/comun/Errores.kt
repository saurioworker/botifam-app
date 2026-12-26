package es.botifam.ui.comun

import androidx.compose.runtime.Composable
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.grupo.Escalado
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.error_hora_futura
import es.botifam.ui.recursos.error_hora_no_de_hoy
import es.botifam.ui.recursos.error_hora_previa
import es.botifam.ui.recursos.error_posponer_limite
import es.botifam.ui.recursos.error_posponer_no_posterior
import es.botifam.ui.recursos.posponer_no_se_puede
import es.botifam.ui.recursos.error_sin_envase
import es.botifam.ui.recursos.error_calendario_lejano
import es.botifam.ui.recursos.error_calendario_sin_dias
import es.botifam.ui.recursos.error_ciclo
import es.botifam.ui.recursos.error_dosis
import es.botifam.ui.recursos.error_fin_anterior
import es.botifam.ui.recursos.error_fin_pasado
import es.botifam.ui.recursos.error_cambio_programado
import es.botifam.ui.recursos.error_fecha_cambio
import es.botifam.ui.recursos.error_tratamiento_finalizado
import es.botifam.ui.recursos.error_suspension_ya_existe
import es.botifam.ui.recursos.error_inicio_suspension
import es.botifam.ui.recursos.error_fin_suspension
import es.botifam.ui.recursos.error_sin_hora_primera
import es.botifam.ui.recursos.error_primera_toma_pasada
import es.botifam.ui.recursos.error_sin_suspension
import es.botifam.ui.recursos.error_horario_repetido
import es.botifam.ui.recursos.error_intervalo
import es.botifam.ui.recursos.error_medicamento
import es.botifam.ui.recursos.error_miembro
import es.botifam.ui.recursos.error_primera_toma
import es.botifam.ui.recursos.error_sin_dias
import es.botifam.ui.recursos.error_sin_horarios
import es.botifam.ui.recursos.error_caducidad_invalida
import es.botifam.ui.recursos.error_caducidad_obligatoria
import es.botifam.ui.recursos.error_cantidad_invalida
import es.botifam.ui.recursos.error_cantidad_negativa
import es.botifam.ui.recursos.error_decimales
import es.botifam.ui.recursos.error_medicamento_repetido
import es.botifam.ui.recursos.error_nombre_medicamento_vacio
import es.botifam.ui.recursos.error_texto_largo
import es.botifam.ui.recursos.error_unidad_vacia
import es.botifam.ui.recursos.error_unidad_con_numero
import es.botifam.ui.recursos.error_antelacion
import es.botifam.ui.recursos.error_escalado
import es.botifam.ui.recursos.error_franja_sin_duracion
import es.botifam.ui.recursos.error_nombre_en_uso
import es.botifam.ui.recursos.error_nombre_grupo_vacio
import es.botifam.ui.recursos.error_nombre_largo
import es.botifam.ui.recursos.error_nombre_miembro_vacio
import org.jetbrains.compose.resources.stringResource

/** Mensaje de un error de validación. `deMiembro` y `deMedicamento` eligen el texto del nombre vacío; `limite`, el de longitud. */
@Composable
fun mensaje(error: ErrorValidacion, deMiembro: Boolean = false, deMedicamento: Boolean = false, limite: Int? = null): String = when (error) {
    ErrorValidacion.NombreVacio -> stringResource(
        when {
            deMedicamento -> Res.string.error_nombre_medicamento_vacio
            deMiembro -> Res.string.error_nombre_miembro_vacio
            else -> Res.string.error_nombre_grupo_vacio
        },
    )
    ErrorValidacion.NombreEnUso -> stringResource(Res.string.error_nombre_en_uso)
    ErrorValidacion.TextoDemasiadoLargo -> stringResource(Res.string.error_texto_largo, limite ?: Nombre.LONGITUD_MAXIMA)
    ErrorValidacion.UnidadVacia -> stringResource(Res.string.error_unidad_vacia)
    ErrorValidacion.UnidadConNumero -> stringResource(Res.string.error_unidad_con_numero)
    ErrorValidacion.MedicamentoRepetido -> stringResource(Res.string.error_medicamento_repetido)
    ErrorValidacion.CantidadInvalida -> stringResource(Res.string.error_cantidad_invalida)
    ErrorValidacion.CantidadNegativa -> stringResource(Res.string.error_cantidad_negativa)
    ErrorValidacion.DemasiadosDecimales -> stringResource(Res.string.error_decimales)
    ErrorValidacion.CaducidadObligatoria -> stringResource(Res.string.error_caducidad_obligatoria)
    ErrorValidacion.CaducidadInvalida -> stringResource(Res.string.error_caducidad_invalida)
    ErrorValidacion.DosisInvalida -> stringResource(Res.string.error_dosis)
    ErrorValidacion.HorarioRepetido -> stringResource(Res.string.error_horario_repetido)
    ErrorValidacion.SinHorarios -> stringResource(Res.string.error_sin_horarios)
    ErrorValidacion.SinDias -> stringResource(Res.string.error_sin_dias)
    ErrorValidacion.IntervaloNulo -> stringResource(Res.string.error_intervalo)
    ErrorValidacion.CicloFueraDeLimites -> stringResource(Res.string.error_ciclo)
    ErrorValidacion.CalendarioSinDiasFuturos -> stringResource(Res.string.error_calendario_sin_dias)
    ErrorValidacion.CalendarioDemasiadoLejano -> stringResource(Res.string.error_calendario_lejano)
    ErrorValidacion.PrimeraTomaAnteriorAlInicio -> stringResource(Res.string.error_primera_toma)
    ErrorValidacion.FinAnteriorAlInicio -> stringResource(Res.string.error_fin_anterior)
    ErrorValidacion.FinEnElPasado -> stringResource(Res.string.error_fin_pasado)
    ErrorValidacion.CambioYaProgramado -> stringResource(Res.string.error_cambio_programado)
    ErrorValidacion.FechaCambioNoPosterior -> stringResource(Res.string.error_fecha_cambio)
    ErrorValidacion.TratamientoFinalizado -> stringResource(Res.string.error_tratamiento_finalizado)
    ErrorValidacion.SuspensionYaExiste -> stringResource(Res.string.error_suspension_ya_existe)
    ErrorValidacion.InicioSuspensionPasado -> stringResource(Res.string.error_inicio_suspension)
    ErrorValidacion.FinSuspensionAnterior -> stringResource(Res.string.error_fin_suspension)
    ErrorValidacion.SinHoraPrimeraToma -> stringResource(Res.string.error_sin_hora_primera)
    ErrorValidacion.PrimeraTomaEnElPasado -> stringResource(Res.string.error_primera_toma_pasada)
    ErrorValidacion.SinSuspensionEnCurso -> stringResource(Res.string.error_sin_suspension)
    ErrorValidacion.MiembroNoDisponible -> stringResource(Res.string.error_miembro)
    ErrorValidacion.MedicamentoNoDisponible -> stringResource(Res.string.error_medicamento)
    ErrorValidacion.HoraRealFutura -> stringResource(Res.string.error_hora_futura)
    ErrorValidacion.HoraNoDeHoy -> stringResource(Res.string.error_hora_no_de_hoy)
    ErrorValidacion.HoraRealAnteriorALaPrevia -> stringResource(Res.string.error_hora_previa)
    ErrorValidacion.SinEnvaseUtilizable -> stringResource(Res.string.error_sin_envase)
    ErrorValidacion.NombreDemasiadoLargo -> stringResource(Res.string.error_nombre_largo, Nombre.LONGITUD_MAXIMA)
    ErrorValidacion.FranjaSinDuracion -> stringResource(Res.string.error_franja_sin_duracion)
    ErrorValidacion.EscaladoFueraDeLimites ->
        stringResource(Res.string.error_escalado, Escalado.LIMITES.first, Escalado.LIMITES.last)
    ErrorValidacion.AntelacionFueraDeLimites ->
        stringResource(Res.string.error_antelacion, AntelacionCaducidad.LIMITES.first, AntelacionCaducidad.LIMITES.last)
    ErrorValidacion.TomaNoPosponible -> stringResource(Res.string.posponer_no_se_puede)
    ErrorValidacion.HoraPosponerNoPosterior -> stringResource(Res.string.error_posponer_no_posterior)
    ErrorValidacion.HoraPosponerFueraDeLimite -> stringResource(Res.string.error_posponer_limite)
}

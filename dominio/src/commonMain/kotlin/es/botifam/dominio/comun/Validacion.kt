package es.botifam.dominio.comun

/** Resultado tipado de una validación de negocio (ADR-006): las excepciones quedan para fallos técnicos. */
sealed interface Validacion<out T> {
    data class Valido<T>(val valor: T) : Validacion<T>
    data class Invalido(val error: ErrorValidacion) : Validacion<Nothing>
}

/** Errores de validación que la interfaz traduce a mensajes. */
enum class ErrorValidacion {
    NombreVacio,
    NombreDemasiadoLargo,
    NombreEnUso,
    TextoDemasiadoLargo,
    UnidadVacia,
    UnidadConNumero,
    MedicamentoRepetido,
    CantidadInvalida,
    CantidadNegativa,
    DemasiadosDecimales,
    CaducidadObligatoria,
    CaducidadInvalida,
    DosisInvalida,
    HorarioRepetido,
    SinHorarios,
    SinDias,
    IntervaloNulo,
    CicloFueraDeLimites,
    CalendarioSinDiasFuturos,
    CalendarioDemasiadoLejano,
    PrimeraTomaAnteriorAlInicio,
    FinAnteriorAlInicio,
    FinEnElPasado,
    MiembroNoDisponible,
    MedicamentoNoDisponible,
    HoraRealFutura,
    HoraNoDeHoy,
    HoraRealAnteriorALaPrevia,
    SinEnvaseUtilizable,
    CambioYaProgramado,
    FechaCambioNoPosterior,
    TratamientoFinalizado,
    SuspensionYaExiste,
    InicioSuspensionPasado,
    FinSuspensionAnterior,
    SinHoraPrimeraToma,
    PrimeraTomaEnElPasado,
    SinSuspensionEnCurso,
    FranjaSinDuracion,
    EscaladoFueraDeLimites,
    AntelacionFueraDeLimites,
    TomaNoPosponible,
    HoraPosponerNoPosterior,
    HoraPosponerFueraDeLimite,
}

/** Para datos ya validados al guardarlos (por ejemplo, al leerlos de la base de datos). */
fun <T> Validacion<T>.valorValido(): T = when (this) {
    is Validacion.Valido -> valor
    is Validacion.Invalido -> error("Dato almacenado inválido: $error")
}

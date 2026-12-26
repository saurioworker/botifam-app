package es.botifam.ui.principal

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import es.botifam.ui.recursos.nombre_app
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import es.botifam.ui.Dependencias
import es.botifam.ui.ajustes.PantallaAjustes
import es.botifam.ui.comun.FondoDecorativo
import es.botifam.ui.hoy.PantallaHoy
import es.botifam.ui.botiquin.PantallaBotiquin
import es.botifam.ui.botiquin.PantallaDetalleMedicamento
import es.botifam.ui.botiquin.PantallaFormularioMedicamento
import es.botifam.ui.botiquin.PantallaMedicamentosRetirados
import es.botifam.ui.miembros.PantallaFormularioMiembro
import es.botifam.ui.tratamientos.PantallaDetalleTratamiento
import es.botifam.ui.tratamientos.PantallaModificarTratamiento
import es.botifam.ui.tratamientos.PantallaNuevoTratamiento
import es.botifam.ui.tratamientos.PantallaTratamientos
import es.botifam.ui.miembros.PantallaMiembros
import es.botifam.ui.miembros.PantallaRetirados
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.icono_botiquin
import es.botifam.ui.recursos.icono_hoy
import es.botifam.ui.recursos.icono_mas
import es.botifam.ui.recursos.icono_tratamientos
import es.botifam.ui.recursos.mas_ajustes
import es.botifam.ui.recursos.mas_ajustes_detalle
import es.botifam.ui.recursos.idioma_apariencia
import es.botifam.ui.recursos.idioma_apariencia_detalle
import es.botifam.ui.recursos.acerca_titulo
import es.botifam.ui.recursos.acerca_detalle
import es.botifam.ui.recursos.mas_historial
import es.botifam.ui.recursos.mas_historial_detalle
import es.botifam.ui.recursos.mas_miembros
import es.botifam.ui.recursos.nav_botiquin
import es.botifam.ui.recursos.nav_hoy
import es.botifam.ui.recursos.nav_mas
import es.botifam.ui.recursos.nav_tratamientos
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Destinos de la barra inferior (mapa de navegación, D-048). */
private enum class Pestana(val ruta: String, val texto: StringResource, val icono: DrawableResource) {
    Hoy("hoy", Res.string.nav_hoy, Res.drawable.icono_hoy),
    Tratamientos("tratamientos", Res.string.nav_tratamientos, Res.drawable.icono_tratamientos),
    Botiquin("botiquin", Res.string.nav_botiquin, Res.drawable.icono_botiquin),
    Mas("mas", Res.string.nav_mas, Res.drawable.icono_mas),
}

private const val RUTA_AJUSTES = "mas/ajustes"
private const val RUTA_IDIOMA = "mas/idioma"
private const val RUTA_LIMPIAR = "mas/historial/limpiar"
private const val RUTA_ACERCA = "mas/acerca"
private const val RUTA_MED_NUEVO = "botiquin/nuevo"
private const val RUTA_TRAT_NUEVO = "tratamientos/nuevo"
private const val RUTA_TRAT = "tratamientos/tratamiento"
/** P06 abierta en «Finalizados», la vuelta tras eliminar un tratamiento (D-188(2)). */
private const val RUTA_TRAT_FINALIZADOS = "tratamientos/finalizados"
private const val RUTA_MED = "botiquin/medicamento"
private const val RUTA_MED_EDITAR = "botiquin/editar"
private const val RUTA_MED_RETIRADOS = "botiquin/retirados"
private const val RUTA_MIEMBROS = "mas/miembros"
private const val RUTA_MIEMBRO_NUEVO = "mas/miembros/nuevo"
private const val RUTA_MIEMBRO_EDITAR = "mas/miembros/editar"
private const val RUTA_RETIRADOS = "mas/miembros/retirados"
private const val RUTA_HISTORIAL = "mas/historial"

/** Tope del tamaño común de las etiquetas de la barra inferior, en sp finales, ya con la escala aplicada (D-208(6), D-210(4)). */
internal const val TOPE_ETIQUETA_BARRA_SP: Float = 14f

/**
 * Mínimo legible de las etiquetas de la barra inferior, en sp finales (D-208(6), D-210(1)). No entra en el cálculo
 * ([tamanoEtiquetasBarra] baja de él si hace falta y no sube una partida menor, D-210(3)(6)): es el criterio con el que
 * se confirma, midiendo en 360 dp con letra máxima, que los ocho idiomas caben sin bajar de él.
 */
internal const val MINIMO_ETIQUETA_BARRA_SP: Float = 10f

/** Paso con el que se baja el tamaño común desde el de partida (D-210(5)). */
internal const val PASO_ETIQUETA_BARRA_SP: Float = 0.25f

/**
 * Tamaño común de las cuatro etiquetas de la barra inferior (D-207, D-210, UX-35), en sp finales.
 *
 * Se parte de `min(partida, tope)` y se baja en pasos de [paso] (`inicio - k * paso`) hasta que caben todas
 * (`anchoPorSp * candidato <= anchoDisponible`, tolerancia 1e-4 dp). Sin suelo en el mínimo y sin subir una partida
 * menor (D-210(3)(6)). Si no cabe ninguno, devuelve el último candidato positivo; con [anchosPorSp] vacía, `inicio`.
 *
 * @param partida tamaño de `labelMedium` con la escala efectiva, en sp finales (D-210(4)). Debe ser > 0.
 * @param anchosPorSp ancho en dp de cada etiqueta en negrita con 1 sp final de letra (D-210(2)).
 * @param anchoDisponible ancho en dp que deja a su etiqueta cada pestaña de la barra.
 * @param tope tamaño máximo, en sp finales.
 * @param paso decremento en sp. Debe ser > 0.
 * @throws IllegalArgumentException si `partida <= 0` o `paso <= 0`.
 */
internal fun tamanoEtiquetasBarra(
    partida: Float,
    anchosPorSp: List<Float>,
    anchoDisponible: Float,
    tope: Float = TOPE_ETIQUETA_BARRA_SP,
    paso: Float = PASO_ETIQUETA_BARRA_SP,
): Float {
    require(partida > 0f) { "partida debe ser > 0: $partida" }
    require(paso > 0f) { "paso debe ser > 0: $paso" }
    val inicio = kotlin.math.min(partida, tope)
    if (anchosPorSp.isEmpty()) return inicio
    var ultimo = inicio
    var k = 0
    while (true) {
        // Cada candidato desde el inicio, sin restas acumuladas, para no arrastrar error de coma flotante.
        val candidato = inicio - k * paso
        if (candidato <= 0f) return ultimo
        if (anchosPorSp.all { it * candidato <= anchoDisponible + TOLERANCIA_ANCHO_DP }) return candidato
        ultimo = candidato
        k++
    }
}

/** Tolerancia de coma flotante, a favor de caber, al comparar el ancho de una etiqueta con el disponible. */
private const val TOLERANCIA_ANCHO_DP = 1e-4f

/**
 * Separación horizontal entre los ítems de `NavigationBar`. Copia el valor interno de Material 3 1.9.0
 * (`Arrangement.spacedBy(8.dp)` en la fila de la barra): si una versión futura lo cambia, el ancho disponible por
 * etiqueta calculado en [BarraInferior] dejaría de coincidir con el real.
 */
private val SEPARACION_PESTANAS = 8.dp

/**
 * Píxeles que se descuentan del ancho de cada pestaña antes de calcular el tamaño común: el texto dibujado ocupa su
 * ancho redondeado hacia arriba al píxel entero, y la proporción medida a 100 sp no lo recoge. Un píxel basta.
 */
private const val MARGEN_REDONDEO_PX = 1

/**
 * El estilo con el interlineado y el espaciado entre letras expresados en em, proporcionales al tamaño de letra.
 *
 * Material 3 da a `labelMedium` un espaciado fijo en sp (0,5 sp). Las etiquetas de la barra se miden a 100 sp y se
 * dibujan al tamaño común con la escala local a 1: un espaciado fijo pesaría casi nada en la medida y bastante en el
 * dibujo, y el ancho dejaría de ser proporcional al tamaño (lo que supone [tamanoEtiquetasBarra]). En em, el ancho
 * escala con el tamaño y, al tamaño de partida, el aspecto es el mismo que con los valores en sp. Los valores que no
 * están en sp (o un tamaño que no lo esté) se quedan sin especificar.
 */
internal fun TextStyle.conMedidasProporcionales(): TextStyle {
    fun proporcional(valor: TextUnit): TextUnit = when {
        valor.isEm -> valor
        valor.isSp && fontSize.isSp && fontSize.value > 0f -> (valor.value / fontSize.value).em
        else -> TextUnit.Unspecified
    }
    return copy(lineHeight = proporcional(lineHeight), letterSpacing = proporcional(letterSpacing))
}

/** Navegación principal con la barra inferior. Las pantallas sin feature implementada son provisionales. */
@Composable
fun Principal(dependencias: Dependencias) {
    val nav = rememberNavController()
    // Una acción desde una notificación lleva a Hoy, que abre la hoja de la toma (D-088).
    val peticion by dependencias.peticionToma.collectAsState()
    LaunchedEffect(peticion) {
        if (peticion != null) nav.navigate(Pestana.Hoy.ruta) { popUpTo(nav.graph.findStartDestination().id); launchSingleTop = true }
    }
    val medicamento by dependencias.peticionMedicamento.collectAsState()
    LaunchedEffect(medicamento) {
        medicamento?.let {
            dependencias.peticionMedicamento.value = null
            nav.navigate(Pestana.Botiquin.ruta) { popUpTo(nav.graph.findStartDestination().id); launchSingleTop = true }
            nav.navigate("$RUTA_MED/$it")
        }
    }
    // Al abrir la app o volver a ella se completa la ventana de tomas (ADR-002, D-111).
    val alcance = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        alcance.launch { dependencias.gestionTomas.actualizarVentana() }
        onPauseOrDispose { }
    }
    val entrada by nav.currentBackStackEntryAsState()
    val rutaActual = entrada?.destination?.route
    Scaffold(
        bottomBar = {
            BarraInferior(rutaActual) { pestana ->
                // Cada pestaña abre siempre su pantalla principal, sin recordar la última abierta.
                nav.navigate(pestana.ruta) {
                    popUpTo(nav.graph.findStartDestination().id)
                    launchSingleTop = true
                }
            }
        },
    ) { margen ->
        // Los márgenes del Scaffold (barras del sistema y barra inferior) se consumen aquí, para que el
        // imePadding() de los formularios solo aparte lo que tapa el teclado y no los sume otra vez.
        NavHost(nav, startDestination = Pestana.Hoy.ruta, modifier = Modifier.padding(margen).consumeWindowInsets(margen)) {
            composable(Pestana.Hoy.ruta) {
                FondoPestana(dependencias) {
                    PantallaHoy(dependencias, alCorregirInventario = { id -> nav.navigate("$RUTA_MED/$id") })
                }
            }
            composable(Pestana.Tratamientos.ruta) {
                FondoPestana(dependencias) {
                    PantallaTratamientos(dependencias, alNuevo = { nav.navigate(RUTA_TRAT_NUEVO) }, alAbrir = { id -> nav.navigate("$RUTA_TRAT/$id") })
                }
            }
            composable(RUTA_TRAT_FINALIZADOS) {
                FondoPestana(dependencias) {
                    PantallaTratamientos(
                        dependencias, alNuevo = { nav.navigate(RUTA_TRAT_NUEVO) }, alAbrir = { id -> nav.navigate("$RUTA_TRAT/$id") }, enFinalizados = true,
                    )
                }
            }
            composable(RUTA_TRAT_NUEVO) { FondoPestana(dependencias) { PantallaNuevoTratamiento(dependencias, alVolver = { nav.popBackStack() }) } }
            composable("$RUTA_TRAT/{id}") { entrada ->
                FondoPestana(dependencias) {
                PantallaDetalleTratamiento(
                    dependencias, entrada.savedStateHandle.get<String>("id").orEmpty(), alVolver = { nav.popBackStack() },
                    alModificar = { id -> nav.navigate("$RUTA_TRAT/$id/modificar") },
                    alVerHistorial = { id -> nav.navigate("$RUTA_TRAT/$id/historial") },
                    // Siempre a «Finalizados», se abriera P09 desde P06 o desde un medicamento (D-188(2)).
                    alEliminado = {
                        nav.navigate(RUTA_TRAT_FINALIZADOS) {
                            popUpTo(nav.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    },
                )
                }
            }
            // P23, con fondo decorativo como el resto de pantallas abiertas con «‹» (D-196(10)).
            composable("$RUTA_TRAT/{id}/historial") { entrada ->
                FondoPestana(dependencias) {
                es.botifam.ui.historial.PantallaHistorialTratamiento(dependencias, entrada.savedStateHandle.get<String>("id").orEmpty(), alVolver = { nav.popBackStack() })
                }
            }
            composable("$RUTA_TRAT/{id}/modificar") { entrada ->
                FondoPestana(dependencias) {
                    PantallaModificarTratamiento(dependencias, entrada.savedStateHandle.get<String>("id").orEmpty(), alVolver = { nav.popBackStack() })
                }
            }
            composable(Pestana.Botiquin.ruta) {
                FondoPestana(dependencias) {
                    PantallaBotiquin(
                        dependencias,
                        alNuevo = { nav.navigate(RUTA_MED_NUEVO) },
                        alAbrir = { id -> nav.navigate("$RUTA_MED/$id") },
                        alVerRetirados = { nav.navigate(RUTA_MED_RETIRADOS) },
                    )
                }
            }
            composable(RUTA_MED_NUEVO) {
                FondoPestana(dependencias) {
                    PantallaFormularioMedicamento(
                        dependencias, null,
                        alVolver = { nav.popBackStack() },
                        // Tras el alta se abre el detalle con «Añadir envase» ya presentado (D-074, D-136).
                        alGuardarNuevo = { id -> nav.navigate("$RUTA_MED/$id/alta") { popUpTo(RUTA_MED_NUEVO) { inclusive = true } } },
                    )
                }
            }
            composable("$RUTA_MED/{id}") { entrada ->
                FondoPestana(dependencias) {
                val id = entrada.savedStateHandle.get<String>("id").orEmpty()
                PantallaDetalleMedicamento(
                    dependencias, id, alVolver = { nav.popBackStack() }, alEditar = { nav.navigate("$RUTA_MED_EDITAR/$id") },
                    alAbrirTratamiento = { t -> nav.navigate("$RUTA_TRAT/$t") },
                )
                }
            }
            composable("$RUTA_MED/{id}/alta") { entrada ->
                FondoPestana(dependencias) {
                val id = entrada.savedStateHandle.get<String>("id").orEmpty()
                PantallaDetalleMedicamento(
                    dependencias, id, alVolver = { nav.popBackStack() }, alEditar = { nav.navigate("$RUTA_MED_EDITAR/$id") },
                    alAbrirTratamiento = { t -> nav.navigate("$RUTA_TRAT/$t") }, abrirEnvase = true,
                )
                }
            }
            composable("$RUTA_MED_EDITAR/{id}") { entrada ->
                FondoPestana(dependencias) {
                    PantallaFormularioMedicamento(
                        dependencias, entrada.savedStateHandle.get<String>("id"),
                        alVolver = { nav.popBackStack() }, alGuardarNuevo = { nav.popBackStack() },
                    )
                }
            }
            composable(RUTA_MED_RETIRADOS) { FondoPestana(dependencias) { PantallaMedicamentosRetirados(dependencias, alVolver = { nav.popBackStack() }) } }
            composable(Pestana.Mas.ruta) {
                FondoPestana(dependencias) {
                    Mas(
                        alAbrirMiembros = { nav.navigate(RUTA_MIEMBROS) },
                        alAbrirHistorial = { nav.navigate(RUTA_HISTORIAL) },
                        alAbrirAjustes = { nav.navigate(RUTA_AJUSTES) },
                        alAbrirIdioma = { nav.navigate(RUTA_IDIOMA) },
                        alAbrirAcerca = { nav.navigate(RUTA_ACERCA) },
                    )
                }
            }
            composable(RUTA_MIEMBROS) {
                FondoPestana(dependencias) {
                PantallaMiembros(
                    dependencias,
                    alVolver = { nav.popBackStack() },
                    alNuevo = { nav.navigate(RUTA_MIEMBRO_NUEVO) },
                    alEditar = { id -> nav.navigate("$RUTA_MIEMBRO_EDITAR/$id") },
                    alVerRetirados = { nav.navigate(RUTA_RETIRADOS) },
                )
                }
            }
            composable(RUTA_MIEMBRO_NUEVO) { FondoPestana(dependencias) { PantallaFormularioMiembro(dependencias, null, alVolver = { nav.popBackStack() }) } }
            composable("$RUTA_MIEMBRO_EDITAR/{id}") { entrada ->
                FondoPestana(dependencias) {
                    PantallaFormularioMiembro(dependencias, entrada.savedStateHandle.get<String>("id"), alVolver = { nav.popBackStack() })
                }
            }
            composable(RUTA_RETIRADOS) { FondoPestana(dependencias) { PantallaRetirados(dependencias, alVolver = { nav.popBackStack() }) } }
            composable(RUTA_HISTORIAL) {
                FondoPestana(dependencias) {
                es.botifam.ui.historial.PantallaHistorial(dependencias, alVolver = { nav.popBackStack() }, alLimpiar = { nav.navigate(RUTA_LIMPIAR) })
                }
            }
            composable(RUTA_LIMPIAR) { FondoPestana(dependencias) { es.botifam.ui.historial.PantallaLimpiarHistorial(dependencias, alVolver = { nav.popBackStack() }) } }
            composable(RUTA_AJUSTES) {
                FondoPestana(dependencias) {
                PantallaAjustes(dependencias, alVolver = { nav.popBackStack() })
                }
            }
            composable(RUTA_ACERCA) {
                // También con fondo (D-184(2)); la licencia de Inter se abre en una HojaCompleta, que también lo lleva (D-214(1)).
                FondoPestana(dependencias) { es.botifam.ui.acerca.PantallaAcercaDe(dependencias, alVolver = { nav.popBackStack() }) }
            }
            composable(RUTA_IDIOMA) {
                es.botifam.ui.preferencias.PantallaIdiomaApariencia(dependencias, alVolver = { nav.popBackStack() })
            }
        }
    }
}

/**
 * Barra inferior: clara y separada por una línea suave (D-126), con las cuatro pestañas.
 *
 * Las etiquetas tienen un tamaño común para toda la barra (D-207, D-210, UX-35), calculado una sola vez con
 * [tamanoEtiquetasBarra]: se miden las cuatro en negrita, elegida o no (D-210(2)), así que el tamaño no cambia al pasar
 * de una pestaña a otra. Cada etiqueta va en una línea, sin «…» ni reducción por su cuenta.
 */
@Composable
private fun BarraInferior(rutaActual: String?, alElegir: (Pestana) -> Unit) {
    val densidad = LocalDensity.current
    val direccion = LocalLayoutDirection.current
    val etiqueta = MaterialTheme.typography.labelMedium
    // Tamaño de partida en sp finales: toDp() aplica la escala efectiva, también la curva no lineal de Android 14+ (D-210(4)).
    val partida = with(densidad) { etiqueta.fontSize.toDp().value }
    // Interlineado y espaciado entre letras en em: el mismo estilo se mide a 100 sp y se dibuja al tamaño común.
    val estiloBarra = etiqueta.conMedidasProporcionales()
    val textos = Pestana.entries.map { stringResource(it.texto) }
    val medidor = rememberTextMeasurer()
    // Con escala 1, 100 sp son 100 dp: el ancho medido, en dp, entre 100 es el ancho por sp final.
    val densidadSinEscala = Density(densidad.density, fontScale = 1f)
    val estiloMedida = estiloBarra.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 100.sp)
    val anchosPorSp = remember(textos, estiloMedida, densidad) {
        textos.map { texto ->
            val ancho = medidor.measure(texto, estiloMedida, maxLines = 1, softWrap = false, density = densidadSinEscala).size.width
            ancho / densidad.density / 100f
        }
    }
    val margenes = NavigationBarDefaults.windowInsets
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Material 3 reparte la fila en cuatro ítems de igual peso, separados por SEPARACION_PESTANAS, tras los
        // márgenes laterales de la barra; la etiqueta se mide con el ancho entero de su ítem.
        val libresPx = constraints.maxWidth - margenes.getLeft(densidad, direccion) - margenes.getRight(densidad, direccion) -
            (Pestana.entries.size - 1) * with(densidad) { SEPARACION_PESTANAS.roundToPx() }
        // Se descuenta MARGEN_REDONDEO_PX: el texto dibujado redondea su ancho hacia arriba al píxel entero.
        val disponible = (libresPx / Pestana.entries.size - MARGEN_REDONDEO_PX).coerceAtLeast(0) / densidad.density
        val tamano = tamanoEtiquetasBarra(partida, anchosPorSp, disponible)
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Pestana.entries.forEach { pestana ->
                    val elegida = rutaActual == pestana.ruta || rutaActual?.startsWith(pestana.ruta + "/") == true
                    NavigationBarItem(
                        selected = elegida,
                        onClick = { alElegir(pestana) },
                        // Iconos a color de saurioworker (05-ui/iconos): se muestran sin teñir.
                        icon = { Icon(painterResource(pestana.icono), contentDescription = null, tint = Color.Unspecified) },
                        // Una sola línea con el tamaño común, sin «…» (D-207, D-210). La elegida, además, en negrita y
                        // con una raya corta debajo (D-196(8)): no depende solo del color del indicador (D-112).
                        label = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // Escala local 1: tamano.sp se dibuja a tamano dp, el tamaño final ya calculado (D-210(4)).
                                CompositionLocalProvider(LocalDensity provides densidadSinEscala) {
                                    Text(
                                        stringResource(pestana.texto), maxLines = 1, softWrap = false,
                                        fontSize = tamano.sp, lineHeight = estiloBarra.lineHeight,
                                        letterSpacing = estiloBarra.letterSpacing,
                                        fontWeight = if (elegida) androidx.compose.ui.text.font.FontWeight.Bold else null,
                                    )
                                }
                                Box(
                                    Modifier.padding(top = 3.dp).size(width = 18.dp, height = 3.dp).background(
                                        if (elegida) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        androidx.compose.foundation.shape.CircleShape,
                                    ),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Fondo decorativo de las cuatro pestañas (F013, D-183(1)), de «Acerca de» (D-184(2)) y de las pantallas que se abren
 * con «‹» (D-196(10)): detalles de tratamiento y de medicamento, historiales, Miembros, retirados y Ajustes del grupo;
 * y de los formularios y Limpieza (D-214(1)). Las hojas a pantalla completa lo toman de su pantalla
 * ([es.botifam.ui.comun.LocalFondoActivo]). «Idioma y apariencia» lo pone ella misma, con el estado de su interruptor.
 * Diálogos de confirmación, alarma y arranque no lo llevan (D-214(2)). Lee la preferencia al
 * componerse: el `NavHost` vuelve a componer la pestaña al volver a ella, así que un cambio hecho en «Idioma y
 * apariencia» se ve sin «Guardar» ni recrear la pantalla.
 */
@Composable
private fun FondoPestana(dependencias: Dependencias, contenido: @Composable () -> Unit) {
    val activo = remember { dependencias.preferencias.fondoDecorativo() }
    FondoDecorativo(activo, contenido = contenido)
}

/** Menú «Más»: Miembros, Historial y Ajustes del grupo. */
@Composable
private fun Mas(alAbrirMiembros: () -> Unit, alAbrirHistorial: () -> Unit, alAbrirAjustes: () -> Unit, alAbrirIdioma: () -> Unit, alAbrirAcerca: () -> Unit) {
    val opciones = listOf(
        Triple(Res.string.mas_miembros, null, alAbrirMiembros),
        Triple(Res.string.mas_historial, Res.string.mas_historial_detalle, alAbrirHistorial),
        Triple(Res.string.mas_ajustes, Res.string.mas_ajustes_detalle, alAbrirAjustes),
        Triple(Res.string.idioma_apariencia, Res.string.idioma_apariencia_detalle, alAbrirIdioma),
        Triple(Res.string.acerca_titulo, Res.string.acerca_detalle, alAbrirAcerca),
    )
    // Desplazable: con la letra grande la lista no cabe entera.
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
        es.botifam.ui.comun.TituloPantalla(stringResource(Res.string.nav_mas), antetitulo = stringResource(Res.string.nombre_app))
        es.botifam.ui.comun.ListaEnTarjeta(opciones) { (titulo, detalle, abrir) ->
            es.botifam.ui.comun.FilaNavegable(abrir) {
                Text(stringResource(titulo), style = MaterialTheme.typography.titleSmall)
                detalle?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}


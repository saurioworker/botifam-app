package es.botifam.ui.comun

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.remember
import kotlin.math.floor
import es.botifam.ui.recursos.ico_omitida
import es.botifam.ui.recursos.ico_realizada
import es.botifam.ui.recursos.ico_reloj
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.hoy.palabras
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.ico_chevron
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/*
 * Piezas del rediseño (D-126), comunes a todas las pantallas: tarjetas claras con borde suave, chips en
 * píldora, selector segmentado e iconos de trazo. Los estados llevan siempre texto o icono (D-112).
 */

/** Tarjeta: superficie clara con borde suave y esquinas de 16 dp. */
@Composable
fun Tarjeta(modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null, contenido: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainerLowest
    val borde = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (alPulsar != null) {
        Surface(onClick = alPulsar, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = borde) { contenido() }
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = borde) { contenido() }
    }
}

/** Icono de trazo de la app (composeResources/drawable/ico_*), teñido con el color dado; [descripcion] solo si va sin texto (UX-29). */
@Composable
fun Icono(
    icono: DrawableResource,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tamano: Dp = 18.dp,
    modifier: Modifier = Modifier,
    descripcion: String? = null,
    estiloTexto: TextStyle? = null,
    // Con [estiloTexto], tamaño ya decidido por el llamador con tamanoIconoSinPartir (D-213(7)); null: el de SV-3.
    tamanoFinal: Dp? = null,
) {
    // Descripción solo si el icono no acompaña a un texto (UX-29).
    if (estiloTexto == null) {
        Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = modifier.size(tamano))
        return
    }
    // Acompaña a un texto: tamaño de SV-3 y centrado en su primera línea (D-212(3)); la fila va con Alignment.Top.
    val (medida, arriba) = iconoPrimeraLinea(tamano, estiloTexto, tamanoFinal)
    Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = modifier.padding(top = arriba).size(medida))
}

/** Estado de una toma en una línea: icono de 16 dp y texto (D-196(4), D-209(2)(5)); el icono es decorativo (UX-29). */
@Composable
internal fun LineaEstado(icono: DrawableResource, texto: String, color: Color) {
    val estilo = MaterialTheme.typography.labelLarge
    IconoConTexto(icono, color, 16.dp, 6.dp, estilo, texto) { m -> Text(texto, style = estilo, color = color, modifier = m) }
}

/** Icono de cada estado (UX-08, §7): Pendiente `ico_reloj`; Realizada `ico_realizada`; Omitida `ico_omitida`. */
internal fun iconoEstadoToma(estado: EstadoToma): DrawableResource = when (estado) {
    EstadoToma.Pendiente -> Res.drawable.ico_reloj
    EstadoToma.Realizada -> Res.drawable.ico_realizada
    EstadoToma.Omitida -> Res.drawable.ico_omitida
}

/** Color de la línea de estado (§7, SV-4): Realizada `primary`; Pendiente y Omitida `onSurfaceVariant`. Nunca `tertiary`. */
internal fun colorEstadoToma(colores: ColorScheme, estado: EstadoToma): Color = when (estado) {
    EstadoToma.Realizada -> colores.primary
    EstadoToma.Pendiente, EstadoToma.Omitida -> colores.onSurfaceVariant
}

/**
 * Selector segmentado (Hoy / Mañana): la opción elegida es una píldora clara sobre un carril. Si algún texto
 * no cabe en una línea en su parte del carril (se mide con la letra y el idioma actuales), las opciones se
 * muestran como lista vertical a todo el ancho, con una marca ✓ en la elegida (UX-28, UX-32).
 */
@Composable
fun Segmentado(opciones: List<Pair<String, DrawableResource?>>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    // Se reserva el icono de SV-3 en todas las opciones: la elegida lleva ✓ aunque no tenga icono (D-212(3)).
    val reserva = tamanoIcono(16.dp, MaterialTheme.typography.labelLarge)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val densidad = LocalDensity.current
        val parte = (maxWidth - 8.dp) / opciones.size.coerceAtLeast(1)
        val caben = opciones.all { (texto, _) ->
            val ancho = with(densidad) { medidor.measure(texto, estilo, maxLines = 1, softWrap = false).size.width.toDp() }
            ancho + reserva + 6.dp + 24.dp <= parte
        }
        if (caben) SegmentadoHorizontal(opciones, elegida, alElegir) else SegmentadoVertical(opciones, elegida, alElegir)
    }
}

/**
 * Fondo de la opción elegida de un segmentado (D-196(2)): más claro que el carril en los dos temas, blanco en
 * claro y el contenedor más alto en oscuro. Sobre los dos, el contorno `outline` pasa de 3:1 (D-173).
 */
@Composable
private fun fondoElegido(): Color {
    val c = MaterialTheme.colorScheme
    return if (c.surface.luminance() > 0.5f) c.surfaceContainerLowest else c.surfaceContainerHighest
}

@Composable
private fun SegmentadoVertical(opciones: List<Pair<String, DrawableResource?>>, elegida: Int, alElegir: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surfaceContainer, border = BorderStroke(1.dp, c.outlineVariant)) {
        Column(Modifier.padding(4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            opciones.forEachIndexed { i, (texto, icono) ->
                val sel = i == elegida
                val tinta = if (sel) c.onSurface else c.onSurfaceVariant
                // Una fila por opción, accesible como selección; la elegida lleva contorno, ✓ y negrita (D-112, D-196(2)).
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = sel, role = Role.RadioButton, onClick = { alElegir(i) }),
                    shape = MaterialTheme.shapes.medium,
                    color = if (sel) fondoElegido() else Color.Transparent,
                    contentColor = tinta,
                    border = if (sel) BorderStroke(1.dp, c.outline) else null,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Iconos de SV-3 centrados en la primera línea del texto (D-212(3)).
                        val estilo = MaterialTheme.typography.labelLarge
                        val peso = if (sel) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium
                        val palabra = anchoPalabraMasLarga(texto, estilo.copy(fontWeight = peso))
                        // Los dos iconos de la línea (el propio y la ✓) se deciden juntos (D-213(7), C2-1 A): con los
                        // dos de SV-3, sus huecos de 8 dp y la palabra más larga, o caben todos o los dos vuelven al de hoy.
                        val iconoSv3 = tamanoIcono(16.dp, estilo)
                        val marcaSv3 = tamanoIcono(18.dp, estilo)
                        // Pares (hoy, SV-3) de los iconos que hay en la línea; entre ellos, un hueco más de 8 dp.
                        val iconos = listOfNotNull(if (icono != null) 16f to iconoSv3.value else null, if (sel) 18f to marcaSv3.value else null)
                        BoxWithConstraints(Modifier.weight(1f)) {
                            val conSv3 = iconos.isEmpty() || run {
                                val entre = 8f * (iconos.size - 1)
                                val juntosHoy = iconos.sumOf { it.first.toDouble() }.toFloat() + entre
                                val juntosSv3 = iconos.sumOf { it.second.toDouble() }.toFloat() + entre
                                tamanoIconoSinPartir(juntosHoy, juntosSv3, 8f, palabra.value, maxWidth.value) == juntosSv3
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                if (icono != null) {
                                    Icono(icono, tinta, 16.dp, Modifier.padding(end = 8.dp), estiloTexto = estilo, tamanoFinal = if (conSv3) iconoSv3 else 16.dp)
                                }
                                Text(texto, style = estilo, color = tinta, modifier = Modifier.weight(1f), fontWeight = peso)
                                if (sel) {
                                    Icono(Res.drawable.ico_realizada, tinta, 18.dp, Modifier.padding(start = 8.dp), estiloTexto = estilo, tamanoFinal = if (conSv3) marcaSv3 else 18.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentadoHorizontal(opciones: List<Pair<String, DrawableResource?>>, elegida: Int, alElegir: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    // La opción elegida va sobre una superficie con contorno, con ✓ delante y en negrita: se distingue por la
    // marca, el contorno y el grosor, no solo por un matiz del fondo (D-112, D-196(2)).
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surfaceContainer, border = BorderStroke(1.dp, c.outlineVariant)) {
        Row(Modifier.padding(4.dp)) {
            opciones.forEachIndexed { i, (texto, icono) ->
                val sel = i == elegida
                val tinta = if (sel) c.onSurface else c.onSurfaceVariant
                Surface(
                    onClick = { alElegir(i) },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).semantics { selected = sel },
                    shape = MaterialTheme.shapes.medium,
                    color = if (sel) fondoElegido() else Color.Transparent,
                    contentColor = tinta,
                    border = if (sel) BorderStroke(1.dp, c.outline) else null,
                ) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        val estilo = MaterialTheme.typography.labelLarge
                        val peso = if (sel) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium
                        val marca = if (sel) Res.drawable.ico_realizada else icono
                        if (marca != null) {
                            IconoConTexto(marca, tinta, 16.dp, 6.dp, estilo.copy(fontWeight = peso), texto) { m -> Text(texto, style = estilo, color = tinta, fontWeight = peso, modifier = m) }
                        } else {
                            Text(texto, style = estilo, color = tinta, fontWeight = peso)
                        }
                    }
                }
            }
        }
    }
}

/** Chip en píldora: si está elegido, relleno del color principal y con ✓ delante (D-196(3)); si no, claro con borde. */
@Composable
fun Chip(texto: String, elegido: Boolean, alPulsar: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = alPulsar,
        shape = CircleShape,
        color = if (elegido) c.primary else c.surfaceContainerLowest,
        contentColor = if (elegido) c.onPrimary else c.onSurface,
        border = if (elegido) null else BorderStroke(1.dp, c.outline),
    ) {
        Row(Modifier.padding(start = if (elegido) 12.dp else 16.dp, end = 16.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            val estilo = MaterialTheme.typography.labelLarge
            if (elegido) IconoConTexto(Res.drawable.ico_realizada, c.onPrimary, 16.dp, 6.dp, estilo, texto) { m -> Text(texto, style = estilo, modifier = m) }
            else Text(texto, style = estilo)
        }
    }
}

/**
 * Cabecera de sección: título y, a la derecha, un dato breve. Si el título y el dato no caben juntos en una línea, el
 * dato va debajo, sin partir el título (D-213(2)). Con letra grande, los márgenes ceden (§4.1, D-212(2)).
 */
@Composable
fun CabeceraSeccion(titulo: String, dato: String? = null, subtitulo: String? = null, modifier: Modifier = Modifier) {
    val densidad = LocalDensity.current
    val e = espaciado(densidad.fontScale)
    val estiloTitulo = MaterialTheme.typography.titleMedium
    val estiloDato = MaterialTheme.typography.bodySmall
    val variante = MaterialTheme.colorScheme.onSurfaceVariant
    val medidor = rememberTextMeasurer()
    Column(modifier.fillMaxWidth().padding(top = e.cabeceraSeccionArriba, bottom = e.cabeceraSeccionAbajo)) {
        if (dato == null) {
            Text(titulo, style = estiloTitulo, modifier = Modifier.fillMaxWidth().semantics { heading() })
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val anchos = remember(titulo, dato, estiloTitulo, estiloDato, densidad) {
                    listOf(titulo to estiloTitulo, dato to estiloDato).map { (texto, estilo) ->
                        with(densidad) { medidor.measure(texto, estilo, maxLines = 1, softWrap = false).size.width.toDp().value }
                    }
                }
                if (cabenJuntos(anchos, SEPARACION_RECUENTO.value, maxWidth.value)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(titulo, style = estiloTitulo, modifier = Modifier.weight(1f).semantics { heading() })
                        Text(dato, style = estiloDato, color = variante)
                    }
                } else {
                    Column {
                        Text(titulo, style = estiloTitulo, modifier = Modifier.semantics { heading() })
                        Text(dato, style = estiloDato, color = variante)
                    }
                }
            }
        }
        subtitulo?.let { Text(it, style = estiloDato, color = variante) }
    }
}

/** Distintivo: icono y texto sobre un fondo suave (p. ej. «Atrasada»). */
@Composable
fun Distintivo(texto: String, icono: DrawableResource?, color: Color, fondo: Color) {
    Surface(color = fondo, shape = MaterialTheme.shapes.extraSmall) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            val estilo = MaterialTheme.typography.labelLarge
            if (icono != null) IconoConTexto(icono, color, 14.dp, 4.dp, estilo, texto) { m -> Text(texto, style = estilo, color = color, modifier = m) }
            else Text(texto, style = estilo, color = color)
        }
    }
}

/** Lista dentro de una tarjeta, con separadores suaves entre filas (como «El resto de tu día»). */
@Composable
fun <T> ListaEnTarjeta(elementos: List<T>, modifier: Modifier = Modifier, fila: @Composable (T) -> Unit) {
    Tarjeta(modifier) {
        Column {
            elementos.forEachIndexed { i, e ->
                if (i > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                fila(e)
            }
        }
    }
}

/**
 * Fila de lista: contenido a la izquierda y, si se puede abrir, un chevron a la derecha. Si tiene acción
 * ([alPulsar] no nulo), es pulsable y TalkBack la anuncia con el rol [rol], botón por defecto (D-232); sin acción
 * no es pulsable ni tiene rol. [etiquetaAccion], si se da, es el nombre de su acción (onClickLabel),
 * p. ej. «Abrir en el navegador».
 */
@Composable
fun FilaNavegable(
    alPulsar: (() -> Unit)?,
    rol: Role? = Role.Button,
    etiquetaAccion: String? = null,
    contenido: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (alPulsar != null) base.clickable(onClickLabel = etiquetaAccion, role = rol, onClick = alPulsar) else base).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp), content = contenido)
        if (alPulsar != null) Icono(Res.drawable.ico_chevron, MaterialTheme.colorScheme.onSurfaceVariant, 14.dp, Modifier.padding(start = 8.dp))
    }
}

/** Día de la semana como círculo que se marca; ocupa el ancho que le den, para que quepan los siete. */
@Composable
fun ChipDia(letra: String, elegido: Boolean, modifier: Modifier = Modifier, alPulsar: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = alPulsar,
        modifier = modifier.aspectRatio(1f),
        shape = CircleShape,
        color = if (elegido) c.primary else c.surfaceContainerLowest,
        contentColor = if (elegido) c.onPrimary else c.onSurface,
        border = if (elegido) null else BorderStroke(1.dp, c.outline),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Text(letra, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/**
 * Interruptor de un ajuste (D-182(1)): toda la fila se pulsa y TalkBack la anuncia con su texto, su [ayuda] (si la
 * hay) y su estado, como una unidad (UX-29).
 */
@Composable
internal fun Interruptor(
    texto: String,
    activo: Boolean,
    alCambiar: (Boolean) -> Unit,
    ayuda: String? = null,
    modifier: Modifier = Modifier,
) {
    if (ayuda != null) {
        // Toda la fila, ayuda incluida, es el interruptor: toggleable fusiona los textos y TalkBack la lee como una
        // unidad (UX-29). El relleno va dentro del área pulsable, que llega a 48 dp (UX-27).
        // Como en el wireframe (mas.excalidraw): la ayuda va debajo del texto y el interruptor, a la derecha del texto.
        Row(
            modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = activo, role = Role.Switch, onValueChange = alCambiar)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(texto)
                Text(ayuda, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = activo, onCheckedChange = null)
        }
        return
    }
    // Toda la fila es el interruptor, con su texto (UX-29).
    Row(
        modifier.fillMaxWidth().toggleable(value = activo, role = Role.Switch, onValueChange = alCambiar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(texto, Modifier.weight(1f))
        Switch(checked = activo, onCheckedChange = null)
    }
}

/** Factor de SV-3 (D-208(3)): el icono mide 1,25 veces su letra. */
internal const val FACTOR_ICONO_TEXTO: Float = 1.25f

/**
 * Tamaño en dp de un icono que acompaña a un texto (SV-3, D-212(3)). Con [escala] ≤ 1, [hoy]. Si no,
 * `máx(hoy; 1,25 × letraPrimeraLinea)`, redondeado al entero más cercano (x,5 hacia arriba).
 * [letraPrimeraLinea]: tamaño final del texto en dp (§2.0, con escala no lineal y SV-5).
 */
internal fun tamanoIcono(hoy: Float, letraPrimeraLinea: Float, escala: Float): Float =
    if (escala <= 1f) hoy else maxOf(hoy, floor(FACTOR_ICONO_TEXTO * letraPrimeraLinea + 0.5f))

/**
 * Tamaño en dp del icono que acompaña a un texto con la excepción de D-213(7) a SV-3. [sv3] es el tamaño de
 * [tamanoIcono] y [hoy], el de hoy. Si con [sv3], [hueco] y la palabra más larga del texto ([palabraMasLarga]) no caben
 * juntos en el ancho de la línea ([disponible]), es decir, si `sv3 + hueco + palabraMasLarga > disponible` (con la
 * tolerancia de [cabenJuntos]), devuelve [hoy]; si caben, [sv3]. Si tampoco con [hoy] cabe, también [hoy].
 * (14, 31, 8, 170, 205) → 14; (14, 31, 8, 160, 205) → 31.
 */
internal fun tamanoIconoSinPartir(hoy: Float, sv3: Float, hueco: Float, palabraMasLarga: Float, disponible: Float): Float =
    if (cabenJuntos(listOf(sv3, palabraMasLarga), hueco, disponible)) sv3 else hoy

/**
 * Ancho de la palabra más larga de [texto] ([palabras]: U+00A0 no separa), medida en una línea con [estilo], el mismo
 * del texto, también su `fontWeight` (D-213(7)). Con texto vacío, 0 dp.
 */
@Composable
internal fun anchoPalabraMasLarga(texto: String, estilo: TextStyle): Dp {
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    return remember(texto, estilo, densidad) {
        val mayor = palabras(texto).maxOfOrNull { palabra ->
            medidor.measure(palabra, estilo, maxLines = 1, softWrap = false, density = densidad).size.width
        } ?: 0
        with(densidad) { mayor.toDp() }
    }
}

/**
 * Interlínea final, en dp, del [estilo] con su letra final [letraFinal]. Si la interlínea está en em,
 * `letraFinal × em`. Si está en sp, `letraFinal × lineHeight / fontSize` (proporción del estilo, §2.0).
 */
internal fun interlineaFinal(letraFinal: Float, estilo: TextStyle): Float {
    val interlinea = estilo.lineHeight
    return when {
        interlinea.isEm -> letraFinal * interlinea.value
        interlinea.isSp && estilo.fontSize.isSp && estilo.fontSize.value > 0f -> letraFinal * interlinea.value / estilo.fontSize.value
        // Sin interlínea en el estilo (no ocurre en el tema): la letra, para no mover el icono.
        else -> letraFinal
    }
}

/**
 * Desplazamientos verticales (icono, texto), en dp, que centran el icono en la primera línea del texto (§5.1):
 * icono `máx(0; (interlinea − icono) / 2)`; texto `máx(0; (icono − interlinea) / 2)`.
 */
internal fun desplazamientosPrimeraLinea(interlinea: Float, icono: Float): Pair<Float, Float> =
    maxOf(0f, (interlinea - icono) / 2) to maxOf(0f, (icono - interlinea) / 2)

/**
 * Si caben juntos en una línea (D-213): `suma(anchos) + separacion × (n − 1) ≤ disponible`, con una tolerancia
 * de 1e-4 dp a favor de caber. Con lista vacía, true. (150, 90; 8; 248) → true. (240, 80; 8; 320) → false.
 */
internal fun cabenJuntos(anchos: List<Float>, separacion: Float, disponible: Float): Boolean {
    if (anchos.isEmpty()) return true
    return anchos.sum() + separacion * (anchos.size - 1) <= disponible + TOLERANCIA_ANCHO
}

/** Tolerancia de [cabenJuntos], en dp, a favor de caber (F012 «Lo que ocupa justo el ancho cabe»). */
private const val TOLERANCIA_ANCHO: Float = 1e-4f

/** Separación mínima entre el título de sección y su recuento (D-213(2)). */
internal val SEPARACION_RECUENTO: Dp = 8.dp

/** Espaciado que cede con letra grande (§4.1, D-211(5), D-212(2)). */
internal data class Espaciado(
    val cabeceraSeccionArriba: Dp,     // 20 → 12
    val cabeceraSeccionAbajo: Dp,      // 10 → 8
    val avisoSinResolverArriba: Dp,    // 16 → 12
    val avisoSinResolverVertical: Dp,  // 14 → 10
    val avisoSinResolverHueco: Dp,     // 12 → 8 (icono–texto y texto–›)
    val atencionVertical: Dp,          // 16 → 12
    val atencionEntreBloques: Dp,      // 14 → 10
)

/** Con [esLetraGrande] (escala ≥ 1,5), los valores cedidos de §4.1; si no, los de hoy. */
internal fun espaciado(escala: Float): Espaciado = if (esLetraGrande(escala)) ESPACIADO_LETRA_GRANDE else ESPACIADO_NORMAL

private val ESPACIADO_NORMAL = Espaciado(
    cabeceraSeccionArriba = 20.dp, cabeceraSeccionAbajo = 10.dp,
    avisoSinResolverArriba = 16.dp, avisoSinResolverVertical = 14.dp, avisoSinResolverHueco = 12.dp,
    atencionVertical = 16.dp, atencionEntreBloques = 14.dp,
)

private val ESPACIADO_LETRA_GRANDE = Espaciado(
    cabeceraSeccionArriba = 12.dp, cabeceraSeccionAbajo = 8.dp,
    avisoSinResolverArriba = 12.dp, avisoSinResolverVertical = 10.dp, avisoSinResolverHueco = 8.dp,
    atencionVertical = 12.dp, atencionEntreBloques = 10.dp,
)

/** [tamanoIcono] con la escala y el tamaño final de [estiloTexto] en la composición. */
@Composable
internal fun tamanoIcono(hoy: Dp, estiloTexto: TextStyle): Dp {
    val densidad = LocalDensity.current
    val letra = letraFinal(estiloTexto, densidad) ?: return hoy
    return tamanoIcono(hoy.value, letra, densidad.fontScale).dp
}

/** Tamaño final del texto de [estilo], en dp (§2.0), o null si el estilo no fija un tamaño en sp o em. */
private fun letraFinal(estilo: TextStyle, densidad: androidx.compose.ui.unit.Density): Float? =
    if (estilo.fontSize.isSp) with(densidad) { estilo.fontSize.toDp().value } else null

/** Tamaño de SV-3 del icono y su margen superior para quedar centrado en la primera línea de [estiloTexto]. */
@Composable
private fun iconoPrimeraLinea(hoy: Dp, estiloTexto: TextStyle, tamanoFinal: Dp? = null): Pair<Dp, Dp> {
    val medida = tamanoFinal ?: tamanoIcono(hoy, estiloTexto)
    val letra = letraFinal(estiloTexto, LocalDensity.current) ?: return medida to 0.dp
    val (arriba, _) = desplazamientosPrimeraLinea(interlineaFinal(letra, estiloTexto), medida.value)
    return medida to arriba.dp
}

/**
 * Icono que acompaña a un texto y el texto, en una fila alineada arriba: el icono (SV-3) va centrado en la primera
 * línea. Si el icono es más alto que esa línea, baja el texto ([desplazamientosPrimeraLinea]). [texto] recibe el
 * modificador con su desplazamiento. [hueco] va en dp y no crece (§4). El icono es decorativo (UX-29).
 * Si con el icono de SV-3 la palabra más larga de [textoMedido] no cabe en el ancho de la pieza, el icono conserva
 * [tamanoHoy] ([tamanoIconoSinPartir], D-213(7)).
 */
@Composable
internal fun IconoConTexto(
    icono: DrawableResource,
    color: Color,
    tamanoHoy: Dp,
    hueco: Dp,
    estilo: TextStyle,
    // Texto que acompaña, tal como se muestra, para medir su palabra más larga (D-213(7)).
    textoMedido: String = "",
    modifier: Modifier = Modifier,
    texto: @Composable RowScope.(Modifier) -> Unit,
) {
    val sv3 = tamanoIcono(tamanoHoy, estilo)
    val palabra = anchoPalabraMasLarga(textoMedido, estilo)
    val letra = letraFinal(estilo, LocalDensity.current)
    BoxWithConstraints(modifier) {
        // Con ancho infinito (fila desplazable), siempre cabe.
        val medida = tamanoIconoSinPartir(tamanoHoy.value, sv3.value, hueco.value, palabra.value, maxWidth.value).dp
        val (arriba, abajoTexto) = if (letra == null) 0f to 0f else desplazamientosPrimeraLinea(interlineaFinal(letra, estilo), medida.value)
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                painterResource(icono), contentDescription = null, tint = color,
                modifier = Modifier.padding(top = arriba.dp, end = hueco).size(medida),
            )
            texto(Modifier.padding(top = abajoTexto.dp))
        }
    }
}

/**
 * Colores de un campo de texto que queda sobre el fondo decorativo y no va en una tarjeta: relleno opaco del
 * color de superficie (D-183(3), D-196(10), D-214(3)). Dentro de una tarjeta o de un diálogo no se usa.
 */
@Composable
internal fun camposSobreFondo() = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    errorContainerColor = MaterialTheme.colorScheme.surface,
    disabledContainerColor = MaterialTheme.colorScheme.surface,
)

package es.botifam.ui.comun

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/*
 * Botones comunes y cuerpo de los diálogos (D-173): confirmar relleno, «Cancelar» con contorno; en los
 * definitivos, el botón de confirmar va relleno en color de error con el verbo concreto (UX-16).
 */

/** Botón de confirmar de un diálogo definitivo: relleno en color de error (D-173, UX-16). */
@Composable
internal fun BotonPeligro(texto: String, alPulsar: () -> Unit) {
    Button(
        onClick = alPulsar,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
    ) { Text(texto) }
}

/**
 * Color del borde de un botón con contorno activo (D-173, D-194, UX-26b): `outline`, o `error` si la acción es
 * destructiva. Los botones desactivados no lo usan: llevan el borde de desactivado de Material.
 */
internal fun colorBordeContorno(colores: ColorScheme, destructiva: Boolean): Color =
    if (destructiva) colores.error else colores.outline

/**
 * Botón con contorno de la app. Sustituye a `OutlinedButton`, que solo se usa aquí (D-173, D-194):
 * - activo: borde de 1 dp con [colorBordeContorno]; el texto, en `primary` o, si [destructiva], en `error`;
 * - desactivado: el borde y el texto de desactivado de Material (`ButtonDefaults.outlinedButtonBorder(enabled = false)`);
 * - [containerColor]: relleno opaco cuando el botón queda sobre el fondo decorativo (D-183(3)); por defecto,
 *   transparente. Se conserva también desactivado.
 * [onClick], [modifier], [enabled], [shape] y [content] pasan sin cambios al `OutlinedButton` de Material: la
 * medida, los altos mínimos, la semántica y el apilado de `FilaBotones` no cambian (UX-27, UX-32).
 */
@Composable
internal fun BotonContorno(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructiva: Boolean = false,
    shape: Shape = ButtonDefaults.outlinedShape,
    containerColor: Color = Color.Transparent,
    content: @Composable RowScope.() -> Unit,
) {
    val colores = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = if (destructiva) colores.error else colores.primary,
            disabledContainerColor = containerColor,
        ),
        border = if (enabled) BorderStroke(1.dp, colorBordeContorno(colores, destructiva)) else ButtonDefaults.outlinedButtonBorder(enabled = false),
        content = content,
    )
}

/**
 * Opciones de un diálogo de elección sin opción destacada (D-173, D-175): todas con contorno, el mismo
 * peso y a todo el ancho, una debajo de otra; la última suele ser «Cancelar».
 */
@Composable
internal fun OpcionesApiladas(vararg opciones: Pair<String, () -> Unit>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        opciones.forEach { (texto, accion) ->
            BotonContorno(onClick = accion, modifier = Modifier.fillMaxWidth()) { Text(texto) }
        }
    }
}

/** Cuerpo de un diálogo, desplazable para que quepa con la letra al 200 % (UX-28). */
@Composable
internal fun CuerpoDialogo(contenido: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = contenido)
}

/**
 * Color de contenedor de un botón con relleno o con tono deshabilitado (D-214(5)): el de Material (`onSurface` al 12 %)
 * compuesto sobre `surface`, opaco, para que sobre el fondo decorativo no deje ver los motivos y se vea igual que sin él.
 */
@Composable
internal fun contenedorDesactivadoOpaco(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surface)

/** Borde de un botón con tono (D-173, D-208(1)(2), UX-26b): `outline`, ≥ 3:1 frente a `surface` en los dos temas. */
internal fun colorBordeTono(colores: ColorScheme): Color = colores.outline

/**
 * Botón con tono (`FilledTonalButton`) y borde [colorBordeTono] (§6, nivel 3 y control de la alarma). [icono], si lo hay,
 * va delante del texto con [IconoBoton] («Silenciar», D-208(2)). [estilo] nulo: el de Material (`labelLarge`).
 * Con los valores por defecto, el botón con tono de Material con ese borde.
 */
@Composable
internal fun BotonTono(
    texto: String,
    alPulsar: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    shape: Shape = ButtonDefaults.filledTonalShape,
    icono: DrawableResource? = null,
    estilo: TextStyle? = null,
) {
    FilledTonalButton(
        onClick = alPulsar,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.filledTonalButtonColors(disabledContainerColor = contenedorDesactivadoOpaco()),
        border = BorderStroke(1.dp, colorBordeTono(MaterialTheme.colorScheme)),
    ) {
        if (icono != null) {
            // Icono y texto alineados arriba: el icono de SV-3 va centrado en la primera línea (§5.1).
            Row(verticalAlignment = Alignment.Top) {
                IconoBoton(icono, texto, estiloTexto = estilo ?: LocalTextStyle.current)
                if (estilo != null) Text(texto, style = estilo) else Text(texto)
            }
        } else {
            if (estilo != null) Text(texto, style = estilo) else Text(texto)
        }
    }
}

/**
 * Icono de un botón (SV-2, SV-9, D-209(7)): 16 dp con letra normal y, con letra mayor, el tamaño de SV-3 según
 * [estiloTexto] (D-212(3), que supera los 16 dp fijos de D-209(5)); 8 dp hasta el texto, teñido con el color de
 * contenido del botón, también desactivado. Decorativo para TalkBack (UX-29). Va alineado arriba, centrado en la
 * primera línea del texto: el icono y el texto van en una `Row(verticalAlignment = Alignment.Top)` interior.
 * - [detras] = false: icono del estado en que deja la toma; se pone antes del texto y el hueco queda a su derecha.
 * - [detras] = true: `ico_flecha` de un relleno que solo abre la hoja (§6.3); se pone después del texto y el hueco
 *   queda a su izquierda. El `Text` lleva `Modifier.weight(1f, fill = false)`, para que el icono se mida antes.
 * Si con el icono de SV-3 la palabra más larga de [texto] (la etiqueta) no cabe en el ancho del contenido del botón,
 * el icono mide 16 dp ([tamanoIconoSinPartir], D-213(7)).
 */
@Composable
internal fun RowScope.IconoBoton(
    icono: DrawableResource,
    // Etiqueta del botón, para medir su palabra más larga (D-213(7)).
    texto: String = "",
    detras: Boolean = false,
    estiloTexto: TextStyle = LocalTextStyle.current,
) {
    val sv3 = tamanoIcono(16.dp, estiloTexto).value
    val palabra = anchoPalabraMasLarga(texto, estiloTexto).value
    val densidad = LocalDensity.current
    val interlinea = if (estiloTexto.fontSize.isSp) interlineaFinal(with(densidad) { estiloTexto.fontSize.toDp().value }, estiloTexto) else null
    val tinta = LocalContentColor.current
    // El ancho del contenido del botón se lee al medir, sin BoxWithConstraints: FilaBotones pide la medida intrínseca de
    // los botones, que SubcomposeLayout no admite. La medida intrínseca es la de SV-3, como hasta ahora.
    val politica = remember(sv3, palabra, interlinea, detras) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val disponible = if (constraints.hasBoundedWidth) constraints.maxWidth.toDp().value else Float.POSITIVE_INFINITY
                val medida = tamanoIconoSinPartir(16f, sv3, 8f, palabra, disponible)
                val lado = medida.dp.roundToPx()
                val hueco = 8.dp.roundToPx()
                val y = arriba(medida).dp.roundToPx()
                val p = measurables.single().measure(Constraints.fixed(lado, lado))
                return layout(constraints.constrainWidth(lado + hueco), constraints.constrainHeight(y + lado)) {
                    p.placeRelative(if (detras) hueco else 0, y)
                }
            }

            // Margen superior que centra el icono de [medida] dp en la primera línea del texto.
            private fun arriba(medida: Float): Float = interlinea?.let { desplazamientosPrimeraLinea(it, medida).first } ?: 0f

            private fun IntrinsicMeasureScope.ancho(): Int = sv3.dp.roundToPx() + 8.dp.roundToPx()

            private fun IntrinsicMeasureScope.alto(): Int = arriba(sv3).dp.roundToPx() + sv3.dp.roundToPx()

            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = ancho()

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = ancho()

            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = alto()

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = alto()
        }
    }
    Layout(
        content = { Icon(painterResource(icono), contentDescription = null, tint = tinta) },
        modifier = Modifier.align(Alignment.Top),
        measurePolicy = politica,
    )
}

/**
 * Si los botones de una [FilaBotones] caben en fila (UX-32, D-180): cada [anchosMaximos] (ancho intrínseco máximo de un
 * botón entero, con su icono y su relleno) cabe en su parte, `(anchoDisponible - separacion * (n - 1)) / n`.
 * Con lista vacía, true.
 */
internal fun cabenEnFila(anchosMaximos: List<Int>, anchoDisponible: Int, separacion: Int): Boolean {
    val n = anchosMaximos.size
    if (n == 0) return true
    val parte = (anchoDisponible - separacion * (n - 1)) / n
    return anchosMaximos.all { it <= parte }
}

/**
 * Fila de botones del mismo ancho y al menos [altoMinimo] de alto (p. ej. «Cancelar | Realizada»). Si alguno
 * no cabe entero en una línea en su parte (su ancho intrínseco máximo, el de todo su texto sin saltos, supera
 * la parte que le toca), los botones se apilan a todo el ancho, cada uno en su fila, con el principal
 * ([indicePrincipal], por defecto el último) primero (UX-32, D-180). En la fila ningún botón pasa a dos
 * líneas; solo un botón apilado, ya a todo el ancho, puede pasar a varias líneas, cortando entre palabras.
 * Nunca se mezcla una fila parcial con otra apilada.
 */
@Composable
internal fun FilaBotones(
    modifier: Modifier = Modifier,
    indicePrincipal: Int = -1,
    altoMinimo: Dp = 48.dp,
    separacion: Dp = 10.dp,
    contenido: @Composable () -> Unit,
) {
    Layout(contenido, modifier.fillMaxWidth()) { medibles, c ->
        val sep = separacion.roundToPx()
        val alto = altoMinimo.roundToPx()
        val n = medibles.size
        if (n == 0) return@Layout layout(c.maxWidth, 0) {}
        val ancho = (c.maxWidth - sep * (n - 1)) / n
        val caben = cabenEnFila(medibles.map { it.maxIntrinsicWidth(Constraints.Infinity) }, c.maxWidth, sep)
        if (caben) {
            val h = maxOf(alto, medibles.maxOf { it.minIntrinsicHeight(ancho) })
            val colocables = medibles.map { it.measure(Constraints(minWidth = ancho, maxWidth = ancho, minHeight = h, maxHeight = h)) }
            layout(c.maxWidth, h) { colocables.forEachIndexed { i, p -> p.placeRelative(i * (ancho + sep), 0) } }
        } else {
            val principal = if (indicePrincipal in 0 until n) indicePrincipal else n - 1
            val orden = listOf(principal) + (0 until n).filter { it != principal }
            val colocables = orden.map { medibles[it].measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth, minHeight = alto)) }
            val total = colocables.sumOf { it.height } + sep * (n - 1)
            layout(c.maxWidth, total) {
                var y = 0
                colocables.forEach { p -> p.placeRelative(0, y); y += p.height + sep }
            }
        }
    }
}

/**
 * Pantalla con una acción de alta fija abajo (D-196(7), modificado por D-208(1)): el [contenido] ocupa el sitio que
 * queda y, debajo, un botón con tono y borde [colorBordeTono] (SV-1, §6.1) a todo el ancho con «+» y su [texto]
 * («Toma no pautada», «Nuevo tratamiento»…), al alcance del pulgar (UX-02). El botón no tapa el contenido: la lista
 * termina encima de él. Con letra grande, el texto pasa a varias líneas y el botón crece (UX-28). Con [texto] nulo no hay botón (Hoy en la pestaña Mañana).
 * Con [conMas] = false el botón no lleva «+», y con [habilitado] = false está deshabilitado («Limpiar» de P18, D-214(4)).
 * Con [alFinal] = true (Hoy con letra grande, D-211(3)), el botón no se fija abajo: [contenido] recibe un composable que
 * lo dibuja (mismo aspecto, a todo el ancho de la lista) para ponerlo al final de su lista. Con false, o si [texto] es
 * nulo, recibe null y todo sigue como hasta ahora.
 */
@Composable
internal fun ConBotonInferior(
    texto: String?,
    alPulsar: () -> Unit,
    modifier: Modifier = Modifier,
    alFinal: Boolean = false,
    conMas: Boolean = true,
    habilitado: Boolean = true,
    contenido: @Composable ColumnScope.(botonAlFinal: (@Composable () -> Unit)?) -> Unit,
) {
    // El mismo botón fijo abajo o al final del contenido; [margen] es su margen lateral.
    val boton: (@Composable (margen: Dp) -> Unit)? = texto?.let {
        { margen ->
            FilledTonalButton(
                onClick = alPulsar,
                enabled = habilitado,
                colors = ButtonDefaults.filledTonalButtonColors(disabledContainerColor = contenedorDesactivadoOpaco()),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, colorBordeTono(MaterialTheme.colorScheme)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = margen, vertical = 12.dp).heightIn(min = 56.dp),
            ) {
                // El «+» es decorativo: TalkBack lee solo el texto (UX-29).
                if (conMas) Text("+", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 10.dp).clearAndSetSemantics {})
                Text(texto, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    // Con alFinal (Hoy con letra grande, D-211(3)), el botón no se fija abajo: lo pone el contenido al final de su
    // lista, que ya lleva el margen lateral de 20 dp, así que el botón queda con el mismo ancho que fijo.
    val alFinalDelContenido = alFinal && boton != null
    Column(modifier) {
        Column(Modifier.weight(1f)) { contenido(if (alFinalDelContenido) ({ boton(0.dp) }) else null) }
        if (!alFinalDelContenido) boton?.invoke(20.dp)
    }
}

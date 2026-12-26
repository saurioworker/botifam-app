package es.botifam.ui.comun

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Tests de diseño interno de [conTope] y [conTopes] (SV-5, H3, D-212(4)). */
class TemaTest {
    private val tolerancia = 0.001f
    private val titleLarge = TextStyle(fontSize = 19.8.sp, lineHeight = 25.2.sp)

    @Test
    fun conElTopeLaInterlineaPasaAEm() {
        val estilo = titleLarge.conTope(Density(1f, 2f))
        assertTrue(estilo.lineHeight.isEm)
        assertEquals(25.2f / 19.8f, estilo.lineHeight.value, tolerancia)
    }

    @Test
    fun porDebajoDelTopeElEstiloNoCambia() {
        assertSame(titleLarge, titleLarge.conTope(Density(1f, 1.3f)))
        assertSame(titleLarge, titleLarge.conTope(Density(1f, 1.5f)))
    }

    @Test
    fun conTopesNoTocaLosEstilosSinTope() {
        val base = Typography()
        val densidad = Density(1f, 2f)
        val conTopes = base.conTopes(densidad)
        listOf(
            base.labelLarge to conTopes.labelLarge, base.labelMedium to conTopes.labelMedium, base.labelSmall to conTopes.labelSmall,
            base.bodyLarge to conTopes.bodyLarge, base.bodyMedium to conTopes.bodyMedium, base.bodySmall to conTopes.bodySmall,
            base.titleMedium to conTopes.titleMedium, base.titleSmall to conTopes.titleSmall,
        ).forEach { (antes, despues) -> assertEquals(antes, despues) }
        assertEquals(1.5f * base.headlineSmall.fontSize.value, with(densidad) { conTopes.headlineSmall.fontSize.toDp().value }, tolerancia)
    }
}

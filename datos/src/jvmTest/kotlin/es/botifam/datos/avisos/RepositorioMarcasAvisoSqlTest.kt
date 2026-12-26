package es.botifam.datos.avisos

import es.botifam.datos.baseDatosEnMemoria
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class RepositorioMarcasAvisoSqlTest {
    private val repo = RepositorioMarcasAvisoSql(baseDatosEnMemoria(), Dispatchers.Unconfined)

    @Test
    fun reemplazaElConjuntoDeMarcas() = runTest {
        repo.reemplazar(setOf("stock:a", "pronto:b"))
        assertEquals(setOf("stock:a", "pronto:b"), repo.todas())
        repo.reemplazar(setOf("pronto:b"))
        assertEquals(setOf("pronto:b"), repo.todas())
    }
}

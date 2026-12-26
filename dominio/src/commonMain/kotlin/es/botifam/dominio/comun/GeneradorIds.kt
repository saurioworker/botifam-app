package es.botifam.dominio.comun

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Los identificadores los genera el dominio antes de guardar (ADR-003). */
fun interface GeneradorIds {
    fun nuevo(): String
}

@OptIn(ExperimentalUuidApi::class)
object GeneradorUuid : GeneradorIds {
    override fun nuevo(): String = Uuid.random().toString()
}

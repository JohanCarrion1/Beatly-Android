package com.beatly.app.core.data.sync

enum class SyncAction { NONE, PUSH, PULL, DELETE_LOCAL, DELETE_CLOUD }

/**
 * Mezcla de tres vías entre lo que hay en el teléfono, lo que hay en la nube y lo que había la
 * última vez que se sincronizó (la "base"). Cada elemento tiene una huella (su contenido).
 *
 * - Solo en el teléfono: si estaba en la base, se borró en otro sitio → se borra aquí; si no, es nuevo → se sube.
 * - Solo en la nube: si estaba en la base, se borró aquí → se borra de la nube; si no, es nuevo → se baja.
 * - En los dos con huella distinta: gana el lado que cambió desde la base (si cambiaron ambos, el teléfono).
 *
 * Con la base vacía (primera vez) todo se une y no se pierde nada.
 */
object SyncPlanner {

    fun plan(
        local: Map<String, String>,
        cloud: Map<String, String>,
        base: Map<String, String>,
    ): Map<String, SyncAction> = (local.keys + cloud.keys).associateWith { key ->
        val l = local[key]
        val c = cloud[key]
        val b = base[key]
        when {
            l != null && c == null -> if (l == b) SyncAction.DELETE_LOCAL else SyncAction.PUSH
            l == null && c != null -> if (b != null) SyncAction.DELETE_CLOUD else SyncAction.PULL
            l != null && c != null -> when {
                l == c -> SyncAction.NONE
                l != b -> SyncAction.PUSH
                else -> SyncAction.PULL
            }
            else -> SyncAction.NONE
        }
    }

    /** La nueva base tras aplicar el plan; [failed] son los elementos que no se pudieron subir/bajar. */
    fun newBase(
        local: Map<String, String>,
        cloud: Map<String, String>,
        plan: Map<String, SyncAction>,
        failed: Set<String> = emptySet(),
        previous: Map<String, String> = emptyMap(),
    ): Map<String, String> = buildMap {
        plan.forEach { (key, action) ->
            if (key in failed) {
                previous[key]?.let { put(key, it) }
                return@forEach
            }
            when (action) {
                SyncAction.DELETE_LOCAL, SyncAction.DELETE_CLOUD -> Unit
                SyncAction.PULL -> cloud[key]?.let { put(key, it) }
                else -> (local[key] ?: cloud[key])?.let { put(key, it) }
            }
        }
    }
}

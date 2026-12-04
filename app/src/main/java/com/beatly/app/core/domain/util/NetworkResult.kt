package com.beatly.app.core.domain.util

import kotlinx.coroutines.CancellationException

/** A network failure may fall back; cancellation must stop the old request. */
suspend fun <T> networkResult(block: suspend () -> T): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

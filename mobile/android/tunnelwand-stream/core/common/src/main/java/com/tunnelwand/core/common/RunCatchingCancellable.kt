package com.tunnelwand.core.common

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching] for suspending work. A cancelled coroutine has to stay
 * cancelled, so [CancellationException] is rethrown rather than captured.
 */
inline fun <T> runCatchingCancellable(block: () -> T): kotlin.Result<T> =
    try {
        kotlin.Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        kotlin.Result.failure(e)
    }

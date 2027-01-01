package com.tunnelwand.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [launch] for work that can fail on disk or database: an exception reaches
 * [onError] instead of crashing the app. Cancellation is not a failure.
 */
fun CoroutineScope.launchCatching(
    onError: (Throwable) -> Unit,
    block: suspend CoroutineScope.() -> Unit,
): Job = launch { runCatchingCancellable { block() }.onFailure(onError) }

package org.koitharu.kotatsu.core.cache

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi

class SafeDeferred<T>(
    private val delegate: Deferred<Result<T>>,
) {

    suspend fun await(): T = delegate.await().getOrThrow()

    suspend fun awaitOrNull(): T? = delegate.await().getOrNull()

    /** The value if it is already there, without waiting for it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun completedOrNull(): T? = if (delegate.isCompleted && !delegate.isCancelled) {
        delegate.getCompleted().getOrNull()
    } else {
        null
    }

    fun cancel() {
        delegate.cancel()
    }
}

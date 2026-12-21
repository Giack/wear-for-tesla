package dev.giack.teslawear.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * Coalesces concurrent calls to an expensive read (such as a BLE status sync) so parallel
 * callers share one in-flight execution instead of issuing duplicate GATT round-trips.
 * A cancelled waiter does not cancel the shared execution for other callers, and failures
 * are returned to callers without cancelling [scope].
 */
class SingleFlight<T>(private val scope: CoroutineScope) {
    private val lock = Any()
    private var inFlight: Deferred<Result<T>>? = null

    suspend fun run(block: suspend () -> T): T {
        val deferred = synchronized(lock) {
            val existing = inFlight
            if (existing != null && existing.isActive) {
                existing
            } else {
                lateinit var created: Deferred<Result<T>>
                created = scope.async(start = CoroutineStart.LAZY) {
                    try {
                        Result.success(block())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Result.failure(t)
                    } finally {
                        synchronized(lock) {
                            if (inFlight === created) inFlight = null
                        }
                    }
                }
                inFlight = created
                created
            }
        }
        deferred.start()
        return deferred.await().getOrThrow()
    }
}

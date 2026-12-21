package dev.giack.teslawear.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class SingleFlightTest {
    @Test fun concurrentCallersShareOneExecution() = runTest {
        val gate = CompletableDeferred<Int>()
        val runs = AtomicInteger(0)
        val flight = SingleFlight<Int>(backgroundScope)

        val first = async { flight.run { runs.incrementAndGet(); gate.await() } }
        val second = async { flight.run { runs.incrementAndGet(); gate.await() } }
        runCurrent()
        assertEquals(1, runs.get())

        gate.complete(42)
        assertEquals(42, first.await())
        assertEquals(42, second.await())
        assertEquals(1, runs.get())
    }

    @Test fun subsequentCallAfterCompletionRunsAgain() = runTest {
        val runs = AtomicInteger(0)
        val flight = SingleFlight<Int>(backgroundScope)

        assertEquals(1, flight.run { runs.incrementAndGet() })
        assertEquals(2, flight.run { runs.incrementAndGet() })
        assertEquals(2, runs.get())
    }

    @Test fun failureClearsSlotSoNextCallRetries() = runTest {
        val runs = AtomicInteger(0)
        val flight = SingleFlight<String>(backgroundScope)

        assertFailsWith<IllegalStateException> {
            flight.run {
                if (runs.incrementAndGet() == 1) error("boom")
                "ok"
            }
        }
        assertEquals("ok", flight.run { runs.incrementAndGet(); "ok" })
        assertEquals(2, runs.get())
    }

    @Test fun cancellingOneWaiterDoesNotCancelTheOther() = runTest {
        val gate = CompletableDeferred<String>()
        val runs = AtomicInteger(0)
        val flight = SingleFlight<String>(backgroundScope)

        val first = async { flight.run { runs.incrementAndGet(); gate.await() } }
        val second = async { flight.run { runs.incrementAndGet(); gate.await() } }
        runCurrent()

        first.cancelAndJoin()
        gate.complete("done")

        assertEquals("done", second.await())
        assertEquals(1, runs.get())
    }
}

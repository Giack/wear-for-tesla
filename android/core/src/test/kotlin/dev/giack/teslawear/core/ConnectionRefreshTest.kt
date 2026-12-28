package dev.giack.teslawear.core

import dev.giack.teslawear.core.fleet.FleetResult
import dev.giack.teslawear.core.fleet.MemoryUsageStore
import dev.giack.teslawear.core.usage.UsageMeter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Connection status is recorded from reads that already happen. Those reads never wake the car. */
class ConnectionRefreshTest {
    private val now = 1_792_238_400_000L
    private val meter = UsageMeter(MemoryUsageStore(), nowMs = { now })

    private fun refresher(ble: FakeBle, cloud: FakeCloud?, store: MemorySnapshots) =
        StatusRefresher(ble, cloud, meter, store, nowMs = { now })

    @Test fun bleReadRecordsBluetoothWithoutWaking() = runTest {
        val ble = FakeBle(reachable = true, status = snap(batteryPct = 70, updatedAtMs = now, channel = Channel.BLE))
        val cloud = FakeCloud()
        val store = MemorySnapshots()
        val result = refresher(ble, cloud, store).refresh(RefreshTrigger.APP_OPEN)!!
        assertEquals(ConnectionStatus.BLUETOOTH, result.connection)
        assertEquals(ConnectionStatus.BLUETOOTH, result.connectionStatus())
        assertEquals(0, cloud.api.wakes)
        assertEquals(0, ble.bleWakes)
        assertEquals(0, cloud.api.dataCalls)
    }

    @Test fun fleetReadRecordsOnlineWithoutWaking() = runTest {
        val cloud = FakeCloud().apply { api.data = FleetResult.Ok(snap(batteryPct = 80, updatedAtMs = now)) }
        val result = refresher(FakeBle(), cloud, MemorySnapshots()).refresh(RefreshTrigger.APP_OPEN)!!
        assertEquals(ConnectionStatus.ONLINE, result.connection)
        assertEquals(0, cloud.api.wakes)
        assertEquals(1, cloud.api.dataCalls)
    }

    @Test fun asleepFleetAnswerRecordsAsleepWithoutWaking() = runTest {
        val store = MemorySnapshots(snap(batteryPct = 50, updatedAtMs = 1))
        val cloud = FakeCloud()
        val result = refresher(FakeBle(), cloud, store).refresh(RefreshTrigger.APP_OPEN)!!
        assertEquals(true, result.asleep)
        assertEquals(ConnectionStatus.ASLEEP, result.connection)
        assertEquals(0, cloud.api.wakes)
    }

    @Test fun unreachableFleetRecordsOfflineWithoutWaking() = runTest {
        val store = MemorySnapshots(snap(batteryPct = 50, updatedAtMs = 1, channel = Channel.CLOUD))
        val cloud = FakeCloud().apply { api.failWith = java.io.IOException("offline") }
        val result = refresher(FakeBle(), cloud, store).refresh(RefreshTrigger.APP_OPEN)!!
        assertEquals(50, result.batteryPct)
        assertEquals(ConnectionStatus.OFFLINE, result.connection)
        assertEquals(0, cloud.api.wakes)
        assertEquals(store.snapshot, result)
    }

    @Test fun bluetoothModeOutOfRangeRecordsOfflineWithoutCallingFleet() = runTest {
        val store = MemorySnapshots(snap(batteryPct = 50, updatedAtMs = 1, channel = Channel.BLE))
        val result = refresher(FakeBle(reachable = false), cloud = null, store).refresh(RefreshTrigger.APP_OPEN)!!
        assertEquals(ConnectionStatus.OFFLINE, result.connection)
        assertEquals(50, result.batteryPct)
    }

    @Test fun complicationSnapshotReadDoesNotRefreshOrWake() = runTest {
        val stored = snap(batteryPct = 70, updatedAtMs = 1, channel = Channel.BLE)
            .copy(connection = ConnectionStatus.BLUETOOTH)
        val store = MemorySnapshots(stored)
        val ble = FakeBle(reachable = true, canWakeOverBle = true, status = snap(batteryPct = 1, updatedAtMs = 9))
        val cloud = FakeCloud().apply {
            api.data = FleetResult.Ok(snap(batteryPct = 2, updatedAtMs = 9))
        }
        assertEquals(stored, readComplicationSnapshot(store))
        assertEquals(0, cloud.api.wakes)
        assertEquals(0, cloud.api.dataCalls)
        assertEquals(0, ble.bleWakes)
        assertEquals(0, ble.probes)
    }
}

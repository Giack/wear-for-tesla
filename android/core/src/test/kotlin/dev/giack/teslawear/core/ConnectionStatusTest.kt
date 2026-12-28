package dev.giack.teslawear.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConnectionStatusTest {
    @Test fun bluetoothWinsWhenTheLastReadWasOverBle() {
        val s = snap(updatedAtMs = 1, channel = Channel.BLE).copy(asleep = true, connection = ConnectionStatus.BLUETOOTH)
        assertEquals(ConnectionStatus.BLUETOOTH, s.connectionStatus())
    }

    @Test fun asleepIsShownWhenTheCarWasNotReachedOverBluetooth() {
        val s = snap(updatedAtMs = 1, channel = Channel.CLOUD).copy(asleep = true)
        assertEquals(ConnectionStatus.ASLEEP, s.connectionStatus())
    }

    @Test fun fleetOnlineIsOnlineNotWifiOrCellular() {
        val s = snap(updatedAtMs = 1, channel = Channel.CLOUD).copy(asleep = false, connection = ConnectionStatus.ONLINE)
        assertEquals(ConnectionStatus.ONLINE, s.connectionStatus())
        assertNull(fleetRadio(wifi = true, cellular = false))
        assertNull(fleetRadio(wifi = false, cellular = true))
        assertNull(fleetRadio(wifi = null, cellular = null))
    }

    @Test fun storedOfflineIsKept() {
        val s = snap(updatedAtMs = 1, channel = Channel.CLOUD).copy(connection = ConnectionStatus.OFFLINE)
        assertEquals(ConnectionStatus.OFFLINE, s.connectionStatus())
    }

    @Test fun aLegacyBleSnapshotWithoutTheFieldIsBluetooth() {
        assertEquals(ConnectionStatus.BLUETOOTH, snap(updatedAtMs = 1, channel = Channel.BLE).connectionStatus())
    }

    @Test fun aLegacyCloudSnapshotWithoutTheFieldIsOnlineUnlessAsleep() {
        assertEquals(ConnectionStatus.ONLINE, snap(updatedAtMs = 1, channel = Channel.CLOUD).connectionStatus())
        assertEquals(
            ConnectionStatus.ASLEEP,
            snap(updatedAtMs = 1, channel = Channel.CLOUD).copy(asleep = true).connectionStatus(),
        )
    }

    @Test fun fleetListStateMapsOnlyTheThreeTeslaStates() {
        assertEquals(ConnectionStatus.ONLINE, fleetListState("online"))
        assertEquals(ConnectionStatus.ASLEEP, fleetListState("asleep"))
        assertEquals(ConnectionStatus.OFFLINE, fleetListState("offline"))
        assertNull(fleetListState("wifi"))
        assertNull(fleetListState("cellular"))
        assertNull(fleetListState(null))
        assertNull(fleetListState(""))
    }

    @Test fun mergedConnectionFollowsTheNewerObservation() {
        val older = snap(updatedAtMs = 1, channel = Channel.CLOUD).copy(connection = ConnectionStatus.ONLINE)
        val ble = snap(updatedAtMs = 2, channel = Channel.BLE).copy(connection = ConnectionStatus.BLUETOOTH)
        assertEquals(ConnectionStatus.BLUETOOTH, older.mergedWith(ble).connection)
        val asleep = older.copy(asleep = true, checkedAtMs = 3, connection = ConnectionStatus.ASLEEP)
        assertEquals(ConnectionStatus.ASLEEP, older.mergedWith(asleep).connection)
    }
}

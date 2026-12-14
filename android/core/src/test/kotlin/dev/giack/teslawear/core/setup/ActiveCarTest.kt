package dev.giack.teslawear.core.setup

import dev.giack.teslawear.core.FakeBle
import dev.giack.teslawear.core.FakeCloud
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.fleet.FleetResult
import dev.giack.teslawear.core.fleet.FleetVehicle
import dev.giack.teslawear.core.fleet.VehicleApi
import dev.giack.teslawear.core.snap
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ActiveCarTest {
    private val rosso = "5YJS0000000000001"
    private val blu = "5YJS0000000000002"

    @Test fun commandsTargetOnlyTheActiveCarAndPairingStaysPerCar() = runTest {
        val setup = garage()
        setup.bleKeyPaired()
        val bleVins = mutableListOf<String>()
        val cloudVins = mutableListOf<String>()
        val commands = ActiveCarCommands(
            setup,
            bleFor = { vin -> bleVins += vin; FakeBle(reachable = false) },
            cloudFor = { vin ->
                cloudVins += vin
                FakeCloud(vin = vin).apply { api.states += FleetResult.Ok("online") }
            },
        )
        commands.router()!!.execute(VehicleCommand.Lock)
        assertEquals(listOf(rosso), bleVins)
        assertEquals(listOf(rosso), cloudVins)
        assertEquals(BleKeyStatus.PAIRED, setup.state.bleKey)

        setup.selectCar(blu)
        assertEquals(BleKeyStatus.NONE, setup.state.bleKey)
        assertEquals(BleKeyStatus.PAIRED, setup.state.cars.first { it.car.vin == rosso }.bleKey)
        bleVins.clear()
        cloudVins.clear()
        commands.router()!!.execute(VehicleCommand.Lock)
        assertEquals(listOf(blu), bleVins)
        assertEquals(listOf(blu), cloudVins)
    }

    @Test fun bluetoothModeDoesNotOpenAFleetLinkForTheOtherCar() = runTest {
        val setup = garage()
        setup.disableFleet()
        setup.bleKeyPaired()
        var cloudVin: String? = null
        val commands = ActiveCarCommands(
            setup,
            bleFor = { FakeBle(reachable = true) },
            cloudFor = { vin -> cloudVin = vin; FakeCloud(vin = vin) },
        )
        val outcome = commands.router()!!.execute(VehicleCommand.Lock)
        assertEquals(null, cloudVin)
        assertIs<RouteOutcome.Done>(outcome)
    }

    @Test fun switchingReadsTheCachedSnapshotAndDoesNotCallFleet() = runTest {
        val setup = garage()
        val cached = mapOf(
            rosso to snap(batteryPct = 11),
            blu to snap(batteryPct = 88),
        )
        val shown = selectActiveCar(setup, blu, cached::get, ThrowingApi)
        assertEquals(88, shown?.batteryPct)
        assertEquals(blu, setup.state.car?.vin)
        assertEquals(11, cached.getValue(rosso).batteryPct)
    }

    private fun garage(): Setup {
        val setup = Setup(MemorySetupStore())
        setup.enableFleet(rosso)
        setup.mergeFleetList(listOf(FleetVehicle(rosso, "Rosso"), FleetVehicle(blu, "Blu")))
        return setup
    }
}

/** Any Fleet call while switching is a failure: the switch is cache only. */
private object ThrowingApi : VehicleApi {
    override suspend fun vehicleState(vin: String): FleetResult<String> = error("vehicleState $vin")
    override suspend fun vehicleData(vin: String): FleetResult<Snapshot> = error("vehicleData $vin")
    override suspend fun wakeUp(vin: String): FleetResult<Unit> = error("wakeUp $vin")
    override suspend fun listVehicles(): FleetResult<List<FleetVehicle>> = error("listVehicles")
}

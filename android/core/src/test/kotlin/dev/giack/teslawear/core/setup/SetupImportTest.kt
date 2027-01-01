package dev.giack.teslawear.core.setup

import dev.giack.teslawear.core.fleet.FleetVehicle
import kotlin.test.Test
import kotlin.test.assertEquals

class SetupImportTest {
    private val store = MemorySetupStore()
    private val pairedVin = "5YJS0000000000001"
    private val otherVin = "5YJS0000000000002"

    @Test fun bluetoothSetupThenImportTurnsFleetOnAndKeepsThePairedCar() {
        val setup = Setup(store)
        setup.pickProfile(CarModel.MODEL_3, paint = "Pearl White", wheels = "Photon")
        setup.chooseCar(Car.fromVin(pairedVin))
        setup.bleKeyPaired()
        setup.mergeFleetList(listOf(FleetVehicle(pairedVin, "Daily")))

        setup.applyImportedFleet(vin = pairedVin, hasBleKey = false)

        val state = setup.state
        assertEquals(true, state.fleetEnabled)
        assertEquals(pairedVin, state.car?.vin)
        assertEquals(BleKeyStatus.PAIRED, state.bleKey)
        assertEquals(1, state.cars.size)
        assertEquals("Daily", state.activeName)
        assertEquals(CarProfile(CarModel.MODEL_3, "Pearl White", "Photon", ProfileSource.USER), state.profile)
        assertEquals(true, state.isConfigured)
    }

    @Test fun importWithADifferentVinAddsThatCarAndMakesItActive() {
        val setup = Setup(store)
        setup.pickProfile(CarModel.MODEL_Y, paint = "Ultra Red", wheels = "Helix 2")
        setup.chooseCar(Car.fromVin(pairedVin))
        setup.bleKeyPaired()

        setup.applyImportedFleet(vin = otherVin, hasBleKey = false)

        val state = setup.state
        assertEquals(true, state.fleetEnabled)
        assertEquals(otherVin, state.car?.vin)
        assertEquals(BleKeyStatus.NONE, state.bleKey)
        assertEquals(2, state.cars.size)
        val previous = state.cars.first { it.car.vin == pairedVin }
        assertEquals(BleKeyStatus.PAIRED, previous.bleKey)
        assertEquals(CarProfile(CarModel.MODEL_Y, "Ultra Red", "Helix 2", ProfileSource.USER), previous.profile)
        assertEquals(true, state.isConfigured)
    }

    @Test fun freshInstallStillAdoptsImportedSecrets() {
        val setup = Setup(store)
        setup.applyImportedFleet(vin = pairedVin, hasBleKey = true)

        val state = setup.state
        assertEquals(true, state.fleetEnabled)
        assertEquals(pairedVin, state.car?.vin)
        assertEquals(BleKeyStatus.PAIRED, state.bleKey)
        assertEquals(true, state.isConfigured)
    }

    @Test fun turningFleetOffStaysOffWhenAdoptRunsAgainOnRestart() {
        val setup = Setup(store)
        setup.chooseCar(Car.fromVin(pairedVin))
        setup.bleKeyPaired()
        setup.applyImportedFleet(vin = pairedVin, hasBleKey = false)
        setup.disableFleet()

        // AppGraph.provisioned() still calls adoptImportedSecrets on every restart.
        Setup(store).adoptImportedSecrets(vin = pairedVin, hasBleKey = false)

        val state = Setup(store).state
        assertEquals(false, state.fleetEnabled)
        assertEquals(pairedVin, state.car?.vin)
        assertEquals(BleKeyStatus.PAIRED, state.bleKey)
    }

    @Test fun importingAgainAfterFleetWasTurnedOffTurnsFleetBackOn() {
        val setup = Setup(store)
        setup.chooseCar(Car.fromVin(pairedVin))
        setup.bleKeyPaired()
        setup.applyImportedFleet(vin = pairedVin, hasBleKey = false)
        setup.disableFleet()

        setup.applyImportedFleet(vin = pairedVin, hasBleKey = false)

        assertEquals(true, setup.state.fleetEnabled)
        assertEquals(BleKeyStatus.PAIRED, setup.state.bleKey)
        assertEquals(pairedVin, setup.state.car?.vin)
    }
}

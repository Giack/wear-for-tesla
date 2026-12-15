package dev.giack.teslawear.core.setup

import dev.giack.teslawear.core.fleet.FleetVehicle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SetupMigrationTest {
    private val vin = "5YJS0000000000000"
    private val localName = Car.fromVin(vin).localName

    @Test fun singleCarPreferencesBecomeTheActiveCarWithoutLosingTheKey() {
        val migrated = migrateLegacySetup(
            LegacySetup(
                localName = localName,
                vin = vin,
                model = "MODEL_Y",
                paint = "Ultra Red",
                wheels = "Helix 2",
                profileSource = "USER",
                bleKey = "PAIRED",
                fleetEnabled = true,
            ),
        )
        assertEquals(vin, migrated.car?.vin)
        assertEquals(localName, migrated.activeLocalName)
        assertEquals(BleKeyStatus.PAIRED, migrated.bleKey)
        assertEquals(true, migrated.fleetEnabled)
        assertEquals(CarProfile(CarModel.MODEL_Y, "Ultra Red", "Helix 2", ProfileSource.USER), migrated.profile)
        assertEquals(true, migrated.isConfigured)
        assertEquals("", migrated.activeName)
    }

    @Test fun migratedCarStaysPairedWhenAnotherCarIsAdded() {
        val setup = Setup(MemorySetupStore(migrateLegacySetup(
            LegacySetup(localName, vin, model = null, paint = null, wheels = null, profileSource = null, bleKey = "PAIRED", fleetEnabled = true),
        )))
        val other = "5YJS0000000000002"
        setup.mergeFleetList(listOf(FleetVehicle(vin, "Rosso"), FleetVehicle(other, "Blu")))
        setup.selectCar(other)
        assertEquals(other, setup.state.car?.vin)
        assertEquals(BleKeyStatus.NONE, setup.state.bleKey)
        assertEquals(BleKeyStatus.PAIRED, setup.state.cars.first { it.car.vin == vin }.bleKey)
        assertEquals("Rosso", setup.state.cars.first { it.car.vin == vin }.displayName)
        setup.selectCar(vin)
        assertEquals(BleKeyStatus.PAIRED, setup.state.bleKey)
        assertEquals("Rosso", setup.state.activeName)
    }

    @Test fun unfinishedSetupKeepsTheProfileAndDoesNotInventACar() {
        val migrated = migrateLegacySetup(
            LegacySetup(null, null, "MODEL_3", "White", "STANDARD", "USER", "NONE", fleetEnabled = false),
        )
        assertNull(migrated.car)
        assertEquals(CarModel.MODEL_3, migrated.profile?.model)
        assertEquals(OnboardingStep.CAR, migrated.onboardingStep)
    }

    @Test fun garageRoundTripKeepsPairingAndTheActiveCar() {
        val state = migrateLegacySetup(
            LegacySetup(localName, vin, "MODEL_Y", "Ultra Red", "Helix 2", "FLEET", "PAIRED", fleetEnabled = true),
        )
        assertEquals(state, GarageCodec.decode(GarageCodec.encode(state)))
    }

    @Test fun legacySnapshotMovesToTheActiveCarAndASecondCarKeepsItsOwn() {
        val legacy = """{"battery":61}"""
        val moved = migrateLegacySnapshot(legacy, emptyMap(), vin)
        assertEquals(mapOf(vin to legacy), moved)
        val other = "5YJS0000000000002"
        val withBoth = moved + (other to """{"battery":12}""")
        assertEquals(withBoth, migrateLegacySnapshot(legacy, withBoth, vin))
        assertEquals(emptyMap(), migrateLegacySnapshot(legacy, emptyMap(), activeVin = null))
    }

    @Test fun perCarPrefsAreAdoptedOnlyWhenTheNewSlotIsEmpty() {
        val legacy = mapOf("vcsec" to "session-a")
        assertEquals(legacy, VehicleScope.adopt(legacy, emptyMap()))
        assertEquals(mapOf("vcsec" to "session-b"), VehicleScope.adopt(legacy, mapOf("vcsec" to "session-b")))
        assertEquals("sessions_ble_$vin", VehicleScope.sessionPrefs("ble", vin))
        assertEquals("sessions_ble", VehicleScope.legacySessionPrefs("ble"))
        assertEquals("vehicle_keys_$vin", VehicleScope.pinsPrefs(vin))
        assertEquals("address_$vin", VehicleScope.bleAddressKey(vin))
    }
}

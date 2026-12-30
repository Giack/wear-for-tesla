package dev.giack.teslawear.core.fleet

import com.tesla.generated.carserver.server.CarServer
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FleetApiClientTest {
    private val server = MockWebServer()
    private val meter = meterAt()
    private lateinit var client: FleetApiClient
    private val vin = "XP7YGCEK0SB000000"

    private val tokenStore = MemoryTokenStore(Tokens("access-1", "refresh-1", Long.MAX_VALUE))

    private fun tokenProvider() =
        TokenProvider(tokenStore, OAuthClient(OkHttpClient(), "id", "secret", server.url("/token")), nowMs = { 0 })

    @BeforeTest fun start() {
        server.start()
        val tokens = tokenProvider()
        client = FleetApiClient(listOf(server.url("/")), tokens, OkHttpClient(), meter, MemoryRegionStore(server.url("/")), nowMs = { 7 })
    }

    @AfterTest fun stop() = server.shutdown()

    @Test fun firstCallFindsTheUsersRegionAndRemembersIt() = runTest {
        val regional = server.url("/eu/")
        server.enqueue(MockResponse().setBody(
            """{"response":{"region":"eu","fleet_api_base_url":"${regional.toString().trimEnd('/')}"}}""",
        ))
        server.enqueue(MockResponse().setBody("""{"response":{"state":"online"}}"""))
        server.enqueue(MockResponse().setBody("""{"response":{"state":"asleep"}}"""))
        val store = MemoryRegionStore()
        val discovering = FleetApiClient(listOf(server.url("/")), tokenProvider(), OkHttpClient(), meter, store)

        assertEquals(FleetResult.Ok("online"), discovering.vehicleState(vin))
        assertEquals(FleetResult.Ok("asleep"), discovering.vehicleState(vin))

        assertEquals("/api/1/users/region", server.takeRequest().path)
        assertEquals("/eu/api/1/vehicles/$vin", server.takeRequest().path)
        assertEquals("/eu/api/1/vehicles/$vin", server.takeRequest().path)
        assertEquals("/eu", store.load()?.encodedPath)
    }

    @Test fun regionLookupSkipsServersWhereTheAppIsNotRegistered() = runTest {
        val notRegistered = MockWebServer().apply { start() }
        try {
            notRegistered.enqueue(MockResponse().setResponseCode(412).setBody("""{"error":"Account must be registered in the current region"}"""))
            server.enqueue(MockResponse().setBody(
                """{"response":{"region":"eu","fleet_api_base_url":"${server.url("/eu").toString().trimEnd('/')}"}}""",
            ))
            server.enqueue(MockResponse().setBody("""{"response":{"state":"online"}}"""))
            val store = MemoryRegionStore()
            val discovering = FleetApiClient(
                listOf(notRegistered.url("/"), server.url("/")), tokenProvider(), OkHttpClient(), meter, store,
            )

            assertEquals(FleetResult.Ok("online"), discovering.vehicleState(vin))
            assertEquals("/api/1/users/region", notRegistered.takeRequest().path)
            assertEquals("/eu", store.load()?.encodedPath)
        } finally {
            notRegistered.shutdown()
        }
    }

    @Test fun vehicleDataSendsBearerAndEndpoints() = runTest {
        server.enqueue(MockResponse().setBody(fixture("vehicle_data_online.json")))
        val result = client.vehicleData(vin)
        assertIs<FleetResult.Ok<*>>(result)
        val req = server.takeRequest()
        assertEquals("Bearer access-1", req.getHeader("Authorization"))
        assertEquals("/api/1/vehicles/$vin/vehicle_data?endpoints=charge_state%3Bclimate_state%3Bvehicle_state%3Bvehicle_config%3Bdrive_state", req.path)
        assertEquals(1, meter.counts().data)
    }

    @Test fun vehicleData408IsAsleep() = runTest {
        server.enqueue(MockResponse().setResponseCode(408).setBody("""{"error":"vehicle unavailable"}"""))
        assertEquals(FleetResult.Asleep, client.vehicleData(vin))
        assertEquals(1, meter.counts().data)
    }

    @Test fun vehicleStateReadsState() = runTest {
        server.enqueue(MockResponse().setBody("""{"response":{"vin":"$vin","state":"asleep"}}"""))
        assertEquals(FleetResult.Ok("asleep"), client.vehicleState(vin))
        assertEquals("/api/1/vehicles/$vin", server.takeRequest().path)
        assertEquals(1, meter.counts().data)
    }

    @Test fun vehicleState408IsAsleepAndCounted() = runTest {
        server.enqueue(MockResponse().setResponseCode(408).setBody("""{"error":"vehicle unavailable"}"""))
        assertEquals(FleetResult.Asleep, client.vehicleState(vin))
        assertEquals(1, meter.counts().data)
        assertEquals(0, meter.counts().commands)
        assertEquals(0, meter.counts().wakes)
    }

    @Test fun wakeUpCountsAsWake() = runTest {
        server.enqueue(MockResponse().setBody("""{"response":{"state":"online"}}"""))
        assertEquals(FleetResult.Ok(Unit), client.wakeUp(vin))
        assertEquals("POST", server.takeRequest().method)
        assertEquals(1, meter.counts().wakes)
    }

    @Test fun signedCommandSendsBase64Body() = runTest {
        val reply = byteArrayOf(9, 8, 7)
        server.enqueue(MockResponse().setBody("""{"response":"${Base64.getEncoder().encodeToString(reply)}"}"""))
        val result = client.signedCommand(vin, byteArrayOf(1, 2, 3))
        assertEquals(reply.toList(), (result as FleetResult.Ok).value.toList())
        val req = server.takeRequest()
        assertEquals("/api/1/vehicles/$vin/signed_command", req.path)
        assertTrue(req.body.readUtf8().contains(""""routable_message":"AQID""""))
        assertEquals(1, meter.counts().commands)
    }

    @Test fun serverErrorIsReported() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        assertEquals(500, (client.vehicleData(vin) as FleetResult.Error).code)
    }

    @Test fun unauthorizedForcesOneRefreshAndRetry() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"access_token":"access-2","refresh_token":"refresh-2","expires_in":3600}"""))
        server.enqueue(MockResponse().setBody("""{"response":{"state":"online"}}"""))
        assertEquals(FleetResult.Ok("online"), client.vehicleState(vin))
        server.takeRequest()
        assertEquals("/token", server.takeRequest().path)
        assertEquals("Bearer access-2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun secondUnauthorizedRequiresLoginAndClearsTokens() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"access_token":"access-2","refresh_token":"refresh-2","expires_in":3600}"""))
        server.enqueue(MockResponse().setResponseCode(401))
        kotlin.test.assertFailsWith<AuthRequiredException> { client.vehicleState(vin) }
        assertEquals(null, tokenStore.tokens)
    }

    @Test fun vehicleListDoesNotWakeAndKeepsEachName() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"response":[{"vin":"5YJS0000000000001","display_name":"Rosso","state":"asleep"},""" +
                """{"vin":"5YJS0000000000002","display_name":null,"state":"online"},""" +
                """{"vin":"short","display_name":"Skip"}],"count":3}""",
        ))
        assertEquals(
            FleetResult.Ok(listOf(FleetVehicle("5YJS0000000000001", "Rosso"), FleetVehicle("5YJS0000000000002", ""))),
            client.listVehicles(),
        )
        assertEquals("/api/1/vehicles", server.takeRequest().path)
    }

    @Test fun signedCommandPostsTheChargeLimitAction() = runTest {
        assertSignedPayload(VehicleCommand.SetChargeLimit(80).payload()) { action ->
            assertEquals(80, action.chargingSetLimitAction.percent)
            assertTrue(action.hasChargingSetLimitAction())
        }
    }

    @Test fun signedCommandPostsTheChargingCurrentAction() = runTest {
        assertSignedPayload(VehicleCommand.SetChargingAmps(16).payload()) { action ->
            assertEquals(16, action.setChargingAmpsAction.chargingAmps)
            assertTrue(action.hasSetChargingAmpsAction())
        }
    }

    @Test fun signedCommandPostsMaxDefrost() = runTest {
        assertSignedPayload(VehicleCommand.MaxDefrost(true).payload()) { action ->
            assertTrue(action.hasHvacSetPreconditioningMaxAction())
            assertEquals(true, action.hvacSetPreconditioningMaxAction.on)
        }
    }

    @Test fun signedCommandPostsSteeringWheelHeater() = runTest {
        assertSignedPayload(VehicleCommand.SteeringWheelHeater(true).payload()) { action ->
            assertTrue(action.hasHvacSteeringWheelHeaterAction())
            assertEquals(true, action.hvacSteeringWheelHeaterAction.powerOn)
        }
    }

    @Test fun signedCommandPostsSeatHeater() = runTest {
        assertSignedPayload(VehicleCommand.SetSeatHeater(left = true, level = 3).payload()) { action ->
            assertTrue(action.hasHvacSeatHeaterActions())
            val seat = action.hvacSeatHeaterActions.getHvacSeatHeaterAction(0)
            assertTrue(seat.hasSEATHEATERHIGH())
            assertTrue(seat.hasCARSEATFRONTLEFT())
        }
    }

    @Test fun signedCommandPostsAutoSeatClimate() = runTest {
        assertSignedPayload(VehicleCommand.SetAutoSeatClimate(left = false, on = true).payload()) { action ->
            assertTrue(action.hasAutoSeatClimateAction())
            assertEquals(true, action.autoSeatClimateAction.getCarseat(0).on)
            assertEquals(
                CarServer.AutoSeatClimateAction.AutoSeatPosition_E.AutoSeatPosition_FrontRight,
                action.autoSeatClimateAction.getCarseat(0).seatPosition,
            )
        }
    }

    @Test fun signedCommandPostsClimateKeeperCamp() = runTest {
        assertSignedPayload(VehicleCommand.SetClimateKeeper(ClimateKeeperMode.CAMP).payload()) { action ->
            assertTrue(action.hasHvacClimateKeeperAction())
            assertEquals(
                CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E.ClimateKeeperAction_Camp,
                action.hvacClimateKeeperAction.climateKeeperAction,
            )
        }
    }

    @Test fun signedCommandPostsSeatCooler() = runTest {
        assertSignedPayload(VehicleCommand.SetSeatCooler(left = false, level = 2).payload()) { action ->
            assertTrue(action.hasHvacSeatCoolerActions())
            val seat = action.hvacSeatCoolerActions.getHvacSeatCoolerAction(0)
            assertEquals(CarServer.HvacSeatCoolerActions.HvacSeatCoolerLevel_E.HvacSeatCoolerLevel_Med, seat.seatCoolerLevel)
            assertEquals(CarServer.HvacSeatCoolerActions.HvacSeatCoolerPosition_E.HvacSeatCoolerPosition_FrontRight, seat.seatPosition)
        }
    }

    @Test fun signedCommandPostsCabinOverheat() = runTest {
        assertSignedPayload(VehicleCommand.SetCabinOverheatProtection(CabinOverheatMode.FAN_ONLY).payload()) { action ->
            assertTrue(action.hasSetCabinOverheatProtectionAction())
            assertEquals(true, action.setCabinOverheatProtectionAction.on)
            assertEquals(true, action.setCabinOverheatProtectionAction.fanOnly)
        }
    }

    private suspend fun assertSignedPayload(payload: ByteArray, check: (CarServer.VehicleAction) -> Unit) {
        val reply = byteArrayOf(9)
        server.enqueue(MockResponse().setBody("""{"response":"${Base64.getEncoder().encodeToString(reply)}"}"""))
        val result = client.signedCommand(vin, payload)
        assertEquals(listOf(9.toByte()), (result as FleetResult.Ok).value.toList())
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/1/vehicles/$vin/signed_command", req.path)
        val encoded = Base64.getEncoder().encodeToString(payload)
        assertTrue(req.body.readUtf8().contains(""""routable_message":"$encoded""""))
        check(CarServer.Action.parseFrom(payload).vehicleAction)
        assertEquals(1, meter.counts().commands)
    }
}

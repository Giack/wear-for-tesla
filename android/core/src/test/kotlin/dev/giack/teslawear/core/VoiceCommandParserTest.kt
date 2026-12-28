package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceCommandParserTest {
    @Test fun englishLockUnlockAndClosures() {
        assertEquals(SpokenCommand.LOCK, VoiceCommandParser.parse("Lock"))
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("Unlock"))
        assertEquals(SpokenCommand.OPEN_FRUNK, VoiceCommandParser.parse("Open frunk"))
        assertEquals(SpokenCommand.OPEN_TRUNK, VoiceCommandParser.parse("Open trunk"))
    }

    @Test fun italianLockUnlockAndClosures() {
        assertEquals(SpokenCommand.LOCK, VoiceCommandParser.parse("Blocca"))
        assertEquals(SpokenCommand.LOCK, VoiceCommandParser.parse("Chiudi auto"))
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("Sblocca"))
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("Apri auto"))
        assertEquals(SpokenCommand.OPEN_FRUNK, VoiceCommandParser.parse("Apri frunk"))
        assertEquals(SpokenCommand.OPEN_FRUNK, VoiceCommandParser.parse("Cofano anteriore"))
        assertEquals(SpokenCommand.OPEN_TRUNK, VoiceCommandParser.parse("Apri bagagliaio"))
        assertEquals(SpokenCommand.OPEN_TRUNK, VoiceCommandParser.parse("Baule"))
    }

    @Test fun climateChargePortFlashAndHorn() {
        assertEquals(SpokenCommand.CLIMATE_ON, VoiceCommandParser.parse("Start climate"))
        assertEquals(SpokenCommand.CLIMATE_OFF, VoiceCommandParser.parse("Stop climate"))
        assertEquals(SpokenCommand.CLIMATE_ON, VoiceCommandParser.parse("Accendi clima"))
        assertEquals(SpokenCommand.CLIMATE_OFF, VoiceCommandParser.parse("Spegni clima"))
        assertEquals(SpokenCommand.CHARGE_PORT_OPEN, VoiceCommandParser.parse("Open charge port"))
        assertEquals(SpokenCommand.CHARGE_PORT_CLOSE, VoiceCommandParser.parse("Close charge port"))
        assertEquals(SpokenCommand.CHARGE_PORT_OPEN, VoiceCommandParser.parse("Apri sportello ricarica"))
        assertEquals(SpokenCommand.CHARGE_PORT_CLOSE, VoiceCommandParser.parse("Chiudi porta di ricarica"))
        assertEquals(SpokenCommand.FLASH, VoiceCommandParser.parse("Flash lights"))
        assertEquals(SpokenCommand.FLASH, VoiceCommandParser.parse("Lampeggia"))
        assertEquals(SpokenCommand.HONK, VoiceCommandParser.parse("Honk horn"))
        assertEquals(SpokenCommand.HONK, VoiceCommandParser.parse("Clacson"))
        assertEquals(SpokenCommand.HONK, VoiceCommandParser.parse("Suona"))
    }

    @Test fun maxDefrostWhenAsked() {
        assertEquals(SpokenCommand.DEFROST_ON, VoiceCommandParser.parse("Max defrost"))
        assertEquals(SpokenCommand.DEFROST_ON, VoiceCommandParser.parse("Sbrina"))
        assertEquals(SpokenCommand.DEFROST_OFF, VoiceCommandParser.parse("Stop defrost"))
        assertEquals(SpokenCommand.DEFROST_OFF, VoiceCommandParser.parse("Spegni sbrina"))
    }

    @Test fun caseAccentsPunctuationAndFillers() {
        assertEquals(SpokenCommand.LOCK, VoiceCommandParser.parse("PLEASE lock the car!!!"))
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("Can you unlock?"))
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("Per favore sblocca l'auto."))
        assertEquals(SpokenCommand.CLIMATE_ON, VoiceCommandParser.parse("Puoi accendere il clima"))
        assertEquals(SpokenCommand.OPEN_FRUNK, VoiceCommandParser.parse("Apri il frunk, grazie"))
        assertEquals(SpokenCommand.HONK, VoiceCommandParser.parse("Suona il clacson!"))
        assertEquals(SpokenCommand.CHARGE_PORT_OPEN, VoiceCommandParser.parse("Ápri sportello ricarica"))
    }

    @Test fun unlockDoesNotMatchLock() {
        assertEquals(SpokenCommand.UNLOCK, VoiceCommandParser.parse("unlock the car"))
        assertEquals(SpokenCommand.LOCK, VoiceCommandParser.parse("lock the car"))
    }

    @Test fun ambiguousOrBareVerbsAreRejected() {
        assertNull(VoiceCommandParser.parse("open"))
        assertNull(VoiceCommandParser.parse("apri"))
        assertNull(VoiceCommandParser.parse("chiudi"))
        assertNull(VoiceCommandParser.parse("lock unlock"))
        assertNull(VoiceCommandParser.parse("apri auto e apri frunk"))
    }

    @Test fun unrecognizedSpeechSendsNothing() {
        assertNull(VoiceCommandParser.parse(""))
        assertNull(VoiceCommandParser.parse("   "))
        assertNull(VoiceCommandParser.parse("what's the weather"))
        assertNull(VoiceCommandParser.parse("ciao come stai"))
        assertNull(VoiceCommandParser.parse("navigate home"))
    }

    @Test fun highImpactCommandsNeedConfirmation() {
        assertTrue(SpokenCommand.UNLOCK.requiresConfirmation)
        assertTrue(SpokenCommand.OPEN_FRUNK.requiresConfirmation)
        assertTrue(SpokenCommand.OPEN_TRUNK.requiresConfirmation)
        assertFalse(SpokenCommand.LOCK.requiresConfirmation)
        assertFalse(SpokenCommand.CLIMATE_ON.requiresConfirmation)
        assertFalse(SpokenCommand.CHARGE_PORT_OPEN.requiresConfirmation)
        assertFalse(SpokenCommand.FLASH.requiresConfirmation)
        assertFalse(SpokenCommand.HONK.requiresConfirmation)
        assertFalse(SpokenCommand.DEFROST_ON.requiresConfirmation)
    }

    @Test fun spokenCommandsMapToExplicitVehicleCommands() {
        assertEquals(VehicleCommand.Lock, SpokenCommand.LOCK.vehicleCommand)
        assertEquals(VehicleCommand.Unlock, SpokenCommand.UNLOCK.vehicleCommand)
        assertEquals(VehicleCommand.OpenFrunk, SpokenCommand.OPEN_FRUNK.vehicleCommand)
        assertEquals(VehicleCommand.OpenTrunk, SpokenCommand.OPEN_TRUNK.vehicleCommand)
        assertEquals(VehicleCommand.ClimateOn, SpokenCommand.CLIMATE_ON.vehicleCommand)
        assertEquals(VehicleCommand.ClimateOff, SpokenCommand.CLIMATE_OFF.vehicleCommand)
        assertEquals(VehicleCommand.ChargePortOpen, SpokenCommand.CHARGE_PORT_OPEN.vehicleCommand)
        assertEquals(VehicleCommand.ChargePortClose, SpokenCommand.CHARGE_PORT_CLOSE.vehicleCommand)
        assertEquals(VehicleCommand.FlashLights, SpokenCommand.FLASH.vehicleCommand)
        assertEquals(VehicleCommand.Honk, SpokenCommand.HONK.vehicleCommand)
        assertEquals(VehicleCommand.MaxDefrost(true), SpokenCommand.DEFROST_ON.vehicleCommand)
        assertEquals(VehicleCommand.MaxDefrost(false), SpokenCommand.DEFROST_OFF.vehicleCommand)
    }
}

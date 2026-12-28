package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class VoiceDispatchTest {
    @Test fun openingVoiceNeverWakesOrSends() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.open()
        assertEquals(VoiceUi.Listening, session.ui)
        assertTrue(rec.sent.isEmpty())
        assertEquals(0, rec.refreshes)
        assertEquals(0, rec.wakes)
    }

    @Test fun unrecognizedSpeechShowsExamplesWithoutSendingOrWaking() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.open()
        session.onSpeech("play some music")
        assertEquals(VoiceUi.Unrecognized, session.ui)
        assertTrue(rec.sent.isEmpty())
        assertEquals(0, rec.refreshes)
        assertEquals(0, rec.wakes)
    }

    @Test fun highImpactSpeechWaitsForConfirmation() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.open()
        session.onSpeech("unlock")
        assertEquals(VoiceUi.NeedsConfirm(SpokenCommand.UNLOCK), session.ui)
        assertTrue(rec.sent.isEmpty())
        session.confirm()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.sent)
        assertEquals(VoiceUi.Done(SpokenCommand.UNLOCK), session.ui)
    }

    @Test fun cancellingHighImpactSpeechSendsNothing() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.onSpeech("open frunk")
        session.cancelConfirm()
        assertEquals(VoiceUi.Cancelled, session.ui)
        assertTrue(rec.sent.isEmpty())
    }

    @Test fun safeSpeechExecutesDirectly() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.onSpeech("lock")
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Lock), rec.sent)
        assertEquals(VoiceUi.Done(SpokenCommand.LOCK), session.ui)
        session.onSpeech("flash lights")
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Lock, VehicleCommand.FlashLights), rec.sent)
    }

    @Test fun deepLinkHighImpactDoesNotSendUntilConfirm() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.openLink("wearfortesla://command/unlock")
        assertEquals(VoiceUi.NeedsConfirm(SpokenCommand.UNLOCK), session.ui)
        assertTrue(rec.sent.isEmpty())
        session.confirm()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.sent)
    }

    @Test fun deepLinkSafeCommandExecutes() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.openLink("wearfortesla://command/honk")
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Honk), rec.sent)
        assertEquals(VoiceUi.Done(SpokenCommand.HONK), session.ui)
    }

    @Test fun openingVoiceDeepLinkDoesNotWake() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.openLink("wearfortesla://voice")
        assertEquals(VoiceUi.Listening, session.ui)
        assertTrue(rec.sent.isEmpty())
        assertEquals(0, rec.wakes)
        assertEquals(0, rec.refreshes)
    }

    @Test fun unknownDeepLinkSendsNothing() = runTest {
        val rec = Recorder()
        val session = VoiceSession(rec::execute, rec::refresh)
        session.openLink("wearfortesla://command/self-destruct")
        assertEquals(VoiceUi.Unrecognized, session.ui)
        assertTrue(rec.sent.isEmpty())
    }

    private class Recorder {
        val sent = mutableListOf<VehicleCommand>()
        var refreshes = 0
        var wakes = 0
        suspend fun execute(command: VehicleCommand) { sent += command }
        suspend fun refresh() { refreshes++ }
    }
}

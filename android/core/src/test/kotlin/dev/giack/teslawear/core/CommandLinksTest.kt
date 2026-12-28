package dev.giack.teslawear.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommandLinksTest {
    @Test fun voiceAndCommandUris() {
        assertEquals(LinkTarget.Voice, CommandLinks.parse("wearfortesla://voice"))
        assertEquals(LinkTarget.Command(SpokenCommand.LOCK), CommandLinks.parse("wearfortesla://command/lock"))
        assertEquals(LinkTarget.Command(SpokenCommand.UNLOCK), CommandLinks.parse("wearfortesla://command/unlock"))
        assertEquals(LinkTarget.Command(SpokenCommand.OPEN_FRUNK), CommandLinks.parse("wearfortesla://command/frunk"))
        assertEquals(LinkTarget.Command(SpokenCommand.OPEN_TRUNK), CommandLinks.parse("wearfortesla://command/trunk"))
        assertEquals(LinkTarget.Command(SpokenCommand.CLIMATE_ON), CommandLinks.parse("wearfortesla://command/climate-on"))
        assertEquals(LinkTarget.Command(SpokenCommand.CLIMATE_OFF), CommandLinks.parse("wearfortesla://command/climate-off"))
        assertEquals(LinkTarget.Command(SpokenCommand.CHARGE_PORT_OPEN), CommandLinks.parse("wearfortesla://command/charge-port-open"))
        assertEquals(LinkTarget.Command(SpokenCommand.CHARGE_PORT_CLOSE), CommandLinks.parse("wearfortesla://command/charge-port-close"))
        assertEquals(LinkTarget.Command(SpokenCommand.FLASH), CommandLinks.parse("wearfortesla://command/flash"))
        assertEquals(LinkTarget.Command(SpokenCommand.HONK), CommandLinks.parse("wearfortesla://command/honk"))
        assertEquals(LinkTarget.Command(SpokenCommand.DEFROST_ON), CommandLinks.parse("wearfortesla://command/defrost"))
    }

    @Test fun unknownOrForeignUrisAreRejected() {
        assertNull(CommandLinks.parse("wearfortesla://command/unknown"))
        assertNull(CommandLinks.parse("https://example.com/command/lock"))
        assertNull(CommandLinks.parse("wearfortesla://"))
        assertNull(CommandLinks.parse(""))
    }

    @Test fun highImpactDeepLinksStillNeedConfirmation() {
        val unlock = CommandLinks.parse("wearfortesla://command/unlock") as LinkTarget.Command
        val frunk = CommandLinks.parse("wearfortesla://command/frunk") as LinkTarget.Command
        val trunk = CommandLinks.parse("wearfortesla://command/trunk") as LinkTarget.Command
        val lock = CommandLinks.parse("wearfortesla://command/lock") as LinkTarget.Command
        assertTrue(unlock.command.requiresConfirmation)
        assertTrue(frunk.command.requiresConfirmation)
        assertTrue(trunk.command.requiresConfirmation)
        assertTrue(!lock.command.requiresConfirmation)
    }

    @Test fun documentedUrisRoundTrip() {
        SpokenCommand.entries.forEach { command ->
            assertEquals(LinkTarget.Command(command), CommandLinks.parse(CommandLinks.uriFor(command)))
        }
        assertEquals(LinkTarget.Voice, CommandLinks.parse(CommandLinks.VOICE_URI))
    }
}

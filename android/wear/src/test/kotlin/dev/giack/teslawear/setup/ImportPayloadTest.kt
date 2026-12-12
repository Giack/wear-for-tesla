package dev.giack.teslawear.setup

import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportPayloadTest {
    private fun read(s: String) = ImportPayload.read(s.byteInputStream())

    @Test fun readsTheObjectSetupShWrites() {
        val json = read("""{"vin":"5YJ3E1EA7KF000000","client_id":"abc"}""")
        assertEquals("abc", json.getValue("client_id").jsonPrimitive.content)
    }

    @Test fun refusesAnEmptyStream() {
        assertThrows(IllegalArgumentException::class.java) { read("") }
    }

    @Test fun refusesSomethingThatIsNotAnObject() {
        assertThrows(IllegalArgumentException::class.java) { read("""["vin"]""") }
        assertThrows(IllegalArgumentException::class.java) { read("not json") }
    }

    /** The provider reads whatever adb streams in: a runaway pipe must not fill the watch's memory. */
    @Test fun refusesMoreThanTheLimit() {
        val big = """{"x":"${"a".repeat(ImportPayload.MAX_BYTES)}"}"""
        assertThrows(IllegalArgumentException::class.java) { read(big) }
    }

    @Test fun acceptsAPayloadJustUnderTheLimit() {
        val filler = "a".repeat(ImportPayload.MAX_BYTES - """{"x":""}""".length)
        assertEquals(filler, read("""{"x":"$filler"}""").getValue("x").jsonPrimitive.content)
    }

    /** setup.sh prints the status on the Mac: it must never echo the secret that failed to parse. */
    @Test fun failureStatusNamesTheErrorButNotItsMessage() {
        val status = ImportPayload.failed(IllegalArgumentException("client_secret=s3cr3t"))
        assertEquals("failed:IllegalArgumentException", status)
    }
}

package dev.giack.teslawear.complication

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import dev.giack.teslawear.R
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ComplicationServicesTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()

    private fun sampleSnapshot() = Snapshot(
        batteryPct = 78,
        locked = true,
        updatedAtMs = 1_000L,
        channel = Channel.BLE,
    )

    @Test fun singleCarBatteryShowsIconAndPercentWithoutTitle() {
        val ctx = context
        val ranged = renderBattery(ctx, ComplicationType.RANGED_VALUE, sampleSnapshot(), carName = "Rosso", multipleCars = false)
            as RangedValueComplicationData
        assertNull(ranged.title)
        assertNotNull(ranged.monochromaticImage)
        assertEquals("78%", ranged.text?.getTextAt(ctx.resources, Instant.EPOCH))
        assertTrue(ranged.contentDescription?.getTextAt(ctx.resources, Instant.EPOCH).toString().contains("Rosso"))

        val short = renderBattery(ctx, ComplicationType.SHORT_TEXT, sampleSnapshot(), carName = "Rosso", multipleCars = false)
            as ShortTextComplicationData
        assertNull(short.title)
        assertNotNull(short.monochromaticImage)
        assertEquals("78%", short.text.getTextAt(ctx.resources, Instant.EPOCH))
        assertTrue(short.contentDescription?.getTextAt(ctx.resources, Instant.EPOCH).toString().contains("Rosso"))

        val long = renderBattery(ctx, ComplicationType.LONG_TEXT, sampleSnapshot(), carName = "Rosso", multipleCars = false)
            as LongTextComplicationData
        assertNull(long.title)
        assertNotNull(long.monochromaticImage)
        assertEquals("78%", long.text.getTextAt(ctx.resources, Instant.EPOCH))
        assertTrue(long.contentDescription?.getTextAt(ctx.resources, Instant.EPOCH).toString().contains("Rosso"))
    }

    @Test fun multiCarNamedBatterySwapsCompactIconForTitleAndKeepsBothInLongSlot() {
        val ctx = context
        val ranged = renderBattery(ctx, ComplicationType.RANGED_VALUE, sampleSnapshot(), carName = "Rosso", multipleCars = true)
            as RangedValueComplicationData
        assertEquals("Rosso", ranged.title?.getTextAt(ctx.resources, Instant.EPOCH))
        assertNull(ranged.monochromaticImage)
        assertEquals("78%", ranged.text?.getTextAt(ctx.resources, Instant.EPOCH))

        val short = renderBattery(ctx, ComplicationType.SHORT_TEXT, sampleSnapshot(), carName = "Rosso", multipleCars = true)
            as ShortTextComplicationData
        assertEquals("Rosso", short.title?.getTextAt(ctx.resources, Instant.EPOCH))
        assertNull(short.monochromaticImage)
        assertEquals("78%", short.text.getTextAt(ctx.resources, Instant.EPOCH))

        val long = renderBattery(ctx, ComplicationType.LONG_TEXT, sampleSnapshot(), carName = "Rosso", multipleCars = true)
            as LongTextComplicationData
        assertEquals("Rosso", long.title?.getTextAt(ctx.resources, Instant.EPOCH))
        assertNotNull(long.monochromaticImage)
        assertEquals("78%", long.text.getTextAt(ctx.resources, Instant.EPOCH))
    }

    @Test fun multiCarBlankNameFallsBackToIconWithoutTitle() {
        val ctx = context
        val ranged = renderBattery(ctx, ComplicationType.RANGED_VALUE, sampleSnapshot(), carName = "  ", multipleCars = true)
            as RangedValueComplicationData
        assertNull(ranged.title)
        assertNotNull(ranged.monochromaticImage)

        val short = renderBattery(ctx, ComplicationType.SHORT_TEXT, sampleSnapshot(), carName = "  ", multipleCars = true)
            as ShortTextComplicationData
        assertNull(short.title)
        assertNotNull(short.monochromaticImage)
    }

    @Test fun statusShortTextNeverSetsTitleAndKeepsNameInDescription() {
        val ctx = context
        val data = renderStatus(
            ctx,
            ComplicationType.SHORT_TEXT,
            lockStatusContent(sampleSnapshot()),
            R.string.complication_lock_status_description,
            carName = "Rosso",
        ) as ShortTextComplicationData
        assertNull(data.title)
        assertNotNull(data.monochromaticImage)
        assertTrue(data.contentDescription?.getTextAt(ctx.resources, Instant.EPOCH).toString().contains("Rosso"))
    }
}

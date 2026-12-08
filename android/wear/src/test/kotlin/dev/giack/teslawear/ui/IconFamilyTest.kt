package dev.giack.teslawear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The command, status and brand glyphs are one family: a 24px line icon, one stroke weight,
 * round caps and joins. A filled or heavier glyph would read as a different set on the watch.
 */
class IconFamilyTest {
    private val module = File(".").absoluteFile.let { if (File(it, "src/main").exists()) it else File(it, "wear") }
    private val drawables = module.resolve("src/main/res/drawable")

    @Test fun everyIconUsesTheSameStroke() {
        val icons = drawables.listFiles { f -> f.extension == "xml" && f.name.startsWith("ic_") }!!.sortedBy { it.name }
        assertEquals(
            listOf(
                "ic_battery", "ic_brand", "ic_car", "ic_check", "ic_door", "ic_fan", "ic_frunk", "ic_horn",
                "ic_launcher_foreground", "ic_light", "ic_lock", "ic_plug", "ic_sentry", "ic_settings",
                "ic_timer", "ic_trunk", "ic_unknown", "ic_unlock", "ic_vent",
            ),
            icons.map { it.nameWithoutExtension },
        )
        icons.forEach { file ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val vector = doc.documentElement
            assertEquals(file.name, "24", vector.getAttribute("android:viewportWidth"))
            assertEquals(file.name, "24", vector.getAttribute("android:viewportHeight"))
            val paths = doc.getElementsByTagName("path")
            assertTrue(file.name, paths.length > 0)
            for (i in 0 until paths.length) {
                val path = paths.item(i) as org.w3c.dom.Element
                assertEquals(file.name, "1.6", path.getAttribute("android:strokeWidth"))
                assertEquals(file.name, "round", path.getAttribute("android:strokeLineCap"))
                assertEquals(file.name, "round", path.getAttribute("android:strokeLineJoin"))
                assertTrue("${file.name} is a line icon", path.getAttribute("android:fillColor").isEmpty())
                val ink = path.getAttribute("android:strokeColor")
                val expected = if (file.name == "ic_launcher_foreground.xml") "#E3483A" else "#F4F4F5"
                assertEquals(file.name, expected, ink)
            }
        }
    }
}

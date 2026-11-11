package net.cybercoretech.ghostdeck.tiles

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TileFormatTest {
    @Test fun uptimeFormatsDaysHoursMinutes() {
        assertEquals("1d 2h 3m", TileFormat.uptime(93_780_000))
        assertEquals("2h 3m", TileFormat.uptime(7_380_000))
        assertEquals("0m", TileFormat.uptime(10_000))
    }

    @Test fun bytesFormatBinaryUnits() {
        assertEquals("1.5 GB", TileFormat.bytes(1_610_612_736))
        assertEquals("512 B", TileFormat.bytes(512))
        assertEquals("2.0 MB", TileFormat.bytes(2L * 1024 * 1024))
    }

    @Test fun alarmFormatsRelative() {
        val now = 1_000_000_000L
        assertEquals("in 7h 5m", TileFormat.alarmRelative(now, now + (7 * 60 + 5) * 60_000L))
        assertEquals("in 12m", TileFormat.alarmRelative(now, now + 12 * 60_000L))
        assertEquals("in 1d 2h", TileFormat.alarmRelative(now, now + (26 * 60) * 60_000L))
        assertEquals("in <1m", TileFormat.alarmRelative(now, now + 20_000L))
    }

    @Test fun noTelemetryWordInAnyTileString() {
        val xml = File("src/main/res/values/strings_tiles.xml")
        assertEquals(true, xml.exists())
        assertFalse(xml.readText().contains("telemetry", ignoreCase = true))
        val outputs = listOf(
            TileFormat.uptime(93_780_000), TileFormat.bytes(1_610_612_736), TileFormat.alarmRelative(0, 60_000),
            TileFormat.percent(50),
        )
        outputs.forEach { assertFalse(it.contains("telemetry", ignoreCase = true)) }
    }
}

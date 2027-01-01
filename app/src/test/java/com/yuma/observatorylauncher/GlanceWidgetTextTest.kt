package com.yuma.observatorylauncher

import com.yuma.observatorylauncher.data.Appointment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlanceWidgetTextTest {
    @Test
    fun temperatureRoundsToWholeDegree() {
        assertEquals("17°", GlanceWidgetText.temperature(16.6))
        assertEquals("-2°", GlanceWidgetText.temperature(-2.4))
    }

    @Test
    fun rangeCarriesHighLowAndRain() {
        assertEquals("↑20° ↓14° 降水30%", GlanceWidgetText.range(20.2, 13.7, 30))
    }

    @Test
    fun staleBoundaryIsTwoHours() {
        val now = 10_000_000_000L
        assertFalse(GlanceWidgetText.isStale(now - GlanceWidgetText.STALE_MS, now))
        assertTrue(GlanceWidgetText.isStale(now - GlanceWidgetText.STALE_MS - 1, now))
    }

    @Test
    fun allDayLabelHasNoClock() {
        val now = 1_700_000_000_000L
        val a = Appointment("休み", now, now + 86_400_000L, allDay = true)
        assertTrue(GlanceWidgetText.eventLabel(a, now).endsWith("終日"))
        assertTrue(GlanceWidgetText.eventLabel(a, now).startsWith("本日"))
    }

    @Test
    fun stampMentionsStaleWeatherOnlyWhenStale() {
        assertEquals("更新 23:58", GlanceWidgetText.stamp("23:58", false, "12/8 20:00"))
        assertEquals("更新 23:58", GlanceWidgetText.stamp("23:58", true, null))
        assertEquals(
            "天気は古い値 12/8 20:00 ・更新 23:58",
            GlanceWidgetText.stamp("23:58", true, "12/8 20:00"),
        )
    }
}

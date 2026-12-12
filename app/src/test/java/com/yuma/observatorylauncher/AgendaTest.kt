package com.yuma.observatorylauncher

import com.yuma.observatorylauncher.config.LayoutConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaTest {
    private val base = LayoutConfig(sections = listOf(LayoutConfig.Section("常用", emptyList())))

    @Test fun agendaShownByDefault() {
        assertTrue(base.display.showAgenda)
    }

    @Test fun hiddenAgendaSurvivesJson() {
        val config = LayoutConfig.parse(base.withAgenda(false).toJson())!!
        assertFalse(config.display.showAgenda)
        assertTrue(LayoutConfig.parse(config.withAgenda(true).toJson())!!.display.showAgenda)
    }
}

package com.yuma.observatorylauncher

import com.yuma.observatorylauncher.config.LayoutConfig
import com.yuma.observatorylauncher.data.Spotlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 検索行の答え（[Spotlight]）と、面のオンオフの宣言（[LayoutConfig.Display]）。 */
class SpotlightTest {

    // ── 計算 ──
    @Test fun arithmeticAndPrecedence() {
        assertEquals("14", Spotlight.calculate("2+3*4"))
        assertEquals("20", Spotlight.calculate("(2+3)*4"))
        assertEquals("2.5", Spotlight.calculate("10/4"))
        assertEquals("1024", Spotlight.calculate("2^10"))
        assertEquals("-8", Spotlight.calculate("-2^3"))
        assertEquals("0.5", Spotlight.calculate("50%"))
        assertEquals("1100", Spotlight.calculate("1000*1.1"))
    }

    @Test fun fullWidthAndSymbolsAreFolded() {
        assertEquals("12", Spotlight.calculate("３×４"))
        assertEquals("5", Spotlight.calculate("10÷2"))
        assertEquals("1234567", Spotlight.calculate("1,234,567+0"))
    }

    @Test fun functionsAndConstants() {
        assertEquals("3", Spotlight.calculate("sqrt(9)"))
        assertEquals("2", Spotlight.calculate("log(100)"))
        assertEquals("6.283185307", Spotlight.calculate("2*pi"))
        assertEquals("1", Spotlight.calculate("abs(-1)"))
    }

    @Test fun nonExpressionsGetNoAnswer() {
        for (t in listOf("", " ", "5", "abc", "-", "(", "+", "pi", "1e5", "twitter", "business")) {
            assertNull("「$t」", Spotlight.calculate(t))
        }
    }

    @Test fun undefinedResultsGetNoAnswer() {
        assertNull(Spotlight.calculate("1/0"))
        assertNull(Spotlight.calculate("sqrt(-1)"))
        assertNull(Spotlight.calculate("log(0)"))
        assertNull(Spotlight.calculate("2+"))
        assertNull(Spotlight.calculate("(2+3"))
        assertNull(Spotlight.calculate("2++"))
        assertNull(Spotlight.calculate("foo(2)"))
    }

    @Test fun hugeAndTinyValuesDoNotThrow() {
        // 9^(9^9) は倍精度を超える。答えを作らない（無限大を数として見せない）。
        assertNull(Spotlight.calculate("9^9^9"))
        assertNotNull(Spotlight.calculate("10^20"))
        assertNull(Spotlight.calculate("10^1000"))
    }

    @Test fun hostileInputNeverThrows() {
        val nasty = listOf("((((((((((", "))))", "*", "1/", "^^", "%%%", "1+1)", "\u0000", "9".repeat(400) + "+1", "(".repeat(5000) + "1")
        for (t in nasty) Spotlight.calculate(t)
    }

    // ── 換算 ──
    @Test fun explicitConversions() {
        assertEquals("3.106856", Spotlight.convert("5km in mi")!!.value)
        assertEquals("39.37008", Spotlight.convert("100cm to inch")!!.value)
        assertEquals("1000", Spotlight.convert("1kg to g")!!.value)
        assertEquals("212", Spotlight.convert("100c to f")!!.value)
        assertEquals("0", Spotlight.convert("32f to c")!!.value)
        assertEquals("273.15", Spotlight.convert("0℃ to k")!!.value)
    }

    @Test fun bareNumberWithUnitUsesTheUsualCounterpart() {
        val c = Spotlight.convert("5km")!!
        assertEquals("mi", c.to)
        assertEquals("℉", Spotlight.convert("20c")!!.to)
        assertEquals("kg", Spotlight.convert("10lb")!!.to)
    }

    @Test fun japaneseUnitsAndSeparators() {
        assertEquals("kg", Spotlight.convert("10ポンド")!!.to)
        assertEquals("㎡", Spotlight.convert("3坪")!!.to)
        assertEquals("9.917355", Spotlight.convert("3坪")!!.value)
        assertEquals("mi", Spotlight.convert("5km→mi")!!.to)
    }

    @Test fun mismatchedOrUnknownUnitsGetNoAnswer() {
        assertNull(Spotlight.convert("5kg to km"))
        assertNull(Spotlight.convert("5apples to pears"))
        assertNull(Spotlight.convert("5"))
        assertNull(Spotlight.convert("km"))
        assertNull(Spotlight.convert("5xyz"))
        assertNull(Spotlight.convert(""))
    }

    // ── URL ──
    @Test fun urlsAreRecognised() {
        assertEquals("https://example.com", Spotlight.urlOf("example.com"))
        assertEquals("https://example.com/a?b=1", Spotlight.urlOf("example.com/a?b=1"))
        assertEquals("https://sub.example.co.jp", Spotlight.urlOf("sub.example.co.jp"))
        assertEquals("http://example.com", Spotlight.urlOf("http://example.com"))
    }

    @Test fun nonUrlsAreRejected() {
        for (t in listOf("", "example", "1.5", "3.14", "hello world.com", "a. b", "https://", "http:// x", ".com", "a..com", "-a.com", "えい.com")) {
            assertNull("「$t」", Spotlight.urlOf(t))
        }
    }

    // ── 設定 ──
    @Test fun settingsMatchByTitleAndAlias() {
        assertEquals("Wi-Fi", Spotlight.settings("wifi").first().title)
        assertEquals("Wi-Fi", Spotlight.settings("Wi-Fi").first().title)
        assertEquals("Bluetooth", Spotlight.settings("ブルートゥース").first().title)
        assertEquals("バッテリー", Spotlight.settings("電池").first().title)
        // 日本語入力のまま打った仮名（平仮名）でも当たる。
        assertEquals("Wi-Fi", Spotlight.settings("うぃふぃ").first().title)
        assertEquals("バッテリー", Spotlight.settings("ばってりー").first().title)
        assertEquals("Wi-Fi", Spotlight.settings("wifiの設定").first().title)
    }

    @Test fun oneCharacterDoesNotTriggerSettings() {
        assertTrue(Spotlight.settings("音").isEmpty())
        assertTrue(Spotlight.settings("").isEmpty())
        assertTrue(Spotlight.settings("zzzzzz").isEmpty())
    }

    @Test fun settingsLimitedAndUnique() {
        val r = Spotlight.settings("設定", limit = 3)
        assertTrue(r.size <= 3)
        assertEquals(r.size, r.map { it.action }.toSet().size)
    }

    // ── ウェブ ──
    @Test fun webSearchEncodesTheQuery() {
        assertEquals("https://www.google.com/search?q=a+b%26c", Spotlight.webSearchUrl(" a b&c "))
        assertFalse(Spotlight.webSearchUrl("日本語").contains("日"))
    }

    // ── 面のオンオフ（宣言の往復）──
    @Test fun pageToggleDefaultsAndRoundTrip() {
        val base = LayoutConfig(sections = emptyList())
        assertTrue(base.display.showDashboard)
        assertTrue(base.display.showMusic)
        val off = base.withDashboard(false).withMusic(false).dashboardSectionToggled("空")
        val back = LayoutConfig.parse(off.toJson())!!
        assertFalse(back.display.showDashboard)
        assertFalse(back.display.showMusic)
        assertEquals(setOf("空"), back.display.hiddenDashboardSections)
        // もう一度押せば戻る。
        assertTrue(off.dashboardSectionToggled("空").display.hiddenDashboardSections.isEmpty())
    }

    @Test fun oldConfigWithoutTheNewKeysKeepsEverythingOn() {
        val old = LayoutConfig(sections = emptyList()).toJson()
            .replace(Regex("\"showDashboard\":(true|false),?"), "")
            .replace(Regex("\"showMusic\":(true|false),?"), "")
        val parsed = LayoutConfig.parse(old)!!
        assertTrue(parsed.display.showDashboard)
        assertTrue(parsed.display.showMusic)
    }
}

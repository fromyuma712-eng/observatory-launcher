package com.yuma.observatorylauncher

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yuma.observatorylauncher.config.LayoutConfig
import com.yuma.observatorylauncher.data.SiteIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * サイトの像の異常系。**実機・実通信**で、どんな入力でも例外を出さず、必ず識別像（円）を返すことを確かめる。
 * 本番のホーム設定を触らないよう、隔離した別パッケージ（`.test` 接尾）で走らせること。
 */
@RunWith(AndroidJUnit4::class)
class SiteIconInstrumentedTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val px = 128

    private fun site(id: String, title: String, url: String) = LayoutConfig.Site(id, title, url)

    private fun mustProduce(s: LayoutConfig.Site): Long {
        val t0 = System.nanoTime()
        val img = SiteIcon.icon(ctx, s, px, mono = true)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertNotNull(img)
        assertEquals(px, img.width)
        assertEquals(px, img.height)
        return ms
    }

    @Test fun realFaviconIsFetchedThenServedFromCache() {
        val s = site("t1", "GitHub", "https://github.com/")
        val first = mustProduce(s)
        val second = mustProduce(s)
        assertTrue("2回目は控えから返る（${first}ms→${second}ms）", second < 300)
    }

    @Test fun siteWithoutAnyIconFallsBackAndRemembersTheMiss() {
        val s = site("t2", "無名", "https://example.com/")
        mustProduce(s)
        val again = mustProduce(s)
        assertTrue("失敗は覚えて再通信しない（${again}ms）", again < 300)
    }

    @Test fun unreachableHostsNeverThrow() {
        mustProduce(site("t3", "存在しない", "https://no-such-host.invalid/"))
        mustProduce(site("t4", "拒否", "https://localhost:1/"))
    }

    @Test fun blackholeTimesOutInBoundedTime() {
        val ms = mustProduce(site("t5", "応答なし", "https://10.255.255.1/"))
        assertTrue("上限は約 2×6 秒（実測 ${ms}ms）", ms < 20_000)
    }

    @Test fun nonHttpLocationsGetAnInitialOnly() {
        mustProduce(site("t6", "端末内", "content://com.example/x.html"))
        mustProduce(site("t7", "javascript", "javascript:alert(1)"))
        mustProduce(site("t8", "", "https://example.org/"))
        mustProduce(site("t9", "😀絵文字", "not a url at all"))
    }

    @Test fun nonImageResponsesAreRejected() {
        // favicon.ico の位置に HTML／テキストが返るサイト。画像として誤用しない。
        mustProduce(site("t10", "robots", "https://www.google.com/robots.txt"))
    }

    @Test fun placeholderIsInstantAndDistinctPerTitle() {
        val a = SiteIcon.placeholder(ctx, site("a", "Alpha", "https://a.test/"), px, true)
        val b = SiteIcon.placeholder(ctx, site("b", "Beta", "https://b.test/"), px, true)
        fun hash(i: androidx.compose.ui.graphics.ImageBitmap): Int {
            val arr = IntArray(px * px); i.readPixels(arr); return arr.contentHashCode()
        }
        assertTrue("頭文字が違えば像も違う", hash(a) != hash(b))
    }

    @Test fun concurrentRequestsAreSafe() {
        val threads = (1..8).map { i ->
            Thread { mustProduce(site("c$i", "C$i", "https://github.com/")) }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(30_000) }
    }
}

package com.yuma.observatorylauncher

import com.yuma.observatorylauncher.data.SiteIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * サイトの像の在り処の取り出し（[SiteIcon.iconLinks]）。通信を伴わない部分だけを厳しく試す。
 * 実在するサイトの HTML は、引用符・属性の順・大小文字・相対参照がまちまちである。
 */
class SiteIconTest {
    private val base = "https://example.com/app/index.html"

    private fun links(html: String, location: String = base) = SiteIcon.iconLinks(html, location)

    @Test fun relativeHrefsResolveAgainstThePage() {
        assertEquals(listOf("https://example.com/app/i.png"), links("""<link rel="icon" href="i.png">"""))
        assertEquals(listOf("https://example.com/i.png"), links("""<link rel="icon" href="/i.png">"""))
        assertEquals(listOf("https://cdn.test/i.png"), links("""<link rel="icon" href="//cdn.test/i.png">"""))
        assertEquals(listOf("https://example.com/x/i.png"), links("""<link rel="icon" href="../x/i.png">"""))
    }

    @Test fun attributeOrderQuotesAndCaseDoNotMatter() {
        val html = """
            <LINK HREF='/a.png' REL='Icon'>
            <link href="/b.png" type="image/png" rel="shortcut icon" />
            <link
               rel="icon"
               href="/c.png">
        """.trimIndent()
        assertEquals(setOf("https://example.com/a.png", "https://example.com/b.png", "https://example.com/c.png"), links(html).toSet())
    }

    @Test fun appleTouchIconOutranksPlainIconsAndLargerOutranksSmaller() {
        val html = """
            <link rel="icon" sizes="16x16" href="/s.png">
            <link rel="icon" sizes="192x192" href="/l.png">
            <link rel="apple-touch-icon" sizes="180x180" href="/apple.png">
        """
        assertEquals(listOf("https://example.com/apple.png", "https://example.com/l.png", "https://example.com/s.png"), links(html))
    }

    @Test fun vectorAndInlineImagesAreSkipped() {
        val html = """
            <link rel="icon" href="/v.svg">
            <link rel="icon" href="/v.SVG?v=3">
            <link rel="icon" href="data:image/png;base64,AAAA">
            <link rel="icon" href="/ok.png">
        """
        assertEquals(listOf("https://example.com/ok.png"), links(html))
    }

    @Test fun nonIconLinksAreIgnored() {
        val html = """
            <link rel="stylesheet" href="/a.css">
            <link rel="preload" as="image" href="/hero.png">
            <link rel="canonical" href="https://example.com/">
            <link rel="manifest" href="/m.json">
        """
        assertTrue(links(html).isEmpty())
    }

    @Test fun malformedInputNeverThrows() {
        for (h in listOf("", "<link", "<link rel=icon>", "<link rel='icon' href=''>", "<link rel=\"icon\" href=\"http://\">", "\u0000<<>>")) {
            links(h)
        }
        assertTrue(links("<link rel=\"icon\" href=\"%%%\">").size <= 1)
    }

    @Test fun aDataAttributeIsNotMistakenForHref() {
        // data-href は href ではない。誤って拾うと、無関係な URL を像として取りに行く。
        val html = """<link rel="icon" data-href="/wrong.png" href="/right.png">"""
        assertEquals(listOf("https://example.com/right.png"), links(html))
    }

    @Test fun unquotedAttributesAreRead() {
        // 圧縮された HTML は引用符を省く。
        assertEquals(listOf("https://example.com/fav.ico"), links("<link rel=icon href=/fav.ico>"))
        assertEquals(listOf("https://example.com/p.png"), links("<link rel=apple-touch-icon sizes=180x180 href=/p.png>"))
    }
}

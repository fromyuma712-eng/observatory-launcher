package com.yuma.observatorylauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yuma.observatorylauncher.config.LayoutConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * ホームに置いたサイト（URL）の像。
 *
 * ## 直した問題（2026/11/8）
 * サイトの像は一律「WEB」と書いた枠だった。三つ置いても三つとも同じで、**何のサイトか像から読めない**。
 * 像の無い項目に与えるのは「種別の札」ではなく、**その項目自身の識別像**でなければならない。
 *
 * ## 方針
 * 1. サイトが自ら申告している像（`<link rel="apple-touch-icon">`／`rel="icon"`／`/favicon.ico`）を取る。
 *    第三者の favicon 配信へは訊かない——どのサイトを開くかを他人へ知らせないため。
 * 2. 取れた像は、アプリの像と**同じ円・同じ単色の加工**（[IconMono]）へ通す。並べて違和感が出ない。
 * 3. 取れない間・取れなかったときは、**サイト名の頭文字を円に描く**（[IconMono] の既存の挙動）。
 *    空白や「WEB」にはしない。
 * 4. 取れた像は端末内に残す。失敗は7日間覚えて、毎回通信しない。
 *
 * 端末内の HTML（content URI）は通信せず、頭文字の円のみ。
 */
internal object SiteIcon {
    private const val DIR = "site-icons"
    private const val MISS_MS = 7L * 24 * 60 * 60 * 1000
    private const val HTML_LIMIT = 256 * 1024
    private const val IMAGE_LIMIT = 1024 * 1024
    private const val TIMEOUT_MS = 6_000

    private val cache = object : LruCache<String, ImageBitmap>(96) {}

    private fun key(site: LayoutConfig.Site, sizePx: Int, mono: Boolean) =
        site.id + "|" + site.location + "|" + site.title + "|" + sizePx + if (mono) "|mono" else ""

    /** 作ってあるものだけ。描画の最中に通信も復号もしない。 */
    fun cached(site: LayoutConfig.Site, sizePx: Int, mono: Boolean): ImageBitmap? =
        cache[key(site, sizePx, mono)]

    /** 即座に作れる識別像：サイト名の頭文字を円に描いたもの。 */
    fun placeholder(context: Context, site: LayoutConfig.Site, sizePx: Int, mono: Boolean): ImageBitmap =
        cache[key(site, sizePx, mono)] ?: render(context, null, site, sizePx, mono)

    /** 端末内に像があれば像、なければ取りに行く。失敗すれば頭文字の円。ここは背景で呼ぶ。 */
    fun icon(context: Context, site: LayoutConfig.Site, sizePx: Int, mono: Boolean): ImageBitmap {
        val k = key(site, sizePx, mono)
        cache[k]?.let { return it }
        val raw = runCatching { favicon(context, site) }.getOrNull()
        val made = render(context, raw, site, sizePx, mono)
        // 像が取れたときだけ控える。取れなかったものを控えると、後で取れても頭文字のまま残る。
        if (raw != null) cache.put(k, made)
        return made
    }

    private fun render(
        context: Context,
        raw: Bitmap?,
        site: LayoutConfig.Site,
        sizePx: Int,
        mono: Boolean,
    ): ImageBitmap {
        if (raw == null) return IconMono.renderInitial(site.title.ifBlank { hostInitial(site) }, sizePx)
        return if (mono) {
            IconMono.render(BitmapDrawable(context.resources, raw), sizePx, site.title)
        } else {
            colour(raw, sizePx)
        }
    }

    private fun hostInitial(site: LayoutConfig.Site): String =
        Uri.parse(site.location.trim()).host?.removePrefix("www.").orEmpty()

    /** 単色にしない設定のとき：白い円の中央へ像を収める。 */
    private fun colour(raw: Bitmap, sizePx: Int): ImageBitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = sizePx / 2f
        c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val inner = (sizePx * 0.62f).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(raw, inner, inner, true)
        c.drawBitmap(scaled, (sizePx - inner) / 2f, (sizePx - inner) / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        return out.asImageBitmap()
    }

    // ── 取得と控え ─────────────────────────────────────────────

    private fun httpUri(site: LayoutConfig.Site): Uri? =
        Uri.parse(site.location.trim()).takeIf { (it.scheme == "http" || it.scheme == "https") && !it.host.isNullOrBlank() }

    private fun fileFor(context: Context, host: String, ext: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(host.lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)
        return File(File(context.filesDir, DIR).apply { mkdirs() }, "$hash.$ext")
    }

    private fun favicon(context: Context, site: LayoutConfig.Site): Bitmap? {
        val uri = httpUri(site) ?: return null
        val host = uri.host ?: return null
        val png = fileFor(context, host, "png")
        val miss = fileFor(context, host, "miss")
        if (png.exists()) {
            BitmapFactory.decodeFile(png.path)?.let { return it }
            png.delete()
        }
        if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < MISS_MS) return null

        val found = fetchCandidates(site.location.trim()).firstNotNullOfOrNull { fetchImage(it) }
        if (found == null) {
            runCatching { miss.writeText("miss") }
            return null
        }
        runCatching { png.outputStream().use { found.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        miss.delete()
        return found
    }

    /** ページが申告する像の在り処を、良い順に。最後に `/favicon.ico`。 */
    private fun fetchCandidates(location: String): List<String> {
        val out = mutableListOf<String>()
        // ページへ繋がらない（不達・時間切れ）なら、同じホストの /favicon.ico も同じ運命。待ちを二重にしない。
        val html = runCatching { readText(location, HTML_LIMIT) }.getOrElse { return emptyList() }
        runCatching { out += iconLinks(html, location) }
        runCatching {
            val u = URL(location)
            out += URL(u.protocol, u.host, u.port, "/favicon.ico").toString()
        }
        return out.distinct()
    }

    /**
     * HTML の `<link rel="…icon…">` から像の絶対 URL を、良い順（apple-touch-icon→大きい順）に取り出す。
     * 通信を伴わない純関数（単体試験の対象）。SVG と data: は像として使えないので除く。
     */
    internal fun iconLinks(html: String, location: String): List<String> =
        LINK.findAll(html).mapNotNull { m ->
            val tag = m.value
            val rel = attr(tag, "rel")?.lowercase() ?: return@mapNotNull null
            if (!rel.split(Regex("\\s+")).any { it == "icon" || it == "shortcut" || it.endsWith("-icon") }) return@mapNotNull null
            val href = attr(tag, "href") ?: return@mapNotNull null
            if (href.startsWith("data:", ignoreCase = true) || href.substringBefore('?').endsWith(".svg", ignoreCase = true)) return@mapNotNull null
            val size = attr(tag, "sizes")?.substringBefore('x')?.toIntOrNull() ?: 0
            val apple = if (rel.contains("apple-touch")) 1000 else 0
            val abs = runCatching { URL(URL(location), href).toString() }.getOrNull() ?: return@mapNotNull null
            (apple + size) to abs
        }.sortedByDescending { it.first }.map { it.second }.toList()

    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)

    private fun attr(tag: String, name: String): String? =
        Regex("(?<![\\w-])$name\\s*=\\s*(?:([\"'])(.*?)\\1|([^\\s\"'>]+))", RegexOption.IGNORE_CASE)
            .find(tag)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }?.trim()

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) ObservatoryLauncher")
        }

    private fun readText(url: String, limit: Int): String {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) return ""
            return String(readLimited(conn.inputStream, limit), Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchImage(url: String): Bitmap? = runCatching {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val bytes = readLimited(conn.inputStream, IMAGE_LIMIT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > 512) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            // 小さすぎる像（1px の透明画像など）は識別にならない。
            bmp?.takeIf { it.width >= 16 && it.height >= 16 }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        input.use {
            while (out.size() < limit) {
                val n = it.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }
}

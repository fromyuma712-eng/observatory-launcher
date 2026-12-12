package com.yuma.observatorylauncher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 単色の像。**地より少し明るい円に、アプリの印（ロゴ）を紙色で描く。**
 *
 * > 「アプリアイコンの色が変えれるならデザインを統一させて、かつそのアプリが何かもわかるように」
 * > （本人・2026-09-25）
 *
 * 見分けの手掛かりは**色ではなく形**に預ける。色を揃えても、ロゴの形は残る。
 *
 * ## 印の取り出し方（二通り）
 *
 * 1. **アプリが単色版を持っていれば、それを使う**（Android 13 のテーマアイコン）。
 *    アプリ自身が「単色ならこの形」と描いたものなので、最もきれいに出る。
 * 2. 持っていなければ**像から抜き出す**。像の縁の色を「地の色」とみなし、
 *    地の色から離れている画素ほど濃く残す——白地に赤いロゴでも、赤地に白いロゴでも、
 *    ロゴの側が残る。抜き出した面が広すぎる（写真のような像）ときは、明るさで代える。
 *
 * ## 取り出した後の三つの手直し（2026-10-10）
 *
 * > 「アイコンのデザインを変更してもらいましたがデザインがおかしくなっているものがあります
 * >  （Google ドライブ、KFC、Outlook）」（本人）
 *
 * 端末の像 151 件を書き出して Mac で並べ、崩れ方を三つに分けた。
 *
 * - **印が二色でできている**（KFC：赤地に白い桶と黒いカーネル）——白と黒の両方が「地から遠い」ので
 *   一つの塊になり、顔が消えた。→ [twoTone]：印の主な色だけを残し、明るさの大きく違う色は抜く。
 *   カーネルは白い顔に黒い線の抜きとして残る。
 * - **単色版が塊**（Outlook：封筒の形を塗っただけ）——輪郭しか残らない。→ [carve]：
 *   元の像の色の境目を細い溝として刻む。折り目が戻る。滑らかな階調（Gemini）では刻まない。
 * - **大きさが揃わない**（ドライブの単色版は極端に小さい／四角い絵は端が円で切れる）。→ [fit]：
 *   小さすぎれば寄せて拡げ、円からはみ出すなら縮めて収める。
 */
internal object IconMono {
    /** 印の色（紙）。 */
    private const val INK = 0xFFE7E4DE.toInt()

    /** 円の色（地に紙を 9% 重ねた色）。地から浮くが、印より前に出ない。 */
    private val PLATE = blend(0xFF22303C.toInt(), INK, 0.09f)

    /** @param label アプリの名。印が抜き出せないとき、頭文字を描くのに使う。 */
    fun render(drawable: Drawable, sizePx: Int, label: String = ""): ImageBitmap {
        val n = sizePx
        val source = pixelsOf(drawable, n)
        val glyph = glyphOf(drawable, source, n)?.let { bitmapOf(it, n) } ?: initial(label, n)
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = n / 2f
        canvas.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLATE })
        canvas.drawBitmap(
            glyph,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(INK, PorterDuff.Mode.SRC_IN)
            },
        )
        glyph.recycle()
        return out.asImageBitmap()
    }

    /**
     * 像を持たない項目（サイト）の識別像：円に**名の頭文字**だけを描く。
     * 空の絵を [render] へ通すと、印が「空」として抜き出され頭文字へ落ちずに空の円になった。
     */
    fun renderInitial(label: String, sizePx: Int): ImageBitmap {
        val n = sizePx
        val glyph = initial(label, n)
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = n / 2f
        canvas.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLATE })
        canvas.drawBitmap(
            glyph, 0f, 0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(INK, PorterDuff.Mode.SRC_IN)
            },
        )
        glyph.recycle()
        return out.asImageBitmap()
    }

    /** 印の濃さ（0〜1）。取り出せなければ null（頭文字に任せる）。 */
    private fun glyphOf(drawable: Drawable, px: IntArray, n: Int): FloatArray? {
        var twoToned = false
        val raw = monochromeLayer(drawable, n)?.let { mono -> sharpened(drawable, mono, n) } ?: extracted(px, n)?.let { a ->
            twoTone(a, px)?.also { twoToned = true } ?: a
        } ?: return null
        val shaped = if (!twoToned && complexity(raw, n) < BLOB) carve(raw, px, n) else raw
        return fit(shaped, n)
    }

    private fun pixelsOf(drawable: Drawable, n: Int): IntArray {
        val src = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, n, n)
        drawable.draw(Canvas(src))
        val px = IntArray(n * n)
        src.getPixels(px, 0, n, 0, 0, n, n)
        src.recycle()
        return px
    }

    /**
     * 単色版が小さすぎるとき（ドライブ）、[fit] で画素を拡げるとぼやける。
     * 単色版は線画（ベクター）なので、**拡げた大きさで描き直す**。
     */
    private fun sharpened(drawable: Drawable, mono: FloatArray, n: Int): FloatArray {
        var x0 = n; var y0 = n; var x1 = -1; var y1 = -1
        for (y in 0 until n) for (x in 0 until n) {
            if (mono[y * n + x] <= 0.3f) continue
            x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
        }
        if (x1 < 0) return mono
        val side = maxOf(x1 - x0 + 1, y1 - y0 + 1).toFloat()
        if (side >= 0.40f * n) return mono
        val scale = 0.50f * n / side
        val cx = (x0 + x1 + 1) / 2f
        val cy = (y0 + y1 + 1) / 2f
        return monochromeLayer(drawable, n, scale, cx, cy) ?: mono
    }

    /**
     * アプリ自身の単色版。適応型の層は 108dp 描いて中の 72dp を見せる作りなので、1.5 倍に敷く。
     * [scale] を与えると、([cx],[cy]) を円の中心へ寄せて拡げて描く（[sharpened]）。
     */
    private fun monochromeLayer(drawable: Drawable, n: Int, scale: Float = 1f, cx: Float = n / 2f, cy: Float = n / 2f): FloatArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val mono = (drawable as? AdaptiveIconDrawable)?.monochrome ?: return null
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val extra = n / 4
        mono.setBounds(-extra, -extra, n + extra, n + extra)
        val canvas = Canvas(bmp)
        if (scale != 1f) {
            canvas.translate(n / 2f, n / 2f)
            canvas.scale(scale, scale)
            canvas.translate(-cx, -cy)
        }
        mono.draw(canvas)
        val px = IntArray(n * n)
        bmp.getPixels(px, 0, n, 0, 0, n, n)
        bmp.recycle()
        // ⚠️ アプリの単色版が**絵をそのまま入れただけ**のことがある（Technics Audio Connect）。
        // 紙色で塗ると四角ごと塗りつぶされるので、円の半分を超えて塗られていたら使わず、抜き出しに回す。
        val c = n / 2f
        var inside = 0
        var painted = 0
        for (y in 0 until n) for (x in 0 until n) {
            if (hypot(x + 0.5f - c, y + 0.5f - c) > c * 0.9f) continue
            inside++
            if (Color.alpha(px[y * n + x]) > 128) painted++
        }
        if (inside > 0 && painted > inside * 0.55f) return null
        return FloatArray(n * n) { Color.alpha(px[it]) / 255f }
    }

    /** 像から印を抜き出す。返すのは濃さだけ（色は描くときに紙へ揃える）。 */
    private fun extracted(px: IntArray, n: Int): FloatArray? {
        val c = n / 2f
        // 地の色：縁の近く（半径の 80〜88%）の輪の色の中央値。
        //
        // ⚠️ 縁が透けている像（四角い絵を小さく置いた古い形式）では輪が空になり、
        // 四角ごと印として残った（Technics・2026-09-25 実機）。そのときは
        // **中の不透明な画素で最も多い色**を地とみなす——地は最も広い色だからである。
        val ring = ArrayList<Int>()
        var ringAll = 0
        for (y in 0 until n) for (x in 0 until n) {
            val d = hypot(x + 0.5f - c, y + 0.5f - c) / c
            if (d in 0.80f..0.88f) {
                ringAll++
                if (Color.alpha(px[y * n + x]) > 200) ring += px[y * n + x]
            }
        }
        val ground = if (ring.size > ringAll / 2) median(ring) else commonest(px, IntArray(px.size) { it })

        // 像の縁そのもの（適応型の円の滲み）は印ではない。以前は半径の 90% より外を一律に捨てていたが、
        // それだと四角い絵の隅の字（カラオケ店の JOYSOUND、Rocket Now の「送料無料」）が欠けた。
        // **不透明な面を縁から少し削った内側**だけを見る——隅の字は残り、後で [fit] が円に収める。
        val solid = FloatArray(px.size) { if (Color.alpha(px[it]) > 128) 1f else 0f }
        val core = erode(solid, n, (n / 48).coerceAtLeast(1))
        val opaque = solid.count { it > 0f }

        // 地から離れた画素を印とみなす。**薄い印（白地に淡い灰の字など）**は最初の閾値では拾えないので、
        // 三倍ほど敏感な閾値でもう一度だけ試す。
        fun attempt(e0: Float, e1: Float): Pair<FloatArray, Int> {
            var covered = 0
            val alpha = FloatArray(px.size) { i ->
                val p = px[i]
                val a = Color.alpha(p) / 255f * core[i]
                val v = if (ground == null) a else a * smooth(e0, e1, distance(p, ground))
                if (v > 0.5f) covered++
                v
            }
            return alpha to covered
        }
        var (alpha, covered) = attempt(0.10f, 0.30f)
        if (covered < opaque * 0.02f) {
            val second = attempt(0.03f, 0.10f)
            alpha = second.first
            covered = second.second
        }
        // ⚠️ それでも拾えないなら**明るさで代えない**。明るさで代えると白い地がそのまま
        // 塊になり、「白い四角」が出た（Technics・2026-09-25 実機）。頭文字に任せる。
        if (covered < opaque * 0.02f) return null
        // 印が面の七割を超えるなら、抜き出しに失敗している（写真・全面の絵柄）。明るさで代える。
        if (ground == null || covered > opaque * 0.70f) {
            return FloatArray(px.size) { i ->
                val p = px[i]
                (Color.alpha(p) / 255f) * core[i] * smooth(0.35f, 0.85f, luma(p))
            }
        }
        return alpha
    }

    /**
     * 印が**明るさの大きく違う二色**でできているなら、主な色だけを残す（KFC：白い桶と黒いカーネル）。
     * 二色とも残すと一つの塊になる。主でない色は抜き——白い顔に黒い線が「抜き」として残る。
     * 当てはまらなければ null。
     */
    private fun twoTone(a: FloatArray, px: IntArray): FloatArray? {
        val glyph = a.indices.filter { a[it] > 0.5f }
        if (glyph.size < 20) return null
        val main = commonest(px, glyph.toIntArray(), bits = 4) ?: return null
        val dist = FloatArray(px.size) { distance(px[it], main) }
        val other = glyph.filter { dist[it] > 0.35f }
        val share = other.size.toFloat() / glyph.size
        if (share !in 0.06f..0.5f) return null
        val otherLuma = other.map { luma(px[it]) }.sorted()[other.size / 2]
        if (kotlin.math.abs(luma(main) - otherLuma) < 0.45f) return null
        return FloatArray(a.size) { a[it] * (1f - smooth(0.15f, 0.35f, dist[it])) }
    }

    /**
     * 形の込み入り具合（周の長さ ÷ √面積）。円で 3.5、四角で 4。**[BLOB] 未満は塊**とみなす。
     */
    private fun complexity(a: FloatArray, n: Int): Float {
        var area = 0
        var edge = 0
        for (y in 0 until n) for (x in 0 until n) {
            val on = a[y * n + x] > 0.5f
            if (on) area++
            if (x + 1 < n && on != (a[y * n + x + 1] > 0.5f)) edge++
            if (y + 1 < n && on != (a[(y + 1) * n + x] > 0.5f)) edge++
        }
        return if (area == 0) Float.MAX_VALUE else edge / sqrt(area.toFloat())
    }

    /**
     * 塊の印に、元の像の**色の境目**を細い溝として刻む（Outlook の封筒の折り目）。
     * 外周は刻まない。滑らかな階調は境目と見なさない（閾値を高めに置く）。
     */
    private fun carve(a: FloatArray, px: IntArray, n: Int): FloatArray {
        val ch = Array(3) { k ->
            val shift = 16 - 8 * k
            blur(FloatArray(px.size) { ((px[it] shr shift) and 0xFF) / 255f }, n)
        }
        val line = FloatArray(px.size)
        for (y in 1 until n - 1) for (x in 1 until n - 1) {
            val i = y * n + x
            var g2 = 0f
            for (c in ch) {
                val gx = c[i + 1] - c[i - 1]
                val gy = c[i + n] - c[i - n]
                g2 += gx * gx + gy * gy
            }
            line[i] = smooth(0.18f, 0.30f, sqrt(g2))
        }
        val w = (n / 96f).roundToInt().coerceAtLeast(1)
        val wide = if (w > 1) dilate(line, n, w - 1) else line
        val core = erode(FloatArray(a.size) { if (a[it] > 0.5f) 1f else 0f }, n, w + 1)
        return FloatArray(a.size) { a[it] * (1f - wide[it] * core[it]) }
    }

    /**
     * 大きさを揃える。印の外形が径の 40% に満たなければ 50% まで拡げて中央へ寄せる（ドライブ）。
     * 円の 80% からはみ出すなら、収まるまで縮める（四角い絵の隅の字）。
     */
    private fun fit(a: FloatArray, n: Int): FloatArray {
        var x0 = n; var y0 = n; var x1 = -1; var y1 = -1
        var reach = 0f
        val c = n / 2f
        for (y in 0 until n) for (x in 0 until n) {
            if (a[y * n + x] <= 0.3f) continue
            x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
            reach = maxOf(reach, hypot(x + 0.5f - c, y + 0.5f - c))
        }
        if (x1 < 0) return a
        val side = maxOf(x1 - x0 + 1, y1 - y0 + 1).toFloat()
        val scale = when {
            side < 0.40f * n -> 0.50f * n / side
            reach > 0.40f * n -> 0.40f * n / reach
            else -> return a
        }
        if (kotlin.math.abs(scale - 1f) < 0.03f) return a
        // 拡げるときは外形の中心を円の中心へ。縮めるときは円の中心のまま縮める。
        val cx = if (scale > 1f) (x0 + x1 + 1) / 2f else c
        val cy = if (scale > 1f) (y0 + y1 + 1) / 2f else c
        val src = bitmapOf(a, n)
        val dst = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        Canvas(dst).drawBitmap(
            src,
            android.graphics.Matrix().apply {
                postTranslate(-cx, -cy)
                postScale(scale, scale)
                postTranslate(c, c)
            },
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        src.recycle()
        val px = IntArray(n * n)
        dst.getPixels(px, 0, n, 0, 0, n, n)
        dst.recycle()
        return FloatArray(n * n) { Color.alpha(px[it]) / 255f }
    }

    private fun bitmapOf(a: FloatArray, n: Int): Bitmap {
        val out = IntArray(a.size) { Color.argb((a[it] * 255).toInt().coerceIn(0, 255), 255, 255, 255) }
        return Bitmap.createBitmap(out, n, n, Bitmap.Config.ARGB_8888)
    }

    /** 印が抜き出せない像の代わり。**アプリ名の頭文字**を印として描く。 */
    private fun initial(label: String, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val ch = label.trim().firstOrNull()?.uppercase() ?: return out
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = sizePx * 0.46f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        }
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        Canvas(out).drawText(ch, sizePx / 2f, y, paint)
        return out
    }

    /** これより込み入っていない印は塊（[complexity]）。Outlook の単色版が 3.8、Teams が 6.7。 */
    private const val BLOB = 5.5f

    private fun hypot(x: Float, y: Float) = sqrt(x * x + y * y)

    private fun distance(a: Int, b: Int): Float {
        val dr = (Color.red(a) - Color.red(b)) / 255f
        val dg = (Color.green(a) - Color.green(b)) / 255f
        val db = (Color.blue(a) - Color.blue(b)) / 255f
        return sqrt((dr * dr + dg * dg + db * db) / 3f)
    }

    private fun luma(p: Int) = (0.2126f * Color.red(p) + 0.7152f * Color.green(p) + 0.0722f * Color.blue(p)) / 255f

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** 上下左右と自分の五点の平均を一度。 */
    private fun blur(v: FloatArray, n: Int): FloatArray = FloatArray(v.size) { i ->
        val x = i % n
        val y = i / n
        val l = v[y * n + (x - 1).coerceAtLeast(0)]
        val r = v[y * n + (x + 1).coerceAtMost(n - 1)]
        val u = v[(y - 1).coerceAtLeast(0) * n + x]
        val d = v[(y + 1).coerceAtMost(n - 1) * n + x]
        (v[i] + l + r + u + d) / 5f
    }

    /** 上下左右の最小（外は 0）を k 回。 */
    private fun erode(v: FloatArray, n: Int, k: Int): FloatArray = morph(v, n, k) { a, b -> minOf(a, b) }

    /** 上下左右の最大（外は 0）を k 回。 */
    private fun dilate(v: FloatArray, n: Int, k: Int): FloatArray = morph(v, n, k) { a, b -> maxOf(a, b) }

    private inline fun morph(v: FloatArray, n: Int, k: Int, pick: (Float, Float) -> Float): FloatArray {
        var cur = v
        repeat(k) {
            val prev = cur
            cur = FloatArray(prev.size) { i ->
                val x = i % n
                val y = i / n
                var m = prev[i]
                m = pick(m, if (x > 0) prev[i - 1] else 0f)
                m = pick(m, if (x < n - 1) prev[i + 1] else 0f)
                m = pick(m, if (y > 0) prev[i - n] else 0f)
                m = pick(m, if (y < n - 1) prev[i + n] else 0f)
                m
            }
        }
        return cur
    }

    /** 指した画素のうち最も多い色（各成分を [bits] 桁に丸めて数える）。無ければ null。 */
    private fun commonest(px: IntArray, at: IntArray, bits: Int = 5): Int? {
        val drop = 8 - bits
        val counts = HashMap<Int, Int>()
        at.forEach { i ->
            val p = px[i]
            if (Color.alpha(p) > 200) {
                val q = ((Color.red(p) shr drop) shl (2 * bits)) or ((Color.green(p) shr drop) shl bits) or (Color.blue(p) shr drop)
                counts[q] = (counts[q] ?: 0) + 1
            }
        }
        val q = counts.maxByOrNull { it.value }?.key ?: return null
        val mask = (1 shl bits) - 1
        val half = 1 shl (drop - 1).coerceAtLeast(0)
        return Color.rgb(
            (((q shr (2 * bits)) and mask) shl drop) + half,
            (((q shr bits) and mask) shl drop) + half,
            ((q and mask) shl drop) + half,
        )
    }

    private fun median(colors: List<Int>): Int {
        fun mid(f: (Int) -> Int) = colors.map(f).sorted()[colors.size / 2]
        return Color.rgb(mid(Color::red), mid(Color::green), mid(Color::blue))
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )
}

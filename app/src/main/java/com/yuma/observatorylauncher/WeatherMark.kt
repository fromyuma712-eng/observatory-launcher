package com.yuma.observatorylauncher

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 天気の印（2026-10-10）。**字の「晴れ」の代わりに、形で空模様を示す。**
 *
 * > 「天気の晴れと表示するのではなく各天気についてマークを作成してそれを表示するようにしてください」（本人）
 *
 * 体系の作法に合わせ、印はすべて**一本の太さの線と、塗りの面だけ**で組む。グラデーションは使わない。
 * 線の端は落とさない（BUTT）。燠火は使わない——燠火は「今」だけに使う。
 *
 * 大きさ [s] は印の外接正方形の一辺。中心 ([cx],[cy]) を基準に置く。
 */
internal object WeatherMark {
    enum class Kind { CLEAR, SUNNY, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, SNOW, THUNDER, MOON, MOON_CLOUD }

    /**
     * 空模様の文から印を選ぶ。気象庁の文（「くもり　時々　雨」）と Open-Meteo の語（「霧雨」）の両方を受ける。
     * **降るものを優先する**——「くもり時々雨」は雨の印にする（傘の要否が一番の関心だから）。
     * [night] なら、晴れ系は月に替える。
     */
    fun of(sky: String, night: Boolean): Kind? {
        val t = sky.replace("　", "").replace(" ", "")
        if (t.isBlank()) return null
        val cloudy = "くもり" in t || "曇" in t
        return when {
            "雷" in t -> Kind.THUNDER
            "雪" in t || "みぞれ" in t -> Kind.SNOW
            "大雨" in t || "強い雨" in t -> Kind.HEAVY_RAIN
            "霧雨" in t -> Kind.DRIZZLE
            "雨" in t -> Kind.RAIN
            "霧" in t -> Kind.FOG
            "晴" in t && cloudy -> if (night) Kind.MOON_CLOUD else Kind.PARTLY
            cloudy -> Kind.CLOUDY
            "快晴" in t -> if (night) Kind.MOON else Kind.CLEAR
            "晴" in t -> if (night) Kind.MOON else Kind.SUNNY
            else -> Kind.CLOUDY
        }
    }

    /** @param ground 地の色。雲の後ろの太陽を隠すのに使う。 */
    fun draw(canvas: Canvas, kind: Kind, cx: Float, cy: Float, s: Float, ink: Int, ground: Int, width: Float = s * 0.055f) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.MITER
            color = ink
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        val hide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ground }
        when (kind) {
            Kind.CLEAR -> sun(canvas, cx, cy, s, line, fill, filled = true)
            Kind.SUNNY -> sun(canvas, cx, cy, s, line, fill, filled = false)
            Kind.PARTLY -> {
                sun(canvas, cx - s * 0.14f, cy - s * 0.14f, s * 0.8f, line, fill, filled = false)
                cloud(canvas, cx + s * 0.06f, cy + s * 0.06f, s * 0.82f, line, fill, hide, filled = false)
            }
            Kind.CLOUDY -> cloud(canvas, cx, cy, s, line, fill, hide, filled = false)
            Kind.FOG -> listOf(0.70f to 0f, 0.56f to 0.06f, 0.70f to 0f, 0.44f to -0.06f).forEachIndexed { i, (len, dx) ->
                val y = cy - s * 0.21f + i * s * 0.14f
                canvas.drawLine(cx - s * len / 2 + s * dx, y, cx + s * len / 2 + s * dx, y, line)
            }
            Kind.DRIZZLE -> {
                cloud(canvas, cx, cy - s * 0.08f, s, line, fill, hide, filled = false)
                val top = cy - s * 0.08f + s * 0.27f + s * 0.04f
                for (i in -1..1) {
                    val x = cx + s * i * 0.17f
                    canvas.drawRect(x - width * 0.8f, top, x + width * 0.8f, top + width * 1.6f, fill)
                }
            }
            Kind.RAIN -> {
                cloud(canvas, cx, cy - s * 0.08f, s, line, fill, hide, filled = false)
                drops(canvas, cx, cy - s * 0.08f, s, 3, line)
            }
            Kind.HEAVY_RAIN -> {
                cloud(canvas, cx, cy - s * 0.08f, s, line, fill, hide, filled = true)
                drops(canvas, cx, cy - s * 0.08f, s, 4, line)
            }
            Kind.SNOW -> {
                cloud(canvas, cx, cy - s * 0.10f, s, line, fill, hide, filled = false)
                // 結晶は六本の腕。小さすぎると霧雨の点と見分けがつかない（2026-10-10）ので、腕を長く・細く。
                val top = cy - s * 0.10f + s * 0.37f
                val thin = Paint(line).apply { strokeWidth = width * 0.7f }
                for (i in -1..1) {
                    val x = cx + s * i * 0.23f
                    val r = s * 0.085f
                    for (k in 0 until 3) {
                        val a = PI / 3 * k + PI / 2
                        val dx = (r * cos(a)).toFloat()
                        val dy = (r * sin(a)).toFloat()
                        canvas.drawLine(x - dx, top - dy, x + dx, top + dy, thin)
                    }
                }
            }
            Kind.THUNDER -> {
                cloud(canvas, cx, cy - s * 0.10f, s, line, fill, hide, filled = true)
                val y0 = cy - s * 0.10f
                val bolt = Path().apply {
                    moveTo(cx + s * 0.04f, y0 + s * 0.22f)
                    lineTo(cx - s * 0.06f, y0 + s * 0.36f)
                    lineTo(cx + s * 0.05f, y0 + s * 0.36f)
                    lineTo(cx - s * 0.05f, y0 + s * 0.50f)
                }
                canvas.drawPath(bolt, line)
            }
            Kind.MOON -> canvas.drawPath(moon(cx, cy, s), fill)
            Kind.MOON_CLOUD -> {
                canvas.drawPath(moon(cx - s * 0.14f, cy - s * 0.14f, s * 0.8f), fill)
                cloud(canvas, cx + s * 0.06f, cy + s * 0.06f, s * 0.82f, line, fill, hide, filled = false)
            }
        }
    }

    private fun sun(canvas: Canvas, cx: Float, cy: Float, s: Float, line: Paint, fill: Paint, filled: Boolean) {
        val r = s * 0.22f
        canvas.drawCircle(cx, cy, r, if (filled) fill else line)
        for (k in 0 until 8) {
            val a = PI / 4 * k
            val c = cos(a).toFloat()
            val n = sin(a).toFloat()
            canvas.drawLine(cx + s * 0.32f * c, cy + s * 0.32f * n, cx + s * 0.44f * c, cy + s * 0.44f * n, line)
        }
    }

    /** 雲の外形。平らな底と、大小二つの円の頂。 */
    private fun cloudPath(cx: Float, cy: Float, s: Float): Path {
        val base = cy + s * 0.18f
        val left = cx - s * 0.38f
        val right = cx + s * 0.38f
        val out = Path()
        fun circle(x: Float, y: Float, r: Float) = Path().apply { addCircle(x, y, r, Path.Direction.CW) }
        out.op(circle(cx - s * 0.16f, base - s * 0.17f, s * 0.17f), Path.Op.UNION)
        out.op(circle(cx + s * 0.08f, base - s * 0.29f, s * 0.25f), Path.Op.UNION)
        out.op(circle(left + s * 0.14f, base - s * 0.14f, s * 0.14f), Path.Op.UNION)
        out.op(circle(right - s * 0.12f, base - s * 0.12f, s * 0.12f), Path.Op.UNION)
        out.op(Path().apply { addRect(left + s * 0.12f, base - s * 0.14f, right - s * 0.12f, base, Path.Direction.CW) }, Path.Op.UNION)
        return out
    }

    private fun cloud(canvas: Canvas, cx: Float, cy: Float, s: Float, line: Paint, fill: Paint, hide: Paint, filled: Boolean) {
        val path = cloudPath(cx, cy, s)
        if (filled) {
            canvas.drawPath(path, fill)
        } else {
            canvas.drawPath(path, hide)
            canvas.drawPath(path, line)
        }
    }

    private fun drops(canvas: Canvas, cx: Float, cy: Float, s: Float, n: Int, line: Paint) {
        val top = cy + s * 0.27f
        for (i in 0 until n) {
            val x = cx + s * (i - (n - 1) / 2f) * 0.17f
            canvas.drawLine(x + s * 0.04f, top, x - s * 0.04f, top + s * 0.16f, line)
        }
    }

    /** 三日月。円から、ずらした円を抜く。 */
    private fun moon(cx: Float, cy: Float, s: Float): Path {
        val r = s * 0.26f
        val disc = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val bite = Path().apply { addCircle(cx + s * 0.13f, cy - s * 0.06f, r, Path.Direction.CW) }
        disc.op(bite, Path.Op.DIFFERENCE)
        return disc
    }
}

package com.yuma.observatorylauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.content.res.ResourcesCompat
import com.yuma.observatorylauncher.data.Glance
import com.yuma.observatorylauncher.data.Weather
import com.yuma.observatorylauncher.ui.theme.ObservatoryColors
import com.yuma.observatorylauncher.ui.theme.ObservatoryDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * ロック画面の壁紙——**地層**（2026-10-10・v8）。
 *
 * > 「現状の壁紙はチラ見するだけではただの紺色に見えてしまう」
 * > 「この情報を表示する以外にも壁紙としてのデザインが優れているものが欲しい。Android の時計と被るので、
 * >  パッと見た時にデザイン性が高いものを」（本人）
 *
 * 前の版（弧と地平）は線が薄く一瞥では紺一色に見えた。次の版（空の弧）は情報盤で、OS の時計と
 * 役割が重なった。案を七つ描いて本人が選んだのが**地層**——この先十二時間の気温の形を
 * 十六本の線で重ねた抽象画である。情報より先に**絵として**目に入り、読めば気温の運びになる。
 *
 * ## 何を描くか（ロック画面の空きに合わせて）
 *
 * Pixel のロック画面は、上に OS の時計と日付と気温、中ほどに指紋の印、下の両隅に近道を置く。
 *
 * - **中ほど：地層。** 左端が今（燠火の一点）、右端が十二時間後。起伏は気温の幅で正規化する。
 * - **地層の下：最高・最低と、空模様の印**（[WeatherMark]。字の「晴れ」は出さない）。
 * - **指紋の下：一日の帯。** ホームの DAY と同じ言葉——昼の長さ、過ぎた昼、今の位置。
 *
 * ⚠️ ロック画面は壁紙を**約 2 割暗くして**敷く（実測：地 #22303C が #1B2630 に見える）。
 * 主な線と字は紙の 80〜97% に置き、暗くされても一瞥で届く濃さを保つ。
 *
 * **予定は描かない。** ロック画面は誰にでも見える面である（ホームの予定を伏せる機能と同じ理由）。
 *
 * ## いつ描き直すか
 *
 * 壁紙は静止画なので、**画面が消えるたびに**描き直す（[MainActivity] の消灯の受け手から）。
 * 次にロック画面が見えるのは必ず消灯の後なので、ここで描けば見るときには新しい。
 * ただし [MIN_INTERVAL_MS] より短い間隔では描かない（消灯は一時間に何十回も起きる）。
 * 描いた時刻は地層の右上に小さく残す——静止画が古いことを隠さない。
 */
internal object LockPlate {
    private const val PREFS = "observatory_launcher"
    private const val KEY_LAST = "lock_plate_last_v7"
    private const val MIN_INTERVAL_MS = 10 * 60_000L

    /** ロック画面が壁紙を拡げる倍率（実測）。 */
    private const val LOCK_ZOOM = 1.1f

    /** 意匠の版。上げると、次の起動で間隔を待たずに描き直す。 */
    private const val VERSION = 8
    private const val KEY_VERSION = "lock_plate_version"
    private val mutex = Mutex()

    /** 消灯のたびに呼ぶ。間隔が詰まっていれば何もしない。[force] は間隔を無視する。 */
    suspend fun refresh(context: Context, force: Boolean = false) = withContext(Dispatchers.Default) {
        if (!mutex.tryLock()) return@withContext
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val stale = prefs.getInt(KEY_VERSION, 0) != VERSION
            if (!force && !stale && now - prefs.getLong(KEY_LAST, 0L) < MIN_INTERVAL_MS) return@withContext
            val weather = runCatching { Glance.weather(context) }.getOrNull()
            val metrics = context.resources.displayMetrics
            val (width, height) = screenSize(context)
            val mono = runCatching { ResourcesCompat.getFont(context, R.font.plex_mono_regular) }.getOrNull()
                ?: Typeface.MONOSPACE
            val sans = runCatching { ResourcesCompat.getFont(context, R.font.plex_sans) }.getOrNull()
                ?: Typeface.SANS_SERIF
            val bitmap = draw(width, height, metrics.density, now, weather, mono, sans)
            try {
                WallpaperManager.getInstance(context).setBitmap(
                    bitmap,
                    android.graphics.Rect(0, 0, width, height),
                    true,
                    WallpaperManager.FLAG_LOCK,
                )
                prefs.edit { putLong(KEY_LAST, now).putInt(KEY_VERSION, VERSION) }
            } catch (_: Exception) {
                // 壁紙が書けなくても面は動き続ける。次の消灯でまた試す。
            } finally {
                bitmap.recycle()
            }
        } finally {
            mutex.unlock()
        }
    }

    internal fun draw(
        width: Int,
        height: Int,
        density: Float,
        now: Long,
        weather: Weather?,
        mono: Typeface,
        sans: Typeface,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(ObservatoryColors.Ground.toArgb())
        // ⚠️ Pixel のロック画面は壁紙を**中心から約 1.1 倍に拡げて**敷く（切り取りの指定を渡しても変わらない・
        // 2026-10-10 実機で地平線の両端と日の出・日の入の字が欠けた）。中身を先に 1/1.1 へ縮めて描き、
        // 拡げられてちょうど意匠どおりに見えるようにする。地の色は縮めずに全面へ敷いてあるので、縁は空かない。
        canvas.save()
        canvas.scale(1f / LOCK_ZOOM, 1f / LOCK_ZOOM, width / 2f, height / 2f)

        val paper = ObservatoryColors.Paper.toArgb() and 0x00FFFFFF
        val ember = ObservatoryColors.Ember.toArgb()
        fun paperAt(alpha: Float) = ((alpha * 255).toInt() shl 24) or paper

        // 1080×2400 の意匠を割合で置く。大きさは横幅に合わせて一様に縮める。
        val s = width / 1080f
        fun px(x: Float) = x * s
        fun py(y: Float) = y / 2400f * height

        // 地の点格子。面と同じ間隔。
        val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paperAt(0.08f) }
        val spacing = ObservatoryDimens.DotGrid.value * density
        // 縮めて描くので、格子は縁の外まで敷いておく（拡げられた後も面いっぱいに見えるように）。
        val reach = (LOCK_ZOOM - 1f) / 2f
        var gy = spacing / 2f - height * reach
        while (gy < height * (1f + reach)) {
            var gx = spacing / 2f - width * reach
            while (gx < width * (1f + reach)) {
                canvas.drawCircle(gx, gy, 2f, dots)
                gx += spacing
            }
            gy += spacing
        }

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(face: Typeface, size: Float, alpha: Float, align: Paint.Align = Paint.Align.LEFT) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face
                textSize = px(size)
                color = paperAt(alpha)
                textAlign = align
            }

        // ---- 地層 ------------------------------------------------------------
        //
        // この先の気温の形を、十六本の線で幾重にも重ねる。**左端が今、右端が十二時間後。**
        // 上の線ほど起伏が大きく濃く、下へ行くほど平らに薄くなる——遠くの山並みのように奥行きが出る。
        // 毎回、その日の気温の運びで形が変わるので、同じ壁紙にはならない。
        val temps = weather?.hourlyTemp?.take(15).orEmpty()
        val mean = if (temps.isEmpty()) 0.0 else temps.average()
        val range = if (temps.size < 2) 0.0 else temps.max() - temps.min()
        // 起伏の大きさは気温の幅で正規化する（幅が 2℃ でも 12℃ でも、最上段がおよそ 220 の高さで振れる）。
        val perDegree = if (range > 0.0) (220.0 / range).coerceIn(10.0, 34.0).toFloat() else 0f
        fun tempAt(t: Float): Float {
            if (temps.size < 2) return mean.toFloat()
            val idx = t * (temps.size - 1)
            val i0 = idx.toInt().coerceAtMost(temps.size - 2)
            var fr = idx - i0
            fr = fr * fr * (3 - 2 * fr)
            return (temps[i0] * (1 - fr) + temps[i0 + 1] * fr).toFloat()
        }
        val layers = 16
        val strataTop = 860f
        val strataStep = 36f
        val xLeft = -20f
        val xRight = 1100f
        fun strataY(k: Int, x: Float): Float {
            val t = ((x - xLeft) / (xRight - xLeft)).coerceIn(0f, 1f)
            val gain = (1f - k.toFloat() / layers) * 1.0f + 0.15f
            return strataTop + k * strataStep - (tempAt(t) - mean.toFloat()) * gain * perDegree
        }
        for (k in 0 until layers) {
            val path = Path()
            val steps = 160
            for (j in 0..steps) {
                val x = xLeft + (xRight - xLeft) * j / steps
                val y = strataY(k, x)
                if (j == 0) path.moveTo(px(x), py(y)) else path.lineTo(px(x), py(y))
            }
            val depth = 1f - k.toFloat() / layers
            stroke.color = paperAt(0.62f * Math.pow(depth.toDouble(), 1.3).toFloat() + 0.08f)
            stroke.strokeWidth = px(if (k == 0) 6f else if (k % 4 == 0) 4f else 3f)
            stroke.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(path, stroke)
        }
        // 今。最上段の左端に、燠火を一つだけ。
        val nowY = strataY(0, 70f)
        fill.color = ember
        canvas.drawRect(px(70f - 15f), py(nowY) - px(15f), px(70f + 15f), py(nowY) + px(15f), fill)
        // 描いた時刻。静止画が古いことを隠さない。
        canvas.drawText(
            SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(now)) + " 時点",
            px(1010f),
            py(strataTop - 150f),
            text(sans, 24f, 0.50f, Paint.Align.RIGHT),
        )

        // ---- 最高・最低と、空模様の印 ------------------------------------------
        val rise = minutesOf(weather?.sunrise)
        val set = minutesOf(weather?.sunset)
        val nowMin = Calendar.getInstance().apply { timeInMillis = now }.let {
            it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE)
        }
        if (weather != null) {
            canvas.drawText("${weather.high.roundToInt()}°", px(70f), py(1560f), text(mono, 110f, 0.97f))
            canvas.drawText("${weather.low.roundToInt()}°", px(330f), py(1560f), text(mono, 110f, 0.60f))
            val night = rise != null && set != null && (nowMin < rise || nowMin >= set)
            WeatherMark.of(weather.skyToday.ifBlank { weather.sky }, night)?.let { kind ->
                WeatherMark.draw(canvas, kind, px(900f), py(1480f), px(170f), paperAt(0.95f), ObservatoryColors.Ground.toArgb())
            }
        }

        // ---- 一日の帯（ホームの DAY と同じ言葉） --------------------------------
        val bandLeft = 70f
        val bandRight = 1010f
        val bandTop = 1930f
        val bandHeight = 24f
        fun bx(min: Int) = px(bandLeft + (bandRight - bandLeft) * min / 1440f)
        val top = py(bandTop)
        val bottom = top + px(bandHeight)
        fill.color = paperAt(0.16f)
        canvas.drawRect(px(bandLeft), top, px(bandRight), bottom, fill)
        if (rise != null && set != null && set > rise) {
            fill.color = paperAt(0.80f)
            canvas.drawRect(bx(rise), top, bx(set), bottom, fill)
            // 過ぎた昼は一段沈める。
            if (nowMin > rise) {
                fill.color = paperAt(0.55f)
                canvas.drawRect(bx(rise), top, bx(minOf(nowMin, set)), bottom, fill)
            }
            val timeInk = text(mono, 34f, 0.90f, Paint.Align.CENTER)
            canvas.drawText(clock(weather?.sunrise ?: ""), bx(rise), top - px(26f), timeInk)
            canvas.drawText(clock(weather?.sunset ?: ""), bx(set), top - px(26f), timeInk)
        }
        stroke.color = paperAt(0.70f)
        stroke.strokeWidth = px(3f)
        for (h in 0..24 step 3) {
            val x = bx(h * 60)
            canvas.drawLine(x, bottom, x, bottom + px(if (h % 6 == 0) 18f else 10f), stroke)
        }
        val hourInk = text(mono, 28f, 0.65f, Paint.Align.CENTER)
        for (h in 0..24 step 6) canvas.drawText("%02d".format(h), bx(h * 60), bottom + px(56f), hourInk)
        canvas.drawText("日の出", px(bandLeft), py(2110f), text(sans, 26f, 0.62f))
        canvas.drawText("日の入", px(bandRight), py(2110f), text(sans, 26f, 0.62f, Paint.Align.RIGHT))
        // 今。燠火の四角を**帯の上に**載せ、縦線は帯の上下に少しだけ出す。
        // ⚠️ 以前は四角を帯の上（時刻の字の高さ）に置いていたので、日の出・日の入りの前後に
        // 「05:58」の字と重なった（2026-10-10 架空の天気で確認）。
        val nx = bx(nowMin)
        fill.color = ember
        canvas.drawRect(nx - px(2f), top - px(10f), nx + px(2f), bottom + px(10f), fill)
        canvas.drawRect(nx - px(12f), top - px(0f), nx + px(12f), bottom, fill)

        // 面の頭と同じ 12% の帯。三枚の面と同じ道具であることの印。
        fill.color = ember
        canvas.drawRect(0f, 0f, width * 0.12f, py(6f).coerceAtLeast(3f), fill)
        canvas.restore()
        return bitmap
    }

    /**
     * 画面の実寸（縦長に揃える）。
     *
     * ⚠️ `displayMetrics` は状態バーと操作バーを除いた寸法を返すことがあり、それで描くと
     * OS が画面いっぱいへ約 1.1 倍に拡げて敷いた——端の字が切れ、下の段が近道に重なった
     * （2026-10-10 実機）。**画面そのものの大きさで描く。**
     */
    private fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(android.view.WindowManager::class.java)
        val (a, b) = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        return minOf(a, b) to maxOf(a, b)
    }

    /** "2026-10-10T05:58" や "05:58" から、一日の頭からの分。 */
    private fun minutesOf(s: String?): Int? {
        val parts = s?.substringAfter('T')?.split(":") ?: return null
        if (parts.size < 2) return null
        val h = parts[0].trim().takeLast(2).toIntOrNull() ?: return null
        val m = parts[1].trim().take(2).toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun clock(s: String): String = minutesOf(s)?.let { "%02d:%02d".format(it / 60, it % 60) } ?: s.takeLast(5)
}

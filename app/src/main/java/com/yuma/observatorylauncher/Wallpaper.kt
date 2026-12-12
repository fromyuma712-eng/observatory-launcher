package com.yuma.observatorylauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import com.yuma.observatorylauncher.ui.theme.ObservatoryColors
import com.yuma.observatorylauncher.ui.theme.ObservatoryDimens
import java.io.IOException

private const val PREFS_NAME = "observatory_launcher"
private const val KEY_WALLPAPER_APPLIED = "wallpaper_applied_v6"

/**
 * OBSERVATORYの地色(ground)+ドットグリッドをシステム壁紙として一度だけ適用する。
 * アプリ切り替え(Overview)の背景はOS側(SystemUI)が常にシステム壁紙を描くため、
 * ランチャー自身の見た目ではなく壁紙側をテーマに合わせるのが正攻法。
 *
 * ロック画面の壁紙は [LockPlate] が受け持つ（今日の空を描き、消灯のたびに描き直す・2026-10-10）。
 * 以前ここで一度だけ当てていた「弧と地平」は、線が薄く一瞥では紺一色に見えたので退けた。
 *
 * 色・寸法はObservatoryColors/ObservatoryDimensをそのまま参照し、値を二重管理しない。
 * パレット変更時は KEY_WALLPAPER_APPLIED のバージョン番号を上げて再適用させる。
 */
fun applyObservatoryWallpaperIfNeeded(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KEY_WALLPAPER_APPLIED, false)) return

    val metrics = context.resources.displayMetrics
    val width = metrics.widthPixels
    val height = metrics.heightPixels
    val density = metrics.density

    val home = observatoryField(width, height, density, truss = false)

    try {
        val manager = WallpaperManager.getInstance(context)
        manager.setBitmap(home, null, true, WallpaperManager.FLAG_SYSTEM)
        prefs.edit { putBoolean(KEY_WALLPAPER_APPLIED, true) }
    } catch (_: IOException) {
        // 壁紙設定に失敗してもホーム画面自体の起動は継続する
    } finally {
        home.recycle()
    }
}

/** 地＋ドットグリッド。[truss] が真なら§N-7の弦材と斜材を一本だけ通す。 */
private fun observatoryField(
    width: Int,
    height: Int,
    density: Float,
    truss: Boolean,
): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(ObservatoryColors.Ground.toArgb())

    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObservatoryColors.Line.toArgb()
    }

    val spacingPx = ObservatoryDimens.DotGrid.value * density
    var y = 0f
    while (y < height) {
        var x = 0f
        while (x < width) {
            canvas.drawCircle(x, y, 1f, linePaint)
            x += spacingPx
        }
        y += spacingPx
    }

    if (truss) {
        val margin = ObservatoryDimens.Gutter.value * density
        val top = height * 0.55f
        val h = ObservatoryDimens.TrussHeight.value * density
        val half = ObservatoryDimens.TrussPanel.value * density / 2f
        val hair = ObservatoryDimens.Hairline.value * density
        val anchor = ObservatoryDimens.Anchor.value * density
        val right = width - margin

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ObservatoryColors.Line.toArgb()
            strokeWidth = hair
        }
        canvas.drawLine(margin, top, right, top, stroke)
        canvas.drawLine(margin, top + h, right, top + h, stroke)

        var x = margin
        var atTop = false
        while (x < right) {
            val nx = (x + half).coerceAtMost(right)
            val y0 = if (atTop) top else top + h
            val y1 = if (atTop) top + h else top
            val t = (nx - x) / half
            canvas.drawLine(x, y0, nx, y0 + (y1 - y0) * t, stroke)
            canvas.drawRect(
                x - anchor / 2f,
                y0 - anchor / 2f,
                x + anchor / 2f,
                y0 + anchor / 2f,
                linePaint,
            )
            x = nx
            atTop = !atTop
        }
    }
    return bitmap
}

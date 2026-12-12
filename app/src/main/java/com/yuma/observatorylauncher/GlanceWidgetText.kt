package com.yuma.observatorylauncher

import com.yuma.observatorylauncher.data.Appointment
import kotlin.math.roundToInt

/**
 * ホーム用ウィジェットの文言。Android に触れない純粋な関数だけを置く（試験できるように）。
 */
object GlanceWidgetText {
    /** 天気が古いとみなす経過。これを超えたら「古い値」と明示する。 */
    const val STALE_MS = 2 * 60 * 60 * 1000L

    fun temperature(value: Double): String = "${value.roundToInt()}°"

    fun range(high: Double, low: Double, precipitation: Int): String =
        "↑${high.roundToInt()}° ↓${low.roundToInt()}° 降水$precipitation%"

    fun isStale(savedAt: Long, now: Long): Boolean = now - savedAt > STALE_MS

    /** 予定一件の見出し側（「12/9 19:00」「本日 19:00」「12/9 終日」）。 */
    fun eventLabel(appointment: Appointment, now: Long): String =
        "${appointment.dayLabel(now)} ${appointment.timeLabel()}"

    /** 一番下の更新印。古い値のときは、その旨と取得時刻を添える。 */
    fun stamp(hhmm: String, weatherStale: Boolean, weatherAt: String?): String =
        if (weatherStale && weatherAt != null) {
            "天気は古い値 $weatherAt ・更新 $hhmm"
        } else {
            "更新 $hhmm"
        }
}

package com.yuma.observatorylauncher

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.widget.RemoteViews
import com.yuma.observatorylauncher.data.Appointment
import com.yuma.observatorylauncher.data.Glance
import com.yuma.observatorylauncher.data.Weather
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ホーム用ウィジェット（純正ランチャーの上に置く）。
 *
 * 時刻・日付は TextClock が自走する。ここが詰めるのは天気と予定だけ。
 *
 * ⚠️ **天気が取れなくても空にしない。** 直前に取れた値を SharedPreferences に残し、
 * 取得に失敗したときはそれを「古い値」と明示して出す。
 * 出所の分からない数字は使えない（[Weather] の注記）ので、古さは必ず画面に出す。
 * 何も無ければ「天気を取得できません」と書く（分からない空を作らない）。
 */
class GlanceWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        refresh(context, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH -> refresh(context, null)
            ACTION_PIN -> requestPin(context)
            else -> super.onReceive(context, intent)
        }
    }

    /**
     * 純正ランチャーへ「ホーム画面に追加」の確認を出させる。
     * 置くかどうかは利用者が確認ダイアログで決める（こちらから勝手に置くことはできない）。
     */
    private fun requestPin(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return
        manager.requestPinAppWidget(
            ComponentName(context, GlanceWidgetProvider::class.java),
            null,
            null,
        )
    }

    private fun refresh(context: Context, ids: IntArray?) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val manager = AppWidgetManager.getInstance(app)
                val targets = ids
                    ?: manager.getAppWidgetIds(ComponentName(app, GlanceWidgetProvider::class.java))
                if (targets.isEmpty()) return@launch
                val events = Glance.appointments(app, 3)
                // 一度目：直前の天気（あれば）で先に描く。通信を待たせて空白を見せない。
                paint(app, manager, targets, events, Snapshot.load(app), live = false)
                // 二度目：取りに行く。成功すれば置き換え、失敗なら一度目のまま。
                val fresh = withTimeoutOrNull(WEATHER_BUDGET_MS) { Glance.weather(app) }
                if (fresh != null) {
                    Snapshot.save(app, fresh)
                    paint(app, manager, targets, events, Snapshot.load(app), live = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun paint(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        events: List<Appointment>,
        snap: Snapshot?,
        live: Boolean,
    ) {
        val now = System.currentTimeMillis()
        val views = RemoteViews(context.packageName, R.layout.widget_glance)

        if (snap == null) {
            views.setTextViewText(R.id.glance_temp, "--")
            views.setTextViewText(R.id.glance_sky, "天気を取得できません")
            views.setTextViewText(R.id.glance_range, "")
        } else {
            val sky = buildString {
                append(snap.sky.ifBlank { "" })
                if (snap.approximate) append(if (isEmpty()) "仮の位置" else "（仮の位置）")
            }
            views.setTextViewText(R.id.glance_temp, GlanceWidgetText.temperature(snap.temperature))
            views.setTextViewText(R.id.glance_sky, sky)
            views.setTextViewText(
                R.id.glance_range,
                GlanceWidgetText.range(snap.high, snap.low, snap.precipitation),
            )
        }

        val rows = intArrayOf(R.id.glance_ev1, R.id.glance_ev2, R.id.glance_ev3)
        rows.forEachIndexed { i, id ->
            val a = events.getOrNull(i)
            if (a == null) {
                views.setTextViewText(id, if (i == 0) "予定はありません" else "")
            } else {
                views.setTextViewText(id, eventText(context, a, now))
            }
        }

        val stale = snap != null && GlanceWidgetText.isStale(snap.fetchedAt, now)
        val hhmm = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(now))
        val at = snap?.let { SimpleDateFormat("M/d HH:mm", Locale.JAPAN).format(Date(it.fetchedAt)) }
        // 取得に失敗した（live でない）かつ古いときだけ古さを明示する。
        views.setTextViewText(
            R.id.glance_stamp,
            GlanceWidgetText.stamp(hhmm, stale && !live, at),
        )

        // 全体をタップ＝引き直し。予定の欄をタップ＝カレンダーを開く。
        views.setOnClickPendingIntent(R.id.glance_root, refreshIntent(context))
        views.setOnClickPendingIntent(R.id.glance_events, calendarIntent(context))
        manager.updateAppWidget(ids, views)
    }

    private fun eventText(context: Context, a: Appointment, now: Long): CharSequence {
        val label = GlanceWidgetText.eventLabel(a, now)
        val text = SpannableString("$label  ${a.title}")
        text.setSpan(
            ForegroundColorSpan(context.getColor(R.color.widget_muted)),
            0,
            label.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        return text
    }

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, GlanceWidgetProvider::class.java).setAction(ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun calendarIntent(context: Context): PendingIntent {
        val uri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time")
            .appendPath(System.currentTimeMillis().toString())
            .build()
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 直前に取れた天気。表示に要る最小限だけを SharedPreferences に残す。 */
    private data class Snapshot(
        val temperature: Double,
        val high: Double,
        val low: Double,
        val precipitation: Int,
        val sky: String,
        val approximate: Boolean,
        val fetchedAt: Long,
    ) {
        companion object {
            private const val PREFS = "glance_widget_v1"

            fun save(context: Context, w: Weather) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putFloat("t", w.temperature.toFloat())
                    .putFloat("hi", w.high.toFloat())
                    .putFloat("lo", w.low.toFloat())
                    .putInt("p", w.precipitation)
                    .putString("sky", w.sky.ifBlank { w.skyToday })
                    .putBoolean("approx", w.approximate)
                    .putLong("at", w.fetchedAt)
                    .apply()
            }

            fun load(context: Context): Snapshot? {
                val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (!p.contains("at")) return null
                return Snapshot(
                    temperature = p.getFloat("t", 0f).toDouble(),
                    high = p.getFloat("hi", 0f).toDouble(),
                    low = p.getFloat("lo", 0f).toDouble(),
                    precipitation = p.getInt("p", 0),
                    sky = p.getString("sky", "").orEmpty(),
                    approximate = p.getBoolean("approx", false),
                    fetchedAt = p.getLong("at", 0L),
                )
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.yuma.observatorylauncher.GLANCE_REFRESH"

        /** 「ホーム画面に追加」の確認を出す要求。 */
        const val ACTION_PIN = "com.yuma.observatorylauncher.GLANCE_PIN"

        /** 天気の取得に使える待ち。内部の接続待ち（8秒）が二段あるので余裕を持たせる。 */
        private const val WEATHER_BUDGET_MS = 25_000L
    }
}

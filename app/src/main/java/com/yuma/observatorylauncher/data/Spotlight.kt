package com.yuma.observatorylauncher.data

import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.E
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 検索行が「アプリの名前」以外に答えるもの（Apple の Spotlight に当たる部分）。2026/11/8。
 *
 * 打った文字が**式・単位・URL・設定の名前**に読めるなら、アプリの一覧とは別に答えを出す。
 * 読めなければ何も出さない——答えの無い問いに、無理に答えを作らない。
 *
 * ここは**通信も端末の状態も持たない純関数**だけを置く（単体試験の対象）。
 * 答えを実行する側（コピー・画面を開く）は [com.yuma.observatorylauncher.ui.CommandLine] が持つ。
 */
internal object Spotlight {

    // ── 全角を半角へ ───────────────────────────────────────────

    /** 全角の数字・記号を半角へ寄せ、乗除の記号を揃える。 */
    internal fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .replace('×', '*').replace('÷', '/').replace('−', '-')
            .replace('，', ',')
            .trim()

    // ── 計算 ───────────────────────────────────────────────────

    /**
     * 式を計算する。**式に見えないもの**（数だけ、語）は null——「5」や「abc」に答えは要らない。
     * 対応：`+ - * / ^ %`（後置の％は 1/100）、括弧、`sqrt sin cos tan log ln abs`、`pi e`。
     * 桁区切りのカンマは読み飛ばす。割り切れない・定義外は null。
     */
    fun calculate(raw: String): String? {
        val text = fold(raw).lowercase().replace(",", "").replace(" ", "")
        if (text.isEmpty()) return null
        // 式であるには、演算子か関数か括弧を含まねばならない。
        val looksLikeMath = text.any { it in "+-*/^%()" } || FUNCTIONS.any { text.contains(it) }
        if (!looksLikeMath) return null
        // 先頭が演算子だけの打ちかけ（"-" "(" など）には答えない。
        if (!text.any { it.isDigit() } && !text.contains("pi") && text != "e") return null
        val value = runCatching { Parser(text).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return format(value)
    }

    private val FUNCTIONS = listOf("sqrt", "sin", "cos", "tan", "log", "ln", "abs")

    /** 有効桁10で丸め、無駄な 0 を落とす。極端な大小は指数で。 */
    internal fun format(v: Double, digits: Int = 10): String {
        if (v == 0.0) return "0"
        val a = abs(v)
        if (a >= 1e15 || a < 1e-9) return String.format("%.6e", v)
        val s = java.math.BigDecimal(v).round(java.math.MathContext(digits)).stripTrailingZeros().toPlainString()
        return s
    }

    /** 再帰下降。優先順位は 加減 < 乗除 < 単項の符号 < べき（右結合）< 後置％。 */
    private class Parser(private val s: String) {
        private var i = 0

        fun parse(): Double {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException("trailing")
            return v
        }

        private fun peek(): Char? = s.getOrNull(i)

        private fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { i++; v += term() }
                    '-' -> { i++; v -= term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                when (peek()) {
                    '*' -> { i++; v *= unary() }
                    '/' -> {
                        i++
                        val d = unary()
                        if (d == 0.0) throw ArithmeticException("div0")
                        v /= d
                    }
                    // 2(3) や 2pi のような省略された積。
                    '(' -> v *= power()
                    else -> if (peek()?.isLetter() == true) v *= power() else return v
                }
            }
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> power()
        }

        private fun power(): Double {
            val base = postfix()
            return if (peek() == '^') { i++; base.pow(unary()) } else base
        }

        private fun postfix(): Double {
            var v = atom()
            while (peek() == '%') { i++; v /= 100.0 }
            return v
        }

        private fun atom(): Double {
            val c = peek() ?: throw IllegalArgumentException("eof")
            if (c == '(') {
                i++
                val v = expr()
                if (peek() != ')') throw IllegalArgumentException("paren")
                i++
                return v
            }
            if (c.isDigit() || c == '.') {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                // 1e5 のような指数。ただし定数 e と取り違えないよう、直後が数字か符号＋数字のときだけ。
                if (i < s.length && s[i] == 'e' && (s.getOrNull(i + 1)?.isDigit() == true ||
                        (s.getOrNull(i + 1) in listOf('+', '-') && s.getOrNull(i + 2)?.isDigit() == true))
                ) {
                    i++
                    if (s[i] == '+' || s[i] == '-') i++
                    while (i < s.length && s[i].isDigit()) i++
                }
                return s.substring(start, i).toDouble()
            }
            if (c.isLetter()) {
                val start = i
                while (i < s.length && s[i].isLetter()) i++
                val name = s.substring(start, i)
                return when (name) {
                    "pi" -> PI
                    "e" -> E
                    else -> {
                        if (peek() != '(') throw IllegalArgumentException("fn")
                        i++
                        val arg = expr()
                        if (peek() != ')') throw IllegalArgumentException("paren")
                        i++
                        when (name) {
                            "sqrt" -> if (arg < 0) throw ArithmeticException() else sqrt(arg)
                            "sin" -> sin(arg)
                            "cos" -> cos(arg)
                            "tan" -> tan(arg)
                            "log" -> if (arg <= 0) throw ArithmeticException() else log10(arg)
                            "ln" -> if (arg <= 0) throw ArithmeticException() else ln(arg)
                            "abs" -> abs(arg)
                            else -> throw IllegalArgumentException("unknown fn")
                        }
                    }
                }
            }
            throw IllegalArgumentException("bad char")
        }
    }

    // ── 単位の換算 ─────────────────────────────────────────────

    data class Conversion(val from: String, val to: String, val value: String, val source: String)

    /** 単位：基準への倍率。温度だけは別に扱う。 */
    private class UnitDef(val kind: String, val factor: Double, val label: String)

    private val UNITS: Map<String, UnitDef> = buildMap {
        fun add(kind: String, factor: Double, label: String, vararg names: String) {
            val u = UnitDef(kind, factor, label)
            names.forEach { put(it, u) }
        }
        // 長さ（m）
        add("長さ", 0.001, "mm", "mm", "ミリ", "ミリメートル")
        add("長さ", 0.01, "cm", "cm", "センチ", "センチメートル")
        add("長さ", 1.0, "m", "m", "メートル")
        add("長さ", 1000.0, "km", "km", "キロ", "キロメートル")
        add("長さ", 0.0254, "in", "in", "inch", "inches", "インチ")
        add("長さ", 0.3048, "ft", "ft", "feet", "foot", "フィート")
        add("長さ", 0.9144, "yd", "yd", "ヤード")
        add("長さ", 1609.344, "mi", "mi", "mile", "miles", "マイル")
        add("長さ", 0.303030303, "尺", "尺", "しゃく")
        // 重さ（g）
        add("重さ", 0.001, "mg", "mg")
        add("重さ", 1.0, "g", "g", "グラム")
        add("重さ", 1000.0, "kg", "kg", "キログラム", "キロ")
        add("重さ", 1_000_000.0, "t", "t", "トン")
        add("重さ", 28.349523125, "oz", "oz", "オンス")
        add("重さ", 453.59237, "lb", "lb", "lbs", "pound", "pounds", "ポンド")
        // 体積（ml）
        add("体積", 1.0, "ml", "ml", "ミリリットル")
        add("体積", 1000.0, "L", "l", "リットル")
        add("体積", 3785.411784, "gal", "gal", "gallon", "ガロン")
        add("体積", 29.5735295625, "fl oz", "floz", "フロス")
        add("体積", 236.5882365, "cup", "cup", "カップ")
        // 面積（m²）
        add("面積", 1.0, "㎡", "m2", "㎡", "平米", "平方メートル")
        add("面積", 3.305785124, "坪", "坪", "つぼ")
        add("面積", 10_000.0, "ha", "ha", "ヘクタール")
        add("面積", 1_000_000.0, "km²", "km2", "平方キロ")
        // 速さ（m/s）
        add("速さ", 1.0, "m/s", "m/s", "mps")
        add("速さ", 1000.0 / 3600.0, "km/h", "km/h", "kmh", "kph", "時速")
        add("速さ", 0.44704, "mph", "mph")
        // 時間（s）
        add("時間", 1.0, "秒", "s", "sec", "秒")
        add("時間", 60.0, "分", "min", "分")
        add("時間", 3600.0, "時間", "h", "hr", "時間")
        add("時間", 86400.0, "日", "day", "days", "日")
        // 温度
        add("温度", 0.0, "℃", "c", "℃", "°c", "度c", "摂氏")
        add("温度", 0.0, "℉", "f", "℉", "°f", "華氏")
        add("温度", 0.0, "K", "k")
    }

    /** 単位だけを打ったとき（「5km」）に添える、よく使う行き先。 */
    private val DEFAULT_TARGET = mapOf(
        "km" to "mi", "mi" to "km", "m" to "ft", "ft" to "m", "cm" to "in", "in" to "cm",
        "kg" to "lb", "lb" to "kg", "g" to "oz", "oz" to "g",
        "℃" to "f", "℉" to "c",
        "L" to "gal", "gal" to "l", "km/h" to "mph", "mph" to "km/h",
        "坪" to "m2", "㎡" to "坪", "尺" to "cm", "分" to "s", "時間" to "min",
    )

    private val CONVERT = Regex(
        """^(-?\d+(?:\.\d+)?)\s*([^\s\d→>=、,.]+?)(?:\s*(?:to|in|->|→|=>|=|を|は|から|へ|は何|\s)\s*([^\s\d]+?)(?:は?[?？]?|\s*(?:に|で)?\s*(?:変換|換算)?))?$""",
        RegexOption.IGNORE_CASE,
    )

    /** `5km in mi`、`100cm to inch`、`20c`、`3坪` を読む。単位が未知・種類違いなら null。 */
    fun convert(raw: String): Conversion? {
        val text = fold(raw).lowercase().replace(",", "")
        val m = CONVERT.matchEntire(text) ?: return null
        val number = m.groupValues[1].toDoubleOrNull() ?: return null
        val fromKey = m.groupValues[2].trim()
        val from = UNITS[fromKey] ?: return null
        val toKey = m.groupValues[3].trim().ifEmpty { DEFAULT_TARGET[from.label] ?: return null }
        val to = UNITS[toKey] ?: return null
        if (from.kind != to.kind) return null
        val result = if (from.kind == "温度") {
            temperature(number, from.label, to.label)
        } else {
            number * from.factor / to.factor
        }
        return Conversion(
            from = from.label,
            to = to.label,
            value = format(result, 7),
            source = format(number) + " " + from.label,
        )
    }

    private fun temperature(v: Double, from: String, to: String): Double {
        val c = when (from) {
            "℉" -> (v - 32.0) * 5.0 / 9.0
            "K" -> v - 273.15
            else -> v
        }
        return when (to) {
            "℉" -> c * 9.0 / 5.0 + 32.0
            "K" -> c + 273.15
            else -> c
        }
    }

    // ── URL ────────────────────────────────────────────────────

    /**
     * 打った文字が**ウェブの在り処**に読めるなら、開く先の URL を返す。
     * `https://…`、`example.com`、`example.com/path`。空白を含むもの・ドットの無い語は対象外。
     */
    fun urlOf(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
            val rest = text.substringAfter("://")
            return if (rest.isNotEmpty() && rest.first().isLetterOrDigit()) text else null
        }
        val host = text.substringBefore('/').substringBefore('?').substringBefore('#')
        val labels = host.split('.')
        if (labels.size < 2) return null
        val tld = labels.last()
        if (tld.length < 2 || !tld.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        if (labels.any { it.isEmpty() || it.startsWith("-") || it.endsWith("-") }) return null
        if (!host.all { it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' }) return null
        // 1.5 や 3.14 のような数は URL ではない（TLD が英字なので既に落ちている）。
        return "https://$text"
    }

    // ── 設定 ───────────────────────────────────────────────────

    /** 端末の設定画面への入口。[action] は `android.provider.Settings.ACTION_*` の文字列。 */
    data class SettingEntry(val title: String, val action: String, val keys: List<String>)

    val SETTINGS: List<SettingEntry> = listOf(
        SettingEntry("Wi-Fi", "android.settings.WIFI_SETTINGS", listOf("wifi", "wi-fi", "ワイファイ", "ウィフィ", "ウィーフィー", "無線lan", "ネットワーク")),
        SettingEntry("Bluetooth", "android.settings.BLUETOOTH_SETTINGS", listOf("bluetooth", "ブルートゥース", "ブルツース", "イヤホン", "接続")),
        SettingEntry("機内モード", "android.settings.AIRPLANE_MODE_SETTINGS", listOf("機内", "airplane", "フライト")),
        SettingEntry("画面（明るさ・スリープ）", "android.settings.DISPLAY_SETTINGS", listOf("画面", "明るさ", "display", "スリープ", "文字サイズ", "ダークモード")),
        SettingEntry("音（音量・通知音）", "android.settings.SOUND_SETTINGS", listOf("音", "音量", "サウンド", "sound", "volume", "着信音", "マナー")),
        SettingEntry("通知", "android.settings.ALL_APPS_NOTIFICATION_SETTINGS", listOf("通知", "notification")),
        SettingEntry("バッテリー", "android.intent.action.POWER_USAGE_SUMMARY", listOf("バッテリー", "電池", "battery", "省電力")),
        SettingEntry("ストレージ", "android.settings.INTERNAL_STORAGE_SETTINGS", listOf("ストレージ", "容量", "storage")),
        SettingEntry("アプリ", "android.settings.APPLICATION_SETTINGS", listOf("アプリ設定", "アプリ管理", "applications")),
        SettingEntry("位置情報", "android.settings.LOCATION_SOURCE_SETTINGS", listOf("位置", "gps", "location")),
        SettingEntry("ユーザー補助", "android.settings.ACCESSIBILITY_SETTINGS", listOf("ユーザー補助", "アクセシビリティ", "accessibility", "拡大")),
        SettingEntry("日付と時刻", "android.settings.DATE_SETTINGS", listOf("日付", "時刻", "時間設定", "date", "timezone")),
        SettingEntry("言語", "android.settings.LOCALE_SETTINGS", listOf("言語", "language", "locale")),
        SettingEntry("キーボード", "android.settings.INPUT_METHOD_SETTINGS", listOf("キーボード", "入力", "keyboard", "ime")),
        SettingEntry("ホームアプリ", "android.settings.HOME_SETTINGS", listOf("ホームアプリ", "ランチャー", "launcher", "既定のホーム")),
        SettingEntry("セキュリティ", "android.settings.SECURITY_SETTINGS", listOf("セキュリティ", "指紋", "画面ロック", "security")),
        SettingEntry("プライバシー", "android.settings.PRIVACY_SETTINGS", listOf("プライバシー", "privacy")),
        SettingEntry("開発者向けオプション", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS", listOf("開発者", "developer", "usbデバッグ", "adb")),
        SettingEntry("端末情報", "android.settings.DEVICE_INFO_SETTINGS", listOf("端末情報", "バージョン", "about", "シリアル")),
        SettingEntry("設定", "android.settings.SETTINGS", listOf("設定", "settings")),
    )

    /**
     * 打った語に合う設定を、合いの強い順に。**二字以上**から答える
     * （一字では「音」「画」のように当たりすぎて、アプリの探索を邪魔する）。
     * 題か別名の**先頭**が一致すれば強く、途中に含むだけなら弱く数える。
     */
    fun settings(raw: String, limit: Int = 3): List<SettingEntry> {
        // 平仮名は片仮名へ寄せる（日本語入力のまま「うぃふぃ」と打っても当たる）。
        val q = Reading.normalize(fold(raw))
        if (q.length < 2) return emptyList()
        return SETTINGS.mapNotNull { entry ->
            val names = (listOf(entry.title) + entry.keys).map { Reading.normalize(it) }
            val score = names.maxOf { name ->
                when {
                    name == q -> 100
                    name.startsWith(q) -> 80
                    // 打った語が別名を含む（「wifiの設定」）。短い別名が偶然含まれないよう三字以上のみ。
                    name.length >= 3 && q.contains(name) -> 60
                    q.length >= 3 && name.contains(q) -> 40
                    else -> 0
                }
            }
            if (score > 0) entry to score else null
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    // ── ウェブ検索 ─────────────────────────────────────────────

    fun webSearchUrl(raw: String): String =
        "https://www.google.com/search?q=" + URLEncoder.encode(raw.trim(), "UTF-8")
}

package com.yuma.observatorylauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.yuma.observatorylauncher.config.LayoutConfig
import com.yuma.observatorylauncher.ui.theme.ObservatoryColors
import com.yuma.observatorylauncher.ui.theme.ObservatoryDimens

/**
 * 編集の卓（2026/11/8 作り直し）。
 *
 * ## 直した問題
 * 以前は十二ほどの操作を**一列の札**として並べていた。何が「足す」で、何が「見え方」で、
 * どれが今オンなのかが札の字だけから読み取れず、「もっとわかりやすく」（本人）と言われた。
 *
 * ## 作り方
 * 1. **用途で四つに割る**——追加／見た目／ページ／履歴。一度に見える行は多くて六つ。
 * 2. **一行ごとに、題と一文の説明を置く。** 何が起こるかを押す前に読める。
 * 3. **切り替えは状態を右に出す。** 「オン／オフ」を、四角（塗り＝オン）と字の両方で示す。
 *    「アプリ名：表示」のような**状態が題に混ざる書き方をやめる**——題は変わらず、状態だけが変わる。
 * 4. **押し所は一行 56dp。** HIG の 44dp を超え、親指で外さない。
 */
@Composable
internal fun EditPanel(
    display: LayoutConfig.Display,
    generations: Int,
    pageCount: Int,
    commands: HomeCommands,
    /** 計器盤の節の題。選んで伏せる一覧に使う。 */
    dashboardSections: List<String> = Dashboard.sectionTitles(),
    /** 面の設定から開いたときだけ、編集モードの出入りを先頭に置く。 */
    editorMode: Boolean? = null,
    /** 面の設定から開いたときだけ、閉じる行を末尾に置く。 */
    closable: Boolean = false,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = EditTab.entries
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ObservatoryDimens.Gutter)
            .padding(top = 6.dp, bottom = 6.dp)
            .riseIn(),
    ) {
        if (editorMode != null) {
            PanelRow(
                title = if (editorMode) "編集モードを終える" else "編集モードに入る",
                note = if (editorMode) "並べ替えと削除を止めて、通常の画面へ戻る" else "アイコンを引いて並べ替え、押して操作できる",
                onClick = commands.toggleEditor,
            )
        }
        TabRow(tabs = tabs, selected = tab, onSelect = { tab = it })
        when (tabs[tab]) {
            EditTab.Add -> {
                PanelRow("情報を追加", "天気・予定・使用時間などの札をこのページに置く", onClick = commands.addInfo)
                PanelRow("ウィジェットを追加", "他のアプリのウィジェットをこのページに置く", onClick = commands.addWidget)
                PanelRow("サイト・HTMLを追加", "URL か端末内の HTML を、アプリと同じ並びに置く", onClick = commands.addSite)
                PanelRow("節を追加", "アプリをまとめる見出しをこのページに作る", onClick = commands.addSection)
            }
            EditTab.Look -> {
                PanelRow(
                    title = "アイコンの大きさ",
                    note = "押すたびに切り替わる",
                    value = "${display.iconSize}",
                    onClick = commands.cycleIconSize,
                )
                SwitchRow("アプリ名", "アイコンの下に名前を出す", display.showLabels, commands.toggleLabels)
                SwitchRow("単色のアイコン", "オフにするとアプリ本来の色で出す", display.monoIcons, commands.toggleIconTone)
                SwitchRow("ホームの予定", "ホームに次の予定を出す（予定の行の長押しでも切り替わる）", display.showAgenda, commands.toggleAgenda)
            }
            EditTab.Pages -> {
                PanelRow("ページを追加", "ホームの横に空のページを一枚足す", onClick = commands.addPage)
                if (pageCount > 1) {
                    PanelRow("このページを削除", "中身は前のページへ移るので、消えない", onClick = commands.removePage)
                }
                SwitchRow(
                    "ダッシュボード",
                    "ホームの左にある、天気や使用時間を読む面",
                    display.showDashboard,
                    commands.toggleDashboard,
                )
                if (display.showDashboard) {
                    // 面に出す節を選ぶ。使わない節は伏せられる——「空」だけを残す、といった使い方。
                    // 九つを一行ずつ並べると縦に伸びるので、折り返す札にする。
                    ObservatoryText(
                        text = "面に出す節（押して切り替え）",
                        color = ObservatoryColors.Faint,
                        size = ObservatoryType.Label,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                    SectionChips(
                        titles = dashboardSections,
                        hidden = display.hiddenDashboardSections,
                        onToggle = commands.toggleDashboardSection,
                    )
                }
                SwitchRow(
                    "音楽",
                    "ホームの右にある、再生中の曲を操作する面",
                    display.showMusic,
                    commands.toggleMusic,
                )
            }
            EditTab.History -> {
                if (generations > 0) {
                    PanelRow("元に戻す", "直前の変更を取り消す（あと ${generations} 回）", onClick = commands.rollback)
                } else {
                    PanelRow("元に戻す", "戻せる変更はまだ無い", enabled = false, onClick = {})
                }
                PanelRow("控えを書き出す", "今の配置を一つのファイルに保存する", onClick = commands.exportBackup)
                PanelRow("控えから戻す", "保存した配置を読み込む", onClick = commands.importBackup)
            }
        }
        if (closable) {
            PanelRow("閉じる", null, onClick = commands.close)
        }
    }
}

internal enum class EditTab(val label: String) {
    Add("追加"),
    Look("見た目"),
    Pages("ページ"),
    History("履歴"),
}

/** 四つの見出し。選んだものに燠火の下線を引く（面は塗らない）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabRow(tabs: List<EditTab>, selected: Int, onSelect: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth()) {
        tabs.forEachIndexed { index, tab ->
            val interaction = remember(index) { MutableInteractionSource() }
            val on = index == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ObservatoryDimens.Row)
                    .semantics { this.selected = on }
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = PressIndication.Row,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                ObservatoryText(
                    text = tab.label,
                    color = if (on) ObservatoryColors.Paper else ObservatoryColors.Muted,
                    size = ObservatoryType.Body,
                    tracking = 0.08f,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(2.dp)
                        .background(if (on) ObservatoryColors.Ember else androidx.compose.ui.graphics.Color.Transparent),
                )
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ObservatoryDimens.Hairline)
            .background(ObservatoryColors.Line),
    )
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SectionChips(titles: List<String>, hidden: Set<String>, onToggle: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        titles.forEach { title ->
            val on = title !in hidden
            val interaction = remember(title) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .padding(end = 8.dp, bottom = 8.dp)
                    .heightIn(min = 44.dp)
                    .semantics(mergeDescendants = true) { stateDescription = if (on) "オン" else "オフ" }
                    .border(
                        ObservatoryDimens.Hairline,
                        if (on) ObservatoryColors.Ember else ObservatoryColors.LineStrong,
                    )
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = PressIndication.Row,
                        role = Role.Switch,
                        onClick = { onToggle(title) },
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .then(
                            if (on) Modifier.background(ObservatoryColors.Ember)
                            else Modifier.border(ObservatoryDimens.Hairline, ObservatoryColors.LineStrong)
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                ObservatoryText(
                    text = title,
                    color = if (on) ObservatoryColors.Paper else ObservatoryColors.Faint,
                    size = ObservatoryType.Note,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    note: String?,
    on: Boolean,
    onClick: () -> Unit,
    indent: Boolean = false,
) {
    PanelRow(
        title = title,
        note = note,
        state = on,
        onClick = onClick,
        indent = indent,
    )
}

/**
 * 一行。左に題と説明、右に状態（切り替えなら四角とオン／オフ、値なら値）。
 * [state] が null なら切り替えではなく、押すと何かが起こる行。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelRow(
    title: String,
    note: String?,
    onClick: () -> Unit,
    state: Boolean? = null,
    value: String? = null,
    enabled: Boolean = true,
    indent: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val stateText = when (state) {
        true -> "オン"
        false -> "オフ"
        null -> null
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics(mergeDescendants = true) {
                    if (stateText != null) stateDescription = stateText
                }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = PressIndication.Row,
                    enabled = enabled,
                    role = if (state != null) Role.Switch else Role.Button,
                    onClick = onClick,
                )
                .padding(start = if (indent) 20.dp else 0.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ObservatoryText(
                    text = title,
                    color = if (enabled) ObservatoryColors.Paper else ObservatoryColors.Ghost,
                    size = if (indent) ObservatoryType.Note else ObservatoryType.Body,
                )
                if (note != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    ObservatoryText(
                        text = note,
                        color = ObservatoryColors.Faint,
                        size = ObservatoryType.Label,
                        maxLines = 2,
                    )
                }
            }
            if (state != null) {
                Spacer(modifier = Modifier.width(12.dp))
                ObservatoryText(
                    text = stateText.orEmpty(),
                    color = if (state) ObservatoryColors.EmberText else ObservatoryColors.Faint,
                    size = ObservatoryType.Note,
                    mono = true,
                )
                Spacer(modifier = Modifier.width(10.dp))
                // 塗り＝オン、枠だけ＝オフ。字を読まなくても状態が分かる。
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .then(
                            if (state) {
                                Modifier.background(ObservatoryColors.Ember)
                            } else {
                                Modifier.border(ObservatoryDimens.Hairline, ObservatoryColors.LineStrong)
                            }
                        ),
                )
            } else if (value != null) {
                Spacer(modifier = Modifier.width(12.dp))
                ObservatoryText(
                    text = value,
                    color = ObservatoryColors.EmberText,
                    size = ObservatoryType.Body,
                    mono = true,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ObservatoryDimens.Hairline)
                .background(ObservatoryColors.Line.copy(alpha = 0.18f)),
        )
    }
}

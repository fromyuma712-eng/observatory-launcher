package com.yuma.observatorylauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yuma.observatorylauncher.ui.theme.ObservatoryColors
import com.yuma.observatorylauncher.ui.theme.ObservatoryDimens

/**
 * 検索行が返す「答え」の一行（計算・換算・URL・設定・ウェブ検索）。2026/11/8。
 *
 * アプリの行（[AppRow]）と**同じ位置・同じ円**に置く。並べたとき、答えもひとつの項目として読める。
 * 左の円には種類を一字で示す（＝ 計算／⇄ 換算／↗ 開く／⚙ 設定／⌕ ウェブ）。像は作らない。
 */
internal data class SpotAnswer(
    val key: String,
    /** 円の中の一字。 */
    val glyph: String,
    val title: String,
    val detail: String? = null,
    /** 題を大きな数値として出すか（計算・換算の結果）。 */
    val value: Boolean = false,
    val run: () -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AnswerRow(answer: SpotAnswer, iconSize: Int) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .combinedClickable(
                interactionSource = interaction,
                indication = PressIndication.Row,
                role = Role.Button,
                onClick = answer.run,
            )
            .padding(horizontal = ObservatoryDimens.Gutter, vertical = 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(iconSize.dp)
                .border(ObservatoryDimens.Hairline, ObservatoryColors.LineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ObservatoryText(
                text = answer.glyph,
                color = ObservatoryColors.Paper,
                size = ObservatoryType.Body,
                center = true,
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            ObservatoryText(
                text = answer.title,
                color = ObservatoryColors.Paper,
                size = if (answer.value) ObservatoryType.Value else ObservatoryType.Body,
                mono = answer.value,
            )
            if (answer.detail != null) {
                ObservatoryText(
                    text = answer.detail,
                    color = ObservatoryColors.Faint,
                    size = ObservatoryType.Label,
                    maxLines = 2,
                )
            }
        }
    }
}

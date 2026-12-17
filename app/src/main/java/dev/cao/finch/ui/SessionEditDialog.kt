package dev.cao.finch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import dev.cao.finch.TimeFormatter
import dev.cao.finch.data.PlaySession
import dev.cao.finch.data.SessionNote
import dev.cao.finch.ui.design.FinchDialog
import dev.cao.finch.ui.design.FinchIconButton
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchTextField
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 会话编辑框（详情页与记录页共用）：
 * 日期 + 开始/结束输入 + 备注（v0.19.1）；结束早于开始按跨夜自动 +1 天；
 * 解析失败在框内给出提示，不提交。
 */
@Composable
internal fun SessionEditDialog(
    session: PlaySession,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (start: LocalDateTime, end: LocalDateTime, note: String?) -> Unit,
) {
    val dateFmt = TimeFormatter.DATE_YMD
    val timeFmt = TimeFormatter.TIME_HM
    var dateField by remember(session.id) { mutableStateOf(session.startTime.format(dateFmt)) }
    var startField by remember(session.id) { mutableStateOf(session.startTime.format(timeFmt)) }
    var endField by remember(session.id) {
        mutableStateOf(session.endTime?.format(timeFmt) ?: session.startTime.format(timeFmt))
    }
    var note by remember(session.id) { mutableStateOf(session.note.orEmpty()) }
    var parseError by remember(session.id) { mutableStateOf<String?>(null) }
    FinchDialog(
        title = "编辑记录",
        subtitle = "结束时间早于开始时间会按跨夜处理。",
        onDismiss = onDismiss,
        confirmLabel = "保存",
        scrollable = true,
        onConfirm = {
            try {
                val date = LocalDate.parse(dateField.trim(), dateFmt)
                val start = LocalTime.parse(startField.trim(), timeFmt)
                val end = LocalTime.parse(endField.trim(), timeFmt)
                var s = LocalDateTime.of(date, start)
                var e = LocalDateTime.of(date, end)
                if (e.isBefore(s)) e = e.plusDays(1) // 跨夜
                parseError = null
                onConfirm(s, e, SessionNote.normalize(note))
            } catch (_: java.time.format.DateTimeParseException) {
                parseError = "日期/时间格式不对，请检查后重试（日期示例：2026-12-16，时间示例：21:30）"
            }
        },
    ) {
        SessionTimeFields(
            dateField = dateField, onDateChange = { dateField = it; parseError = null },
            startField = startField, onStartChange = { startField = it; parseError = null },
            endField = endField, onEndChange = { endField = it; parseError = null },
        )
        Spacer(Modifier.height(FinchSpace.md))
        FinchTextField(
            value = note,
            onValueChange = { note = it.take(SessionNote.MAX_LENGTH) },
            label = "备注",
            placeholder = "这次玩到哪了？比如「打完第三章 BOSS」",
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            minLines = 2,
            maxLines = 4,
        )
        val shownError = parseError ?: error
        if (shownError != null) {
            Column(Modifier.padding(top = FinchSpace.sm)) {
                Text(shownError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** 单条游玩记录：起止时间 + 时长（扣暂停） + 备注 + 编辑 + 删除（详情页列表用） */
@Composable
internal fun SessionRow(s: PlaySession, onDelete: () -> Unit, onEdit: () -> Unit) {
    val end = s.endTime ?: return
    val fmt = TimeFormatter.DATE_MD_HM
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = FinchSpace.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${s.startTime.format(fmt)} – ${end.format(fmt)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "时长 ${TimeFormatter.hoursMinutes(Duration.ofMillis(s.effectiveMillis()))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (s.note != null) {
                Text(
                    s.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FinchSpace.xxs), verticalAlignment = Alignment.CenterVertically) {
            FinchIconButton(
                icon = Icons.Filled.Edit,
                contentDescription = "编辑这条记录",
                onClick = onEdit,
                ghost = true,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FinchIconButton(
                icon = Icons.Filled.Delete,
                contentDescription = "删除记录",
                onClick = onDelete,
                ghost = true,
                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
            )
        }
    }
}

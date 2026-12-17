package dev.cao.finch.ui.gamedetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.cao.finch.TimeFormatter
import dev.cao.finch.ui.FinchViewModel
import dev.cao.finch.ui.fetchHltbTimes
import dev.cao.finch.ui.design.FinchButton
import dev.cao.finch.ui.design.FinchButtonVariant
import dev.cao.finch.ui.design.FinchCard
import dev.cao.finch.ui.design.FinchProgressBar
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchTextField
import java.time.Duration
import java.util.Locale
import kotlin.math.roundToLong

/** HLTB 点开自动获取的状态机：只在无三围时触发一次 */
internal enum class HltbAuto { IDLE, LOADING, DONE, FAILED, OFF }

/** 分钟 → 小时输入框文本（如 405 分钟 → "6.75"）；0 显示空串 */
internal fun formatHltbHours(minutes: Long): String {
    if (minutes <= 0L) return ""
    return String.format(Locale.US, "%.3f", minutes / 60.0).trimEnd('0').trimEnd('.')
}

/** 小时输入过滤：只留数字与一个小数点，最多 4 位整数、2 位小数 */
internal fun filterHltbHoursInput(raw: String): String {
    val cleaned = raw.filter { it.isDigit() || it == '.' }
    if (cleaned.isEmpty()) return ""
    val dot = cleaned.indexOf('.')
    if (dot < 0) return cleaned.take(4)
    val whole = cleaned.substring(0, dot).take(4)
    val fraction = cleaned.substring(dot + 1).filter { it.isDigit() }.take(2)
    return "$whole.$fraction"
}

/** 小数小时 → 分钟（四舍五入）；空串/非法/不大于 0 返回 null */
internal fun parseHltbHoursToMinutes(text: String): Long? {
    val hours = text.trim().trimEnd('.').takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: return null
    if (!hours.isFinite() || hours <= 0.0) return null
    return (hours * 60.0).roundToLong().takeIf { it > 0L }
}

/** HLTB 手动贴链接 + 获取按钮 + 结果文案（HltbProgressCard / HltbEmptyRow 两处编辑块共用） */
@Composable
internal fun HltbFetchSection(
    hltbInput: String,
    onInputChange: (String) -> Unit,
    label: String,
    fetching: Boolean,
    fetchMsg: String?,
    onFetch: () -> Unit,
) {
    FinchTextField(
        value = hltbInput,
        onValueChange = onInputChange,
        label = label,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(FinchSpace.sm))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm)) {
        FinchButton(
            text = if (fetching) "获取中…" else "从 HLTB 获取",
            variant = FinchButtonVariant.Glass,
            loading = fetching,
            onClick = onFetch,
        )
        if (fetchMsg != null) {
            Text(
                fetchMsg,
                style = MaterialTheme.typography.labelSmall,
                color = if (fetchMsg == "已更新") MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 通关进度条（三段）：已玩 Xh / 主线 Yh（Z%），支线/全收集参考行；可改参考，可自动从 HLTB 获取 */
@Composable
internal fun HltbProgressCard(
    playedMin: Long,
    hltbMin: Long,
    hltbExtraMin: Long?,
    hltb100Min: Long?,
    completed: Boolean,
    viewModel: FinchViewModel,
    gameId: Long,
    onEdit: (Long?) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var field by remember(hltbMin) { mutableStateOf(formatHltbHours(hltbMin)) }
    var hltbInput by remember { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }
    var fetchMsg by remember { mutableStateOf<String?>(null) }
    val hltbOnlineEnabled = viewModel.settings.hltbOnlineEnabled
    val fieldValid = field.isBlank() || parseHltbHoursToMinutes(field) != null
    val frac = dev.cao.finch.data.progressFraction(playedMin, hltbMin)
    // 通关状态只认手动勾选：已玩到达主线参考 ≠ 真的通关（云同步累计一到参考就标「已通关」是错的）
    val reached = playedMin >= hltbMin
    val done = completed

    FinchCard(
        title = "通关进度",
        icon = Icons.Filled.Route,
        titleExtra = if (done) "已通关" else "${(frac * 100).toInt()}%",
        contentPadding = androidx.compose.foundation.layout.PaddingValues(FinchSpace.xl, FinchSpace.lg),
        action = {
            FinchButton(
                text = if (editing) "收起" else "改参考",
                variant = FinchButtonVariant.Ghost,
                onClick = { editing = !editing },
            )
        },
    ) {
        FinchProgressBar(
            progress = if (done) 1f else frac.coerceAtLeast(0.02f),
            color = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(FinchSpace.sm))
        Text(
            if (done) "已通关，本参考已封顶 ✓"
            else "已玩 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(playedMin))} / " +
                "主线约 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(hltbMin))}" +
                "（${(frac * 100).toInt()}%）",
            style = MaterialTheme.typography.bodyMedium,
        )
        // v0.27：进度条到 100% 就封顶了，看不出「玩过头多少」或者「还差多少」。
        // HLTB 的参考时长是玩家众数不是上限，玩得比它久很常见，所以把差值单独说清楚。
        if (!done) {
            val overrun = dev.cao.finch.data.mainOverrunMin(playedMin, hltbMin)
            val remaining = dev.cao.finch.data.mainRemainingMin(playedMin, hltbMin)
            Spacer(Modifier.height(FinchSpace.xxs))
            Text(
                if (overrun > 0) {
                    "已超出主线参考 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(overrun))}"
                } else {
                    "还差 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(remaining))} 到主线参考"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (overrun > 0) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 超出时顺带给个「按支线/全收集还要多久」的锚点，避免只有一个「超了」的坏消息
            val next = listOfNotNull(
                hltbExtraMin?.takeIf { it > 0 },
                hltb100Min?.takeIf { it > 0 },
            ).firstOrNull { it > playedMin }
            if (overrun > 0 && next != null) {
                Spacer(Modifier.height(FinchSpace.xxs))
                Text(
                    "离${if (next == hltbExtraMin) "支线" else "全收集"}参考还有 " +
                        TimeFormatter.hoursMinutes(Duration.ofMinutes(next - playedMin)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!done && reached) {
            Spacer(Modifier.height(FinchSpace.xxs))
            Text(
                "是否通关以你的勾选为准",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if ((hltbExtraMin ?: 0) > 0 || (hltb100Min ?: 0) > 0) {
            Spacer(Modifier.height(FinchSpace.xxs))
            Text(
                buildString {
                    hltbExtraMin?.takeIf { it > 0 }?.let {
                        append("支线约 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(it))}")
                    }
                    hltb100Min?.takeIf { it > 0 }?.let {
                        if (isNotEmpty()) append(" · ")
                        append("全收集约 ${TimeFormatter.hoursMinutes(Duration.ofMinutes(it))}")
                    }
                    append("（HLTB）")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(FinchSpace.xs))
        Text(
            "参考时长可手动填，或走 HLTB 中转自动获取（第三方服务，只发游戏名）；清空则隐藏本卡",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (editing) {
            Spacer(Modifier.height(FinchSpace.md))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm)) {
                FinchTextField(
                    value = field,
                    onValueChange = { field = filterHltbHoursInput(it) },
                    label = "主线小时数（可填小数，如 40.5）",
                    modifier = Modifier.weight(1f),
                )
                FinchButton(
                    text = "保存",
                    variant = FinchButtonVariant.Primary,
                    enabled = fieldValid,
                    onClick = {
                        onEdit(parseHltbHoursToMinutes(field))
                        editing = false
                    },
                )
                FinchButton(
                    text = "清除",
                    variant = FinchButtonVariant.Ghost,
                    onClick = {
                        onEdit(null)
                        editing = false
                    },
                )
            }
            Spacer(Modifier.height(FinchSpace.md))
            if (!hltbOnlineEnabled) {
                Text(
                    "自动联网获取已在设置里关闭；可手动填写小时数，或粘贴 HLTB 链接手动获取",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(FinchSpace.sm))
            }
            HltbFetchSection(
                hltbInput = hltbInput,
                onInputChange = { hltbInput = it; fetchMsg = null },
                label = if (hltbOnlineEnabled) {
                    "HLTB 链接或 id（可选，自动搜不到时贴）"
                } else {
                    "HLTB 链接或 id（粘贴后手动获取）"
                },
                fetching = fetching,
                fetchMsg = fetchMsg,
                onFetch = {
                    if (!hltbOnlineEnabled && hltbInput.isBlank()) {
                        // 关闭自动获取后不允许空手发起网络请求；贴了链接才走手动指定查询
                        fetchMsg = "请先粘贴 HLTB 链接，或直接手动填写小时数"
                    } else {
                        fetching = true
                        fetchMsg = null
                        viewModel.fetchHltbTimes(gameId, hltbInput.ifBlank { null }) { r ->
                            fetching = false
                            fetchMsg = if (r.isSuccess) "已更新"
                            else (r.exceptionOrNull()?.message ?: "没抓到")
                        }
                    }
                },
            )
        }
    }
}

/** 无参考时长时的入口：自动获取状态 + 手动贴 / 手动填 */
@Composable
internal fun HltbEmptyRow(
    viewModel: FinchViewModel,
    gameId: Long,
    autoState: HltbAuto,
    failReason: String?,
    onRetry: () -> Unit,
    onSave: (Long?) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf("") }
    var hltbInput by remember { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }
    var fetchMsg by remember { mutableStateOf<String?>(null) }
    val fieldValid = field.isBlank() || parseHltbHoursToMinutes(field) != null

    FinchCard(
        title = "通关进度",
        icon = Icons.Filled.Route,
        titleExtra = when (autoState) {
            HltbAuto.LOADING -> "正在从 HLTB 获取…"
            HltbAuto.FAILED -> "自动获取失败"
            HltbAuto.OFF -> "联网获取已关闭"
            else -> "未设参考时长"
        },
        action = {
            if (autoState == HltbAuto.FAILED) {
                FinchButton(text = "重试", variant = FinchButtonVariant.Ghost, onClick = {
                    fetchMsg = null
                    onRetry()
                })
            }
            FinchButton(
                text = if (editing) "收起" else "设置",
                variant = FinchButtonVariant.Ghost,
                onClick = { editing = !editing },
            )
        },
    ) {
        if (autoState == HltbAuto.OFF) {
            Text(
                "已关闭联网获取，可手动填写小时数，或粘贴 HLTB 链接手动获取",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (autoState == HltbAuto.FAILED && fetchMsg == null) {
            Text(
                failReason ?: "自动获取失败（点设置手动贴 HLTB 链接，或手动填小时数）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Text(
                "从 HLTB 自动获取主线参考时长，或手动填写。设置后这里会显示进度条。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (editing) {
            Spacer(Modifier.height(FinchSpace.md))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm)) {
                FinchTextField(
                    value = field,
                    onValueChange = { field = filterHltbHoursInput(it) },
                    label = "主线小时数（如 40 或 40.5）",
                    modifier = Modifier.weight(1f),
                )
                FinchButton(
                    text = "保存",
                    variant = FinchButtonVariant.Primary,
                    enabled = fieldValid,
                    onClick = {
                        onSave(parseHltbHoursToMinutes(field))
                        editing = false
                    },
                )
            }
            Spacer(Modifier.height(FinchSpace.md))
            HltbFetchSection(
                hltbInput = hltbInput,
                onInputChange = { hltbInput = it; fetchMsg = null },
                label = if (autoState == HltbAuto.OFF) {
                    "或粘贴 HLTB 链接手动获取"
                } else {
                    "或贴 HLTB 链接自动填三围"
                },
                fetching = fetching,
                fetchMsg = fetchMsg,
                onFetch = {
                    if (autoState == HltbAuto.OFF && hltbInput.isBlank()) {
                        fetchMsg = "请先粘贴 HLTB 链接，或手动填写小时数"
                    } else {
                        fetching = true
                        fetchMsg = null
                        viewModel.fetchHltbTimes(gameId, hltbInput.ifBlank { null }) { r ->
                            fetching = false
                            if (r.isSuccess) {
                                fetchMsg = "已更新"
                                editing = false
                            } else {
                                fetchMsg = r.exceptionOrNull()?.message ?: "没抓到"
                            }
                        }
                    }
                },
            )
        }
    }
}

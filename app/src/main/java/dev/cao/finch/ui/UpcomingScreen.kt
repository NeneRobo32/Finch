package dev.cao.finch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.cao.finch.R
import dev.cao.finch.data.GameRepository
import dev.cao.finch.data.Platform
import dev.cao.finch.ui.design.FinchBadge
import dev.cao.finch.ui.design.FinchButton
import dev.cao.finch.ui.design.FinchButtonVariant
import dev.cao.finch.ui.design.FinchChip
import dev.cao.finch.ui.design.FinchEmptyState
import dev.cao.finch.ui.design.FinchEnterScope
import dev.cao.finch.ui.design.FinchHeader
import dev.cao.finch.ui.design.FinchIconButton
import dev.cao.finch.ui.design.FinchLoading
import dev.cao.finch.ui.design.FinchSectionTitle
import dev.cao.finch.ui.design.FinchSheet
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchTextField
import dev.cao.finch.ui.design.GlassStyle
import dev.cao.finch.ui.design.GlassSurface
import dev.cao.finch.ui.design.finchEnter
import dev.cao.finch.ui.theme.FinchShapes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 发售日程页（v0.29.1 卡片重排）：
 * 页头（愿望单 / 搜索 / 刷新）→ 数据源胶囊 → 搜索框（点放大镜才展开）→ 分组大卡片。
 *
 * 愿望单不再是底部 tab，而是本页的子视图：点页头的星标进列表，左上角箭头或系统返回键回到日程。
 * 审查 B5：原来的「愿望单」入口条是列表第 0 项，一滚动就跟着走掉；改成页头按钮后常驻，
 * 顺带省掉一行约 44dp 的高度。
 */
@Composable
fun UpcomingScreen(upcomingViewModel: UpcomingViewModel = viewModel()) {
    // 愿望单子视图开关。用 rememberSaveable 保存，旋转屏幕后还停在愿望单里
    var showWishlist by rememberSaveable { mutableStateOf(false) }

    if (showWishlist) {
        BackHandler { showWishlist = false }
        WishlistPane(
            upcomingViewModel = upcomingViewModel,
            onBack = { showWishlist = false },
        )
        return
    }

    val state by upcomingViewModel.state.collectAsState()
    val scheme = MaterialTheme.colorScheme
    var platformPickerFor by remember { mutableStateOf<UpcomingViewModel.UpcomingEntry?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val source by upcomingViewModel.source.collectAsState()
    val followKeys by upcomingViewModel.followKeys.collectAsState()
    val follows by upcomingViewModel.follows.collectAsState()
    // 审查 B2：搜索框默认收起（占 56dp 却大多数时候空着），点页头放大镜才展开
    var searchOpen by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = FinchSpace.screen),
    ) {
        Spacer(Modifier.height(FinchSpace.sm))
        FinchHeader(
            title = "发售日程",
            subtitle = "PSN 港服 / 游民星空 / eShop，切换后查看当前源",
            actions = {
                // 审查 B5：愿望单入口从列表第 0 项挪到页头，不再随列表滚走；
                // 它原先占掉一整行卡片高度，现在只是一个图标 + 计数角标。
                Box {
                    FinchIconButton(
                        icon = if (follows.isEmpty()) Icons.Filled.StarBorder else Icons.Filled.Star,
                        contentDescription = if (follows.isEmpty()) "愿望单" else "愿望单（${follows.size} 款在关注）",
                        onClick = { showWishlist = true },
                        tint = if (follows.isEmpty()) scheme.onSurface else scheme.primary,
                    )
                    if (follows.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 2.dp, end = 2.dp)
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(scheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (follows.size > 9) "9+" else "${follows.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onPrimary,
                            )
                        }
                    }
                }
                FinchIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = if (searchOpen) "收起搜索" else "搜索日程",
                    onClick = { searchOpen = !searchOpen },
                )
                FinchIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "刷新日程",
                    onClick = { upcomingViewModel.refresh() },
                )
            },
        )
        Spacer(Modifier.height(FinchSpace.md))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
        ) {
            UpcomingViewModel.Source.entries.forEach { s ->
                FinchChip(
                    label = s.label,
                    selected = source == s,
                    onClick = { upcomingViewModel.setSource(s) },
                )
            }
        }
        Spacer(Modifier.height(FinchSpace.sm))
        // 有搜索词时强制显示输入框，免得清空后条件还在却看不到输入框
        if (searchOpen || query.isNotBlank()) {
            FinchTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "在${source.label}中搜索…",
                leadingIcon = Icons.Filled.Search,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(FinchSpace.md))

        // 审查 C2：日程页也支持下拉刷新（和主页一致），不必再伸到右上角找刷新按钮
        val refreshing by upcomingViewModel.refreshing.collectAsState()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { upcomingViewModel.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            when (val s = state) {
                is UpcomingViewModel.LoadState.Idle,
                is UpcomingViewModel.LoadState.Loading -> {
                    FinchLoading(modifier = Modifier.fillMaxWidth().padding(top = FinchSpace.xxl))
                }

                is UpcomingViewModel.LoadState.Failed -> {
                    FinchEmptyState(
                        icon = Icons.Filled.Event,
                        title = "日程加载失败",
                        message = s.message,
                        actionLabel = "重试",
                        onAction = { upcomingViewModel.refresh() },
                        modifier = Modifier.padding(top = FinchSpace.sm),
                    )
                }

                is UpcomingViewModel.LoadState.Ready -> {
                    val q = query.trim().lowercase()
                    // 搜索时用全量（不过滤大作），否则在当前源的展示列表里找
                    val searchPool = if (q.isEmpty()) s.entries else s.allEntries
                    val filtered = if (q.isEmpty()) {
                        s.entries
                    } else {
                        searchPool.filter { e ->
                            e.name.lowercase().contains(q) || (e.nameCn?.lowercase()?.contains(q) == true)
                        }
                    }
                    val now = rememberCurrentDate()
                    val buckets = remember(filtered, now) {
                        filtered.groupBy { e ->
                            val d = e.date
                            when {
                                e.deal -> "deal"
                                d != null && !d.isAfter(now) -> "recent"
                                d != null && d.year == now.year -> "coming"
                                else -> "later"
                            }
                        }
                    }

                    // 首屏这批条目依次浮现；往下滚出来的不排队
                    FinchEnterScope {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(FinchSpace.md),
                        contentPadding = PaddingValues(
                            top = FinchSpace.xs,
                            bottom = FinchSpace.bottomBarClearance,
                        ),
                    ) {
                        // 审查 P0-A：缓存回落的价必须带上「这是哪天的价」。
                        // 原来失败就静默用缓存、界面上没有任何时间戳，等于把几周前的价说成现价。
                        if (s.staleAt != null) {
                            item(key = "stale_snapshot") {
                                StaleSnapshotNote(staleAt = s.staleAt)
                            }
                        }
                        if (s.refreshError != null) {
                            item(key = "refresh_error") {
                                Text(
                                    s.refreshError,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(FinchShapes.field)
                                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                                        .padding(horizontal = FinchSpace.md, vertical = FinchSpace.sm),
                                )
                            }
                        }
                        if (filtered.isEmpty() && q.isNotEmpty()) {
                            item(key = "no_match") {
                                FinchEmptyState(
                                    icon = Icons.Filled.Search,
                                    title = "没有匹配「$query」",
                                    message = "试试游戏名的英文原名，或换一个数据源。",
                                )
                            }
                        } else if (filtered.isEmpty() && s.entries.isEmpty()) {
                            item(key = "no_data") {
                                FinchEmptyState(
                                    icon = Icons.Filled.Event,
                                    title = "没有符合条件的发售信息",
                                    message = "数据来自 PSN 港服 / 游民星空 / eShop，点右上角刷新重试。",
                                    actionLabel = "刷新",
                                    onAction = { upcomingViewModel.refresh() },
                                )
                            }
                        }
                        // 审查 B3：已发售的排在最后 —— 用户开这一页是看「接下来要出什么」，
                        // 已经过期的信息不该占住首屏。
                        val groups = listOf(
                            "coming" to "本年度待发售",
                            "deal" to "正在打折",
                            "later" to "更远期",
                            "recent" to "本年度已发售",
                        )
                        for ((key, label) in groups) {
                            val items = buckets[key] ?: continue
                            item(key = "header_$key") {
                                val trailing = if (key == "deal") {
                                    items.firstNotNullOfOrNull { it.saleEndsAt }?.let { "至" + it.format(DATE_MD) }
                                } else {
                                    "${items.size} 款"
                                }
                                FinchSectionTitle(label, trailing = trailing)
                            }
                            items.forEach { entry ->
                                item(key = "entry_" + entry.source + ":" + (entry.bangumiId ?: entry.steamAppId ?: entry.productId ?: entry.name)) {
                                    UpcomingCard(
                                        entry = entry,
                                        followed = upcomingViewModel.followKeyOf(entry) in followKeys,
                                        onToggleFollow = { upcomingViewModel.toggleFollow(entry) },
                                        onAdd = {
                                            if (entry.platforms.isEmpty()) {
                                                platformPickerFor = entry
                                            } else {
                                                upcomingViewModel.addToLibrary(entry, emptySet()) {}
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    platformPickerFor?.let { entry ->
        PlatformPickerSheet(
            entryName = entry.name,
            onConfirm = { plats ->
                upcomingViewModel.addToLibrary(entry, plats) {}
                platformPickerFor = null
            },
            onDismiss = { platformPickerFor = null },
        )
    }
}

/**
 * 商店条目卡（日程页与愿望单共用同一套版式）。
 *
 * 紧凑版（v0.29.3）：左封面 62×82，中间标题/别名/元信息，右边一列价格 + 操作。
 *
 * 上一版把中间列写成与封面等高的固定高度、再单开一行放按钮，短标题时中间就空掉一大块，
 * 整张卡像三级台阶 —— 这才是「太空」的根源，不是配色问题。这一版整条链路都交给内容决定高度：
 * 封面缩小、中间列不再写死高度、操作并进右侧价格列、关注星标挪到按钮左边，
 * 卡片从 ~186dp 收到 ~120dp，一屏能多看到一款。
 */
@Composable
internal fun StoreEntryCard(
    name: String,
    nameCn: String?,
    coverUrl: String?,
    date: LocalDate?,
    releaseText: String?,
    platforms: Set<Platform>,
    priceText: String?,
    basePriceText: String?,
    discountText: String?,
    saleEnd: LocalDate?,
    pricePlaceholder: String? = null,
    followed: Boolean? = null,
    onToggleFollow: (() -> Unit)? = null,
    action: @Composable RowScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .finchEnter(),
        style = GlassStyle.Tile,
        shape = FinchShapes.card,
    ) {
        val largeFont = LocalDensity.current.fontScale > 1.3f
        if (largeFont) {
            // 大字号下右列会把标题挤成细缝：切成「封面+信息 / 价格+操作」两行。
            Column(
                Modifier.fillMaxWidth().padding(horizontal = FinchSpace.md, vertical = FinchSpace.sm),
                verticalArrangement = Arrangement.spacedBy(FinchSpace.sm),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    StoreEntryCover(coverUrl, name, scheme)
                    Spacer(Modifier.width(FinchSpace.md))
                    StoreEntryInfo(name, nameCn, date, releaseText, platforms, saleEnd, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        PriceColumn(priceText, basePriceText, discountText, pricePlaceholder)
                    }
                    if (onToggleFollow != null) {
                        FinchIconButton(
                            icon = if (followed == true) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = stringResource(
                                if (followed == true) R.string.a11y_unfollow else R.string.a11y_follow,
                            ),
                            onClick = onToggleFollow,
                            ghost = true,
                            tint = if (followed == true) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    action()
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = FinchSpace.md, vertical = FinchSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StoreEntryCover(coverUrl, name, scheme)
                Spacer(Modifier.width(FinchSpace.md))
                StoreEntryInfo(name, nameCn, date, releaseText, platforms, saleEnd, Modifier.weight(1f))
                Spacer(Modifier.width(FinchSpace.xs))
                val rightScale = LocalDensity.current.fontScale.coerceIn(1f, 1.45f)
                Column(
                    modifier = Modifier.widthIn(min = 92.dp * rightScale, max = 108.dp * rightScale),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PriceColumn(priceText, basePriceText, discountText, pricePlaceholder)
                    Spacer(Modifier.height(FinchSpace.xs))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onToggleFollow != null) {
                            FinchIconButton(
                                icon = if (followed == true) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = stringResource(
                                    if (followed == true) R.string.a11y_unfollow else R.string.a11y_follow,
                                ),
                                onClick = onToggleFollow,
                                ghost = true,
                                tint = if (followed == true) scheme.primary else scheme.onSurfaceVariant,
                            )
                        }
                        action()
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreEntryCover(coverUrl: String?, name: String, scheme: androidx.compose.material3.ColorScheme) {
    GameCover(
        url = coverUrl,
        contentDescription = stringResource(R.string.a11y_cover, name),
        modifier = Modifier.size(width = 62.dp, height = 82.dp).clip(FinchShapes.thumb),
        requestSize = 240,
        placeholder = {
            Box(
                modifier = Modifier.fillMaxSize().background(scheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Event, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        },
    )
}

@Composable
private fun StoreEntryInfo(
    name: String,
    nameCn: String?,
    date: LocalDate?,
    releaseText: String?,
    platforms: Set<Platform>,
    saleEnd: LocalDate?,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!nameCn.isNullOrBlank() && nameCn != name) {
            Text(
                nameCn,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(FinchSpace.xs))
        StoreMetaLine(date = date, releaseText = releaseText, platforms = platforms)
        if (saleEnd != null) {
            Text(
                saleEndText(saleEnd),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 日期徽章 / 发售文案 + 平台，一行内用「·」分隔，比竖着堆两行省一张卡的高度 */
@Composable
private fun StoreMetaLine(date: LocalDate?, releaseText: String?, platforms: Set<Platform>) {
    val scheme = MaterialTheme.colorScheme
    val now = LocalDate.now()
    val plats = platforms - Platform.Multi
    val platText = if (plats.isEmpty()) null else GameRepository.labelFor(plats)
    val hasDatePart = date != null || !releaseText.isNullOrBlank()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FinchSpace.xs),
    ) {
        when {
            date != null -> FinchBadge(
                releaseCountdownText(date, now),
                tint = if (isUrgent(date, now)) scheme.primary else scheme.onSurfaceVariant,
            )

            !releaseText.isNullOrBlank() -> Text(
                releaseText,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (platText != null) {
            if (hasDatePart) {
                Text(
                    "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
            Text(
                platText,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun UpcomingCard(
    entry: UpcomingViewModel.UpcomingEntry,
    followed: Boolean,
    onToggleFollow: () -> Unit,
    onAdd: () -> Unit,
) {
    StoreEntryCard(
        name = entry.name,
        nameCn = entry.nameCn,
        coverUrl = entry.coverUrl,
        date = entry.date,
        releaseText = entry.releaseText,
        platforms = entry.platforms,
        priceText = entry.priceText,
        basePriceText = entry.basePriceText,
        discountText = entry.discountText,
        saleEnd = if (entry.deal) entry.saleEndsAt else null,
        followed = followed,
        onToggleFollow = onToggleFollow,
        action = {
            if (entry.added) {
                FinchBadge("已在库")
            } else {
                // 不带图标：右列只有 100dp 出头，图标 + 文字会把按钮顶到折行
                FinchButton(
                    text = "入库",
                    variant = FinchButtonVariant.Glass,
                    compact = true,
                    onClick = onAdd,
                )
            }
        },
    )
}

/** 发售倒计时文案（日程卡与愿望单卡共用） */
internal fun releaseCountdownText(date: LocalDate, now: LocalDate): String {
    val days = ChronoUnit.DAYS.between(now, date)
    return when {
        days == 0L -> "今天发售"
        days == 1L -> "明天"
        days in 2L..30L -> "${days}天后"
        days < 0 -> date.format(DATE_MD) + " 已发售"
        else -> date.format(DATE_MD)
    }
}

/** 7 天内发售用主题色强调 */
internal fun isUrgent(date: LocalDate, now: LocalDate): Boolean =
    ChronoUnit.DAYS.between(now, date) in 0L..7L

/**
 * 右侧价格列：折扣角标在上、现价最大、划线原价垫底，全部右对齐。
 *
 * 现价用 headlineSmall（22sp）而不是标题字号，是因为「多少钱」是这张卡最该被一眼扫到的信息，
 * 比标题小一号就淹没在文字里了。宽度上限 96dp 是按港服条目卡的比例定的（价格约占卡片 1/4），
 * 更宽会把中间标题挤成一条缝；「HK$1,388.00」这种超长价格靠 autoSize 缩到放得下为止。
 */
@Composable
private fun PriceColumn(
    priceText: String?,
    basePriceText: String?,
    discountText: String?,
    placeholder: String?,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.widthIn(min = 56.dp, max = 96.dp),
        horizontalAlignment = Alignment.End,
    ) {
        if (priceText == null) {
            placeholder?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                )
            }
            return@Column
        }
        if (discountText != null) {
            // 审查 A2：折扣徽章是 11sp 小字，浅色主题下 primary 对比度不足，用 accentText
            FinchBadge(discountText)
            Spacer(Modifier.height(FinchSpace.xxs))
        }
        Text(
            priceText,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            // 价格是大字（>=22sp），primary 的 3.4:1 已满足 AA 大字标准，保持原来的醒目度
            color = if (discountText != null) scheme.primary else scheme.onSurface,
            maxLines = 1,
            textAlign = TextAlign.End,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 13.sp,
                maxFontSize = 22.sp,
                stepSize = 1.sp,
            ),
        )
        if (basePriceText != null) {
            Text(
                basePriceText,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun PlatformPickerSheet(
    entryName: String,
    onConfirm: (Set<Platform>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(setOf<Platform>()) }
    FinchSheet(
        title = "「$entryName」是什么平台？",
        subtitle = "可多选，选完加入游戏库。",
        onDismiss = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm)) {
            listOf(Platform.PC, Platform.SWITCH, Platform.PS).forEach { p ->
                FinchChip(
                    label = GameRepository.shortLabel(p),
                    selected = p in selected,
                    onClick = {
                        selected = if (p in selected) selected - p else selected + p
                    },
                )
            }
        }
        Spacer(Modifier.height(FinchSpace.xl))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            FinchButton(text = "取消", variant = FinchButtonVariant.Ghost, onClick = onDismiss)
            Spacer(Modifier.width(FinchSpace.sm))
            FinchButton(
                text = "加入游戏库",
                enabled = selected.isNotEmpty(),
                onClick = { onConfirm(selected) },
            )
        }
        Spacer(Modifier.height(FinchSpace.sm))
    }
}

private val DATE_MD: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")

/** 折扣截止文案（日程页与愿望单页共用口径） */
internal fun saleEndText(end: LocalDate): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), end)
    val dateText = end.format(DATE_MD)
    return when {
        days < 0 -> "优惠已结束"
        days == 0L -> "优惠今天结束"
        days == 1L -> "优惠明天结束（$dateText）"
        else -> "优惠至$dateText（还剩${days}天）"
    }
}

/**
 * 缓存快照提示条：联网失败、价格来自本地缓存时挂在列表顶部。
 *
 * 为什么必须存在：港服取数失败会静默回落上次缓存（`UpcomingViewModel.fetchPsnEntries`），
 * 而价格是会变的——不标时间就等于把几周前的价当现价展示。
 * 「离线 · 数据为 11月2日 21:30 的快照」是这条链路唯一诚实的说法。
 */
@Composable
private fun StaleSnapshotNote(staleAt: Long) {
    val scheme = MaterialTheme.colorScheme
    val label = remember(staleAt) { staleSnapshotLabel(staleAt, System.currentTimeMillis()) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FinchShapes.field)
            .background(scheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = FinchSpace.md, vertical = FinchSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(FinchSpace.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/**
 * 快照时间文案（纯函数，可单测）：
 * 有记录时间 → 「离线 · 数据为 M月d日 HH:mm 的快照」；
 * `staleAt <= 0`（老版本缓存没记时间）→ 只说「上次同步的快照」，绝不编一个时间出来。
 */
internal fun staleSnapshotLabel(staleAt: Long, nowMillis: Long): String {
    if (staleAt <= 0L) return "离线 · 价格来自上次同步的快照"
    val whenText = java.time.Instant.ofEpochMilli(staleAt)
        .atZone(java.time.ZoneId.systemDefault())
        .format(dev.cao.finch.TimeFormatter.DATE_MD_HM)
    return "离线 · 数据为 $whenText 的快照"
}

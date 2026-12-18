package dev.cao.finch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.cao.finch.data.CollectionCurrency
import dev.cao.finch.data.CollectionItem
import dev.cao.finch.data.CollectionPlatform
import dev.cao.finch.data.CollectionSortMode
import dev.cao.finch.data.Game
import dev.cao.finch.data.GameRepository
import dev.cao.finch.data.Platform
import dev.cao.finch.data.collectionPlatformCounts
import dev.cao.finch.data.collectionPriceInput
import dev.cao.finch.data.collectionTotals
import dev.cao.finch.data.filterAndSortCollection
import dev.cao.finch.data.formatCollectionPrice
import dev.cao.finch.data.normalizeCollectionDate
import dev.cao.finch.data.parseCollectionPriceMinor
import dev.cao.finch.data.priceText
import dev.cao.finch.ui.design.FinchBadge
import dev.cao.finch.ui.design.FinchButton
import dev.cao.finch.ui.design.FinchButtonVariant
import dev.cao.finch.ui.design.FinchCard
import dev.cao.finch.ui.design.FinchChip
import dev.cao.finch.ui.design.FinchConfirmDialog
import dev.cao.finch.ui.design.FinchDialog
import dev.cao.finch.ui.design.FinchDropdownItem
import dev.cao.finch.ui.design.FinchDropdownMenu
import dev.cao.finch.ui.design.FinchEmptyState
import dev.cao.finch.ui.design.FinchHeader
import dev.cao.finch.ui.design.FinchIconButton
import dev.cao.finch.ui.design.FinchSpace
import dev.cao.finch.ui.design.FinchTextField
import dev.cao.finch.ui.design.GlassStyle
import dev.cao.finch.ui.design.GlassSurface
import dev.cao.finch.ui.theme.FinchShapes
import dev.cao.finch.ui.theme.finchBundle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * 实体收藏（v0.33，入口在主页页头右上角，不占底栏）：
 * 陈列架（两列封面网格）→ 点卡片看详情 → 编辑 / 删除；添加与编辑共用一张表单。
 *
 * 口径（与产品约定一致）：
 * - 只有 NS1 / NS2 / PS4 / PS5 四档；不分地区、包装版本，不分实体版 / 数字版（收的就是实体）
 * - 没有心愿单、没有目录表、没有发售时间线、不联网
 * - 只读写 collection_items；与游戏库 games 只做可选软关联，不改进游戏数据
 */
@Composable
fun CollectionScreen(
    onBack: () -> Unit,
    viewModel: CollectionViewModel = viewModel(),
) {
    val items by viewModel.items.collectAsState()
    val games by viewModel.games.collectAsState()
    var platformFilter by rememberSaveable { mutableStateOf<CollectionPlatform?>(null) }
    var sortMode by rememberSaveable { mutableStateOf(CollectionSortMode.ADDED) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedUid by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editorUid by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteUid by rememberSaveable { mutableStateOf<String?>(null) }

    // 打开收藏页时再补一次同步（主页的自动同步可能还没跑完，或游戏库刚变化）
    LaunchedEffect(Unit) { viewModel.syncFromLibrary() }

    val selected = selectedUid?.let { uid -> items.firstOrNull { it.uid == uid } }
    val editing = editorUid?.let { uid -> items.firstOrNull { it.uid == uid } }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (selected != null) {
            BackHandler { selectedUid = null }
            CollectionDetail(
                item = selected,
                onBack = { selectedUid = null },
                onEdit = {
                    editorUid = selected.uid
                    editorOpen = true
                },
                onDelete = { pendingDeleteUid = selected.uid },
            )
        } else {
            BackHandler { onBack() }
            CollectionShelfView(
                items = items,
                platformFilter = platformFilter,
                onPlatformFilter = { platformFilter = it },
                sortMode = sortMode,
                onSort = { sortMode = it },
                query = query,
                onQuery = { query = it },
                onBack = onBack,
                onAdd = {
                    editorUid = null
                    editorOpen = true
                },
                onOpen = { selectedUid = it },
            )
        }
    }

    if (editorOpen) {
        CollectionEditorDialog(
            initial = editing,
            games = games,
            onDismiss = {
                editorOpen = false
                editorUid = null
            },
            onSave = { item ->
                if (editing == null) viewModel.add(item) else viewModel.update(item)
                editorOpen = false
                editorUid = null
            },
        )
    }

    pendingDeleteUid?.let { uid ->
        FinchConfirmDialog(
            title = "删除这件收藏？",
            message = "删除后无法恢复。游戏库里的计时记录不受影响。",
            confirmLabel = "删除",
            onConfirm = {
                viewModel.delete(uid)
                pendingDeleteUid = null
                if (selectedUid == uid) selectedUid = null
            },
            onDismiss = { pendingDeleteUid = null },
        )
    }
}

// ------------------------------------------------------------------ 陈列架

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionShelfView(
    items: List<CollectionItem>,
    platformFilter: CollectionPlatform?,
    onPlatformFilter: (CollectionPlatform?) -> Unit,
    sortMode: CollectionSortMode,
    onSort: (CollectionSortMode) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val shown = remember(items, platformFilter, query, sortMode) {
        filterAndSortCollection(items, platformFilter, query, sortMode)
    }
    val totals = remember(items) { collectionTotals(items) }
    val counts = remember(items) { collectionPlatformCounts(items) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = FinchSpace.screen),
    ) {
        Spacer(Modifier.height(FinchSpace.sm))
        FinchIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回主页",
            onClick = onBack,
            ghost = true,
        )
        FinchHeader(
            title = "收藏",
            modifier = Modifier.fillMaxWidth(),
            subtitle = if (items.isEmpty()) "我的实体游戏收藏" else "共 ${items.size} 件实体游戏",
            actions = {
                FinchButton(
                    text = "添加",
                    onClick = onAdd,
                    icon = Icons.Filled.Add,
                    compact = true,
                )
            },
        )
        Spacer(Modifier.height(FinchSpace.md))

        if (items.isEmpty()) {
            FinchEmptyState(
                icon = Icons.Filled.VideoLibrary,
                title = "收藏还是空的",
                message = "点右上角「添加」，把 NS1 / NS2 卡带、PS4 / PS5 光盘各记一条。",
                actionLabel = "添加第一件",
                onAction = onAdd,
                modifier = Modifier.padding(top = FinchSpace.sm),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FinchSpace.md),
                contentPadding = PaddingValues(top = FinchSpace.xs, bottom = FinchSpace.bottomBarClearance),
            ) {
                item(key = "summary") {
                    CollectionSummaryCard(
                        count = items.size,
                        counts = counts,
                        totals = totals,
                        platformFilter = platformFilter,
                        onPlatformFilter = onPlatformFilter,
                    )
                }
                item(key = "tools") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
                    ) {
                        FinchTextField(
                            value = query,
                            onValueChange = onQuery,
                            placeholder = "搜索收藏…",
                            leadingIcon = Icons.Filled.Search,
                            trailing = if (query.isNotBlank()) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(FinchShapes.pill)
                                            .clickable { onQuery("") },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "清除搜索",
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            FinchIconButton(
                                icon = Icons.Filled.SwapVert,
                                contentDescription = "排序：${sortMode.label}",
                                onClick = { sortMenuOpen = true },
                                ghost = true,
                            )
                            FinchDropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                            ) {
                                CollectionSortMode.entries.forEach { mode ->
                                    FinchDropdownItem(
                                        text = mode.label,
                                        onClick = {
                                            onSort(mode)
                                            sortMenuOpen = false
                                        },
                                        selected = mode == sortMode,
                                    )
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item(key = "nomatch") {
                        FinchEmptyState(
                            icon = Icons.Filled.Search,
                            title = "没有匹配的收藏",
                            message = "换个平台筛选，或清空搜索词再看看。",
                        )
                    }
                } else {
                    val rows = shown.chunked(2)
                    itemsIndexed(
                        items = rows,
                        key = { _, row -> "row_${row.first().uid}" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FinchSpace.md),
                        ) {
                            row.forEach { item ->
                                CollectionShelfCard(
                                    item = item,
                                    onClick = { onOpen(item.uid) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionSummaryCard(
    count: Int,
    counts: Map<CollectionPlatform, Int>,
    totals: String?,
    platformFilter: CollectionPlatform?,
    onPlatformFilter: (CollectionPlatform?) -> Unit,
) {
    FinchCard(animateIn = false) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(FinchSpace.xs))
            Text(
                text = "件实体收藏",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 5.dp),
            )
        }
        Spacer(Modifier.height(FinchSpace.xs))
        Text(
            text = if (totals != null) "入手合计：$totals" else "入手合计：还没有记录价格",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(FinchSpace.md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
            verticalArrangement = Arrangement.spacedBy(FinchSpace.xs),
        ) {
            FinchChip(
                label = "全部 $count",
                selected = platformFilter == null,
                onClick = { onPlatformFilter(null) },
            )
            CollectionPlatform.entries.forEach { p ->
                FinchChip(
                    label = "${p.label} ${counts[p] ?: 0}",
                    selected = platformFilter == p,
                    onClick = { onPlatformFilter(if (platformFilter == p) null else p) },
                )
            }
        }
    }
}

@Composable
private fun CollectionShelfCard(
    item: CollectionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier,
        style = GlassStyle.Tile,
        onClick = onClick,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(FinchSpace.sm),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .clip(FinchShapes.tile)
                    .background(collectionPlatformColor(item.platform)),
            ) {
                GameCover(
                    url = item.coverUrl,
                    contentDescription = "${item.title} 封面",
                    modifier = Modifier.fillMaxSize(),
                    requestSize = 360,
                    placeholder = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = collectionPlatformIcon(item.platform),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = item.platform.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.92f),
                            )
                        }
                    },
                )
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(FinchShapes.pill)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = item.platform.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(FinchSpace.sm))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.priceText(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (item.paidUnrecorded) MaterialTheme.colorScheme.onSurfaceVariant else finchBundle().accentText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.acquiredDate.isNullOrBlank()) {
                Text(
                    text = item.acquiredDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 详情

@Composable
private fun CollectionDetail(
    item: CollectionItem,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FinchSpace.screen),
    ) {
        Spacer(Modifier.height(FinchSpace.sm))
        FinchIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回收藏",
            onClick = onBack,
            ghost = true,
        )
        Spacer(Modifier.height(FinchSpace.sm))
        // v0.35：可旋转的 3D 实体模型（NS1/NS2 真实 GLB 卡带、PS4/PS5 蓝光盒），拖动旋转、双击回正
        CollectionModelViewer(item = item, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(FinchSpace.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FinchBadge(text = item.platform.label)
            Spacer(Modifier.width(FinchSpace.sm))
            Text(
                text = if (item.autoImported) "实体版 · 游戏库自动加入" else "实体版",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(FinchSpace.xs))
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(FinchSpace.lg))
        FinchCard(animateIn = false) {
            CollectionDetailRow("入手价", item.priceText())
            Spacer(Modifier.height(FinchSpace.sm))
            CollectionDetailRow("购买日期", item.acquiredDate?.takeIf { it.isNotBlank() } ?: "未记录")
            Spacer(Modifier.height(FinchSpace.sm))
            CollectionDetailRow("购买渠道", item.source?.takeIf { it.isNotBlank() } ?: "未记录")
            Spacer(Modifier.height(FinchSpace.sm))
            CollectionDetailRow("备注", item.note?.takeIf { it.isNotBlank() } ?: "—")
            Spacer(Modifier.height(FinchSpace.sm))
            CollectionDetailRow("添加时间", formatCollectionAddedAt(item.addedAt))
        }
        Spacer(Modifier.height(FinchSpace.lg))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
        ) {
            FinchButton(
                text = "编辑",
                onClick = onEdit,
                icon = Icons.Filled.Edit,
                variant = FinchButtonVariant.Glass,
                modifier = Modifier.weight(1f),
            )
            FinchButton(
                text = "删除",
                onClick = onDelete,
                icon = Icons.Filled.Delete,
                variant = FinchButtonVariant.Danger,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(FinchSpace.bottomBarClearance))
    }
}

@Composable
private fun CollectionDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

// ------------------------------------------------------------------ 添加 / 编辑表单

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionEditorDialog(
    initial: CollectionItem?,
    games: List<Game>,
    onDismiss: () -> Unit,
    onSave: (CollectionItem) -> Unit,
) {
    val key = initial?.uid
    var platform by remember(key) { mutableStateOf(initial?.platform ?: CollectionPlatform.NS1) }
    var title by remember(key) { mutableStateOf(initial?.title.orEmpty()) }
    var coverUrl by remember(key) { mutableStateOf(initial?.coverUrl.orEmpty()) }
    var linkedGameId by remember(key) { mutableStateOf(initial?.gameId) }
    var linkedName by remember(key) {
        mutableStateOf(initial?.gameId?.let { id -> games.firstOrNull { it.id == id }?.name }.orEmpty())
    }
    var priceInput by remember(key) {
        mutableStateOf(if (initial?.paidUnrecorded == false) collectionPriceInput(initial.priceMinor) else "")
    }
    var currency by remember(key) { mutableStateOf(initial?.currency ?: CollectionCurrency.CNY) }
    var dateInput by remember(key) { mutableStateOf(initial?.acquiredDate.orEmpty()) }
    var source by remember(key) { mutableStateOf(initial?.source.orEmpty()) }
    var note by remember(key) { mutableStateOf(initial?.note.orEmpty()) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var pickerOpen by remember(key) { mutableStateOf(false) }

    val save: () -> Unit = save@{
        val name = title.trim()
        if (name.isEmpty()) {
            error = "先填写游戏名"
            return@save
        }
        val rawPrice = priceInput.trim()
        val priceMinor: Long
        val unrecorded: Boolean
        if (rawPrice.isEmpty()) {
            priceMinor = 0L
            unrecorded = true
        } else {
            val parsed = parseCollectionPriceMinor(rawPrice)
            if (parsed == null) {
                error = "入手价格式不对：填非负数字（最多两位小数），或留空表示未记录"
                return@save
            }
            priceMinor = parsed
            unrecorded = false
        }
        val normalizedDate = normalizeCollectionDate(dateInput)
        if (normalizedDate == null) {
            error = "购买日期格式应为 yyyy-MM-dd（例如 2026-12-18），不确定可以留空"
            return@save
        }
        error = null
        val now = System.currentTimeMillis()
        onSave(
            CollectionItem(
                uid = initial?.uid ?: UUID.randomUUID().toString(),
                title = name,
                platform = platform,
                catalogId = initial?.catalogId,
                gameId = linkedGameId,
                coverUrl = coverUrl.trim().ifEmpty { null },
                priceMinor = priceMinor,
                paidUnrecorded = unrecorded,
                currency = currency,
                acquiredDate = normalizedDate.ifEmpty { null },
                source = source.trim().ifEmpty { null },
                note = note.trim().ifEmpty { null },
                addedAt = initial?.addedAt ?: now,
                createdAt = initial?.createdAt ?: now,
                autoImported = initial?.autoImported ?: false,
                dismissed = initial?.dismissed ?: false,
            )
        )
    }

    FinchDialog(
        title = if (initial == null) "添加收藏" else "编辑收藏",
        subtitle = "每件实体记一条；同一款游戏有多件就多记几条。",
        onDismiss = onDismiss,
        confirmLabel = if (initial == null) "添加" else "保存",
        scrollable = true,
        onConfirm = save,
    ) {
        Text(
            text = "平台",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(FinchSpace.xs))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
            verticalArrangement = Arrangement.spacedBy(FinchSpace.xs),
        ) {
            CollectionPlatform.entries.forEach { p ->
                FinchChip(
                    label = p.label,
                    selected = platform == p,
                    onClick = { platform = p },
                )
            }
        }

        Spacer(Modifier.height(FinchSpace.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (initial?.autoImported == true) "来自游戏库（自动加入）" else "从游戏库带出（可选）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        initial?.autoImported == true -> "已关联：${linkedName.ifBlank { title }}（标题可改，关联保留）"
                        linkedGameId != null && linkedName.isNotBlank() -> "已关联：$linkedName"
                        else -> "也可以直接在下面手填"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (initial?.autoImported != true) {
                FinchButton(
                    text = "选择",
                    onClick = { pickerOpen = true },
                    variant = FinchButtonVariant.Glass,
                    compact = true,
                )
            }
        }

        Spacer(Modifier.height(FinchSpace.md))

        FinchTextField(
            value = title,
            onValueChange = { input ->
                title = input
                error = null
                val linked = linkedGameId?.let { id -> games.firstOrNull { it.id == id } }
                if (initial?.autoImported != true && linked != null && linked.name != input.trim()) {
                    linkedGameId = null
                    linkedName = ""
                }
            },
            label = "游戏名",
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(FinchSpace.sm))

        FinchTextField(
            value = coverUrl,
            onValueChange = {
                coverUrl = it
                error = null
            },
            label = "封面链接（可空）",
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(FinchSpace.md))

        FinchTextField(
            value = priceInput,
            onValueChange = {
                priceInput = it
                error = null
            },
            label = "入手价（留空 = 未记录）",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(FinchSpace.sm))

        Text(
            text = "币种",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(FinchSpace.xs))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
            verticalArrangement = Arrangement.spacedBy(FinchSpace.xs),
        ) {
            CollectionCurrency.entries.forEach { c ->
                FinchChip(
                    label = c.code,
                    selected = currency == c,
                    onClick = { currency = c },
                )
            }
        }

        Spacer(Modifier.height(FinchSpace.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
        ) {
            FinchTextField(
                value = dateInput,
                onValueChange = {
                    dateInput = it
                    error = null
                },
                label = "购买日期（yyyy-MM-dd，可空）",
                modifier = Modifier.weight(1f),
            )
            FinchChip(
                label = "今天",
                selected = false,
                onClick = {
                    dateInput = LocalDate.now().toString()
                    error = null
                },
            )
        }

        Spacer(Modifier.height(FinchSpace.sm))

        FinchTextField(
            value = source,
            onValueChange = { source = it },
            label = "购买渠道（可空）",
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(FinchSpace.sm))

        FinchTextField(
            value = note,
            onValueChange = { note = it },
            label = "备注（可空）",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        if (error != null) {
            Spacer(Modifier.height(FinchSpace.sm))
            Text(
                text = error!!,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (pickerOpen && initial?.autoImported != true) {
        CollectionGamePickerDialog(
            games = games,
            onPick = { game ->
                pickerOpen = false
                title = game.name
                linkedGameId = game.id
                linkedName = game.name
                coverUrl = game.coverUrl.orEmpty()
                error = null
                val ps = game.platformSet()
                val fitsPs = platform == CollectionPlatform.PS4 || platform == CollectionPlatform.PS5
                val fitsSwitch = platform == CollectionPlatform.NS1 || platform == CollectionPlatform.NS2
                val hasPs = Platform.PS in ps
                val hasSwitch = Platform.SWITCH in ps
                if (hasPs && !hasSwitch && !fitsPs) platform = CollectionPlatform.PS5
                else if (hasSwitch && !hasPs && !fitsSwitch) platform = CollectionPlatform.NS1
            },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun CollectionGamePickerDialog(
    games: List<Game>,
    onPick: (Game) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(games, query) {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) games
        else games.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
    }
    FinchDialog(
        title = "从游戏库选择",
        subtitle = if (games.isEmpty()) "游戏库还是空的，关闭后直接手填名称即可。" else "选一款带出名称与封面（可选）",
        onDismiss = onDismiss,
        confirmLabel = null,
        dismissLabel = "关闭",
    ) {
        if (games.isNotEmpty()) {
            FinchTextField(
                value = query,
                onValueChange = { query = it },
                label = "搜索游戏库",
                leadingIcon = Icons.Filled.Search,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(FinchSpace.sm))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(FinchSpace.xs),
            ) {
                items(shown, key = { it.id }) { game ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FinchShapes.tile)
                            .clickable { onPick(game) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(FinchShapes.thumb)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            GameCover(
                                url = game.coverUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                requestSize = 96,
                            )
                        }
                        Spacer(Modifier.width(FinchSpace.sm))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = game.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = GameRepository.labelFor(game.platformSet()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 游戏详情页联动

/**
 * 游戏详情页里的「实体收藏」小卡：只有通过 gameId 关联到该游戏的藏品才出现。
 * 点「打开收藏」进入收藏页（由主页传入回调；没传时只展示不可跳转）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionOwnedCard(
    items: List<CollectionItem>,
    modifier: Modifier = Modifier,
    onOpenCollection: (() -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val totals = remember(items) { collectionTotals(items) }
    val counts = remember(items) { collectionPlatformCounts(items) }
    FinchCard(
        modifier = modifier,
        style = GlassStyle.Tile,
        title = "实体收藏",
        subtitle = "共 ${items.size} 件",
        icon = Icons.Filled.VideoLibrary,
        animateIn = false,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(FinchSpace.sm),
            verticalArrangement = Arrangement.spacedBy(FinchSpace.xs),
        ) {
            CollectionPlatform.entries.filter { (counts[it] ?: 0) > 0 }.forEach { p ->
                FinchBadge(text = "${p.label} ×${counts[p] ?: 0}")
            }
            if (totals != null) {
                FinchBadge(text = totals, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onOpenCollection != null) {
            Spacer(Modifier.height(FinchSpace.sm))
            FinchButton(
                text = "打开收藏",
                onClick = onOpenCollection,
                variant = FinchButtonVariant.Glass,
                compact = true,
            )
        }
    }
}

// ------------------------------------------------------------------ 小工具

private fun collectionPlatformIcon(platform: CollectionPlatform): ImageVector = when (platform) {
    CollectionPlatform.NS1, CollectionPlatform.NS2 -> Icons.Filled.VideogameAsset
    CollectionPlatform.PS4, CollectionPlatform.PS5 -> Icons.Filled.Album
}

internal fun collectionPlatformColor(platform: CollectionPlatform): Color = when (platform) {
    CollectionPlatform.NS1 -> Color(0xFFD64545)
    CollectionPlatform.NS2 -> Color(0xFF8E244D)
    CollectionPlatform.PS4 -> Color(0xFF2D6CDF)
    CollectionPlatform.PS5 -> Color(0xFF334155)
}

private fun formatCollectionAddedAt(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

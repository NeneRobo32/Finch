package dev.cao.finch.data

import java.text.Collator
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** 收藏排序：添加时间 / 入手价（按币种分组后比大小）/ 购买日期 / 名称 */
enum class CollectionSortMode(val label: String) {
    ADDED("添加时间"),
    PRICE("入手价"),
    PURCHASED("购买日期"),
    NAME("名称"),
}

/** 入手价上限（分）：约一亿元，防手滑打出天文数字溢出 */
internal const val COLLECTION_PRICE_MAX_MINOR = 99_999_999_999L

/**
 * 价格输入 → 整数「分」。空串返回 null（由调用方当作「价格未记录」）；
 * 非法格式（负数、超过两位小数、非数字、过大）同样返回 null，调用方据此报错。
 * 允许千分位逗号；「100」→10000，「100.5」→10005，「100.50」→10050。
 */
internal fun parseCollectionPriceMinor(raw: String): Long? {
    val text = raw.trim().replace(",", "")
    if (text.isEmpty()) return null
    if (!Regex("^\\d{1,9}(\\.\\d{1,2})?$").matches(text)) return null
    val dot = text.indexOf('.')
    val wholeText = if (dot >= 0) text.substring(0, dot) else text
    val whole = wholeText.toLongOrNull() ?: return null
    val frac = if (dot >= 0) text.substring(dot + 1).padEnd(2, '0').toLong() else 0L
    val minor = whole * 100L + frac
    return if (minor in 0L..COLLECTION_PRICE_MAX_MINOR) minor else null
}

/** 分 → 带千分位的金额文本（无小数时不留 .00，有小数时保留两位） */
internal fun formatCollectionAmount(minor: Long): String {
    val safe = minor.coerceAtLeast(0L)
    val whole = safe / 100
    val frac = (safe % 100).toInt()
    val grouped = String.format(Locale.US, "%,d", whole)
    return if (frac == 0) grouped else String.format(Locale.US, "%s.%02d", grouped, frac)
}

internal fun formatCollectionPrice(minor: Long, currency: CollectionCurrency, unrecorded: Boolean): String =
    if (unrecorded) "价格未记录" else "${currency.symbol}${formatCollectionAmount(minor)}"

/** 分 → 编辑框里的纯数字文本（不带币种符号与千分位；无小数时不留 .00） */
internal fun collectionPriceInput(minor: Long): String {
    val safe = minor.coerceAtLeast(0L)
    val whole = safe / 100
    val frac = (safe % 100).toInt()
    return if (frac == 0) whole.toString() else String.format(Locale.US, "%d.%02d", whole, frac)
}

internal fun CollectionItem.priceText(): String =
    formatCollectionPrice(priceMinor, currency, paidUnrecorded)

/**
 * 各币种分别合计（不换算汇率）；全部都是「价格未记录」时返回 null。
 * 例："CNY ¥1,298 · HKD HK$398"。
 */
internal fun collectionTotals(items: List<CollectionItem>): String? {
    val groups = items.filter { !it.paidUnrecorded }.groupBy { it.currency }
    if (groups.isEmpty()) return null
    return CollectionCurrency.entries.mapNotNull { c ->
        groups[c]?.let { rows -> "${c.code} ${c.symbol}${formatCollectionAmount(rows.sumOf { it.priceMinor })}" }
    }.joinToString(" · ")
}

/** 平台分布计数（固定按 NS1/NS2/PS4/PS5 顺序，含 0） */
internal fun collectionPlatformCounts(items: List<CollectionItem>): Map<CollectionPlatform, Int> =
    CollectionPlatform.entries.associateWith { p -> items.count { it.platform == p } }

/**
 * 购买日期校验：空串合法（返回 ""）；合法 ISO 日期返回规范化文本；非法返回 null。
 */
internal fun normalizeCollectionDate(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(text)) return null
    return runCatching { LocalDate.parse(text).toString() }.getOrNull()
}

/**
 * 筛选 + 排序（纯函数，单测直接锁口径）：
 * - platform == null 表示全部平台；query 按标题包含（忽略大小写与首尾空白）
 * - 入手价排序：先按币种分组，组内从高到低；「价格未记录」永远排最后
 * - 购买日期排序：有日期的在前、日期新的在前；没有日期的垫底
 */
internal fun filterAndSortCollection(
    items: List<CollectionItem>,
    platform: CollectionPlatform?,
    query: String,
    sort: CollectionSortMode,
): List<CollectionItem> {
    val q = query.trim().lowercase(Locale.ROOT)
    val filtered = items.filter { item ->
        (platform == null || item.platform == platform) &&
            (q.isEmpty() || item.title.lowercase(Locale.ROOT).contains(q))
    }
    val collator = Collator.getInstance(Locale.CHINA)
    val byName = Comparator<CollectionItem> { a, b -> collator.compare(a.title, b.title) }
    return when (sort) {
        CollectionSortMode.ADDED ->
            filtered.sortedWith(compareByDescending<CollectionItem> { it.addedAt }.thenBy { it.uid })
        CollectionSortMode.PRICE ->
            filtered.sortedWith(
                compareBy<CollectionItem> { it.paidUnrecorded }
                    .thenBy { it.currency.ordinal }
                    .thenByDescending { it.priceMinor }
                    .then(byName)
                    .thenBy { it.uid }
            )
        CollectionSortMode.PURCHASED ->
            filtered.sortedWith(
                compareBy<CollectionItem> { it.acquiredDate.isNullOrBlank() }
                    .thenByDescending { it.acquiredDate ?: "" }
                    .thenByDescending { it.addedAt }
                    .thenBy { it.uid }
            )
        CollectionSortMode.NAME ->
            filtered.sortedWith(byName.thenByDescending { it.addedAt }.thenBy { it.uid })
    }
}

// ---------------------------------------------------------------- 游戏库自动加入（v0.34）

/** NS1 / NS2 同属 Switch 实体家族，PS4 / PS5 同属 PS 家族；自动导入按「游戏 + 家族」去重。 */
internal fun CollectionPlatform.familyKey(): String = when (this) {
    CollectionPlatform.NS1, CollectionPlatform.NS2 -> "NS"
    CollectionPlatform.PS4, CollectionPlatform.PS5 -> "PS"
}

/**
 * 游戏库条目 → 应自动加入收藏的实体平台（纯函数）：
 * - 带 SWITCH 平台（或历史 Multi）：默认 NS1 —— 游戏库没有 NS1 / NS2 细分，用户可在藏品里改
 * - 带 PS 平台（或历史 Multi）：PSN titleId 以 PPSA 开头判定为 PS5，其余默认 PS4
 * - 只有 PC 的不生成（收藏只收 NS1 / NS2 / PS4 / PS5 实体）
 */
internal fun autoCollectionPlatforms(game: Game): List<CollectionPlatform> {
    val ps = game.platformSet()
    val multi = Platform.Multi in ps
    val hasSwitch = multi || Platform.SWITCH in ps
    val hasPs = multi || Platform.PS in ps
    return buildList {
        if (hasSwitch) add(CollectionPlatform.NS1)
        if (hasPs) {
            val isPs5 = game.psnTitleId?.trim()?.uppercase(Locale.ROOT)?.startsWith("PPSA") == true
            add(if (isPs5) CollectionPlatform.PS5 else CollectionPlatform.PS4)
        }
    }
}

/**
 * 自动加入收藏的完整计划（纯函数，单测直接锁口径）：
 * - 遍历游戏库里带主机平台的游戏，按「游戏 + 平台家族」补一条默认实体藏品：
 *   标题 / 封面 / gameId 取自游戏库，价格未记录，自动标记 autoImported = true；
 * - 已有任何同游戏同家族的记录（包括被用户隐藏的墓碑 dismissed = true、手动关联的）就跳过：
 *   所以用户改过平台、删过的条目不会被再加回来，也不会和已有重复；
 * - 一款游戏同时有 SWITCH 与 PS 平台会各补一条（NS 一条、PS 一条）。
 * 结果按游戏名排序；addedAt 依次递减，列表按添加时间倒序时与游戏库字母序一致。
 */
internal fun planAutoImport(
    games: List<Game>,
    existing: List<CollectionItem>,
    now: Long,
): List<CollectionItem> {
    val known = HashSet<String>()
    for (item in existing) {
        val gid = item.gameId ?: continue
        known += "$gid|${item.platform.familyKey()}"
    }
    val ordered = games.sortedWith(
        compareBy<Game, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id }
    )
    val out = ArrayList<CollectionItem>()
    for ((index, game) in ordered.withIndex()) {
        val title = game.name.trim()
        if (title.isEmpty()) continue
        for (platform in autoCollectionPlatforms(game)) {
            val key = "${game.id}|${platform.familyKey()}"
            if (!known.add(key)) continue
            val stamp = now - index
            out += CollectionItem(
                uid = UUID.randomUUID().toString(),
                title = title,
                platform = platform,
                gameId = game.id,
                coverUrl = game.coverUrl,
                priceMinor = 0L,
                paidUnrecorded = true,
                currency = CollectionCurrency.CNY,
                acquiredDate = null,
                source = null,
                note = null,
                addedAt = stamp,
                createdAt = stamp,
                autoImported = true,
                dismissed = false,
            )
        }
    }
    return out
}

package dev.cao.finch.data

import java.time.LocalDateTime

/**
 * 备份合并恢复（v0.30）的**纯口径**，执行器在 `BackupMergeRunner`，单测见 `BackupMergeTest`。
 *
 * 为什么要有它：`BackupManager.restore` 只有「整库覆盖」一条路径 —— 从旧备份恢复会把备份
 * 之后的全部记录抹掉，这是本工程唯一会真丢用户数据的设计。这里补上两档合并语义
 * （对齐 GameNotes 2.2.0 的「保留已有编辑 / 覆盖匹配记录」）。
 *
 * 三条硬约束（合并与整库覆盖的根本区别）：
 * 1. **只补不删**：不删本地任何一行，因此不需要关库、不需要重启进程，Room 保持存活；
 * 2. **不比较主键**：两边 id 空间无关，一切靠 [gameKeys] / [sessionKey] 这类天然键匹配；
 * 3. **单调量取大**：累计时长是只增不减的，备份比本地旧时不许把时长改小。
 *
 * 已知边界：没有墓碑表，本机已删除的游戏若出现在备份里会被重新建档。
 * 要把这条也做对得加删除标记列（要升 DB），本期刻意不做。
 */

/** 恢复方式：只决定「匹配上的游戏」怎么取字段，备份独有记录两种模式都照样补进来 */
enum class RestoreMode(val label: String) {

    /** 本地编辑为准（评分 / 感想 / 状态 / 收藏 / 通关），只补备份里有而本地没有的 */
    KEEP_EDIT("保留已有编辑"),

    /** 备份的编辑覆盖匹配上的本地记录；本地独有记录不动 */
    OVERWRITE_MATCHED("覆盖匹配记录"),
}

/** 合并结果，给 UI 报「新增多少 / 匹配多少 / 跳过多少」 */
data class MergeReport(
    val gamesAdded: Int = 0,
    val gamesMatched: Int = 0,
    val gamesUpdated: Int = 0,
    val sessionsAdded: Int = 0,
    val sessionsSkipped: Int = 0,
    val snapshotsMerged: Int = 0,
    val followsAdded: Int = 0,
    val collectionAdded: Int = 0,
    val collectionUpdated: Int = 0,
) {
    /** 实际写进库的行数（匹配但字段没变的不算） */
    val rowsWritten: Int
        get() = gamesAdded + gamesUpdated + sessionsAdded + snapshotsMerged + followsAdded +
            collectionAdded + collectionUpdated
}

/** 备份文件概览：选完文件先给用户看清楚「这里面有什么」，再让他选恢复方式 */
data class BackupSummary(
    val schemaVersion: Int,
    val exportedAt: String?,
    val gameCount: Int,
    val sessionCount: Int,
    val followCount: Int,
    /** 备份里的实体藏品数（旧备份没有这张表时按 0 显示） */
    val collectionCount: Int,
    /** 前几款游戏名，弹窗里给个具体感（空库时为空） */
    val sampleNames: List<String>,
)

// ---------------------------------------------------------------- 天然键

/** 名字匹配前先归一：去空白 + 小写（与 `GameDao.allByName` 的 COLLATE NOCASE 同口径） */
internal fun normalizeGameName(raw: String): String = raw.trim().lowercase()

/**
 * 一款游戏的全部匹配键，**按可信度降序**：平台绑定 ID 强于名字。
 *
 * 名字必须带上平台 —— 同名不同平台（PC + Switch）在本工程是常态，
 * 只按名字匹配会把两台机器的记录串成一条。
 */
internal fun gameKeys(game: Game): List<String> = buildList {
    game.steamAppId?.let { add("steam:$it") }
    game.switchAppId?.let { add("switch:$it") }
    game.psnTitleId?.let { add("psn:$it") }
    // 用整组平台而不只是主平台：多平台游戏在主平台字段上可能是 PC，但备份/设备上可能是 Switch；
    // 否则同名同一款会因主平台不同而各建一行。
    val platforms = listOf(Platform.PC, Platform.SWITCH, Platform.PS).filter { it in game.platformSet() }
        .ifEmpty { listOf(game.platform) }
    for (p in platforms) add("name:${normalizeGameName(game.name)}|${p.name}")
}

/**
 * 本地库的键索引。[putIfAbsent] 保证同键只认第一行 —— 老库里可能已有同名多行
 * （`GameDao.allByName` 的注释就写了这种情况），退化成「认 id 最小的那条」。
 */
internal fun localGameIndex(games: List<Game>): Map<String, Game> {
    if (games.isEmpty()) return emptyMap()
    val index = HashMap<String, Game>(games.size * 2)
    for (game in games) {
        for (key in gameKeys(game)) {
            // 同键取 id 最小那一行：`GameDao.all()` 是 ORDER BY id，但纯函数不该
            // 把正确性挂在对调用方的排序要求上
            val existing = index[key]
            if (existing == null || game.id < existing.id) index[key] = game
        }
    }
    return index
}

/** 按可信度顺序找本地对应行；一个都没命中返回 null（= 备份独有，要新建档） */
internal fun matchLocalGame(incomingKeys: List<String>, index: Map<String, Game>): Game? {
    for (key in incomingKeys) index[key]?.let { return it }
    return null
}

/**
 * 会话天然键：同游戏 + 同来源 + 同起点 = 同一条记录。
 * 与 `SessionDao.at`（同步去重）的口径完全一致，别再发明第二套。
 */
internal fun sessionKey(
    gameId: Long,
    source: SessionSource,
    startMillis: Long,
    endMillis: Long? = null,
    note: String? = null,
): String = if (source == SessionSource.MANUAL) {
    // 手动补录可以有多条同起点但不同结束/备注的合法记录，必须加上终点与备注才唯一。
    "$gameId|${source.name}|$startMillis|${endMillis ?: ""}|${note.orEmpty()}"
} else "$gameId|${source.name}|$startMillis"

// ---------------------------------------------------------------- 字段合并

/**
 * 保留已有编辑：本地的人为字段一律不动，只补「本地没有的平台绑定」和「更新的客观数据」。
 *
 * 平台绑定只在本地为空时补 —— 否则恢复一份旧备份会把已连好的账号指向另一个账号。
 */
internal fun mergeKeepEdit(local: Game, incoming: Game): Game {
    val useSteamIncoming = pickNewer(local.steamSyncedAt, incoming.steamSyncedAt)
    val usePsnIncoming = pickNewer(local.psnSyncedAt, incoming.psnSyncedAt)
    val useTrophyIncoming = pickNewer(local.trophyUpdatedAt, incoming.trophyUpdatedAt)
    fun trophy(localValue: Int?, incomingValue: Int?): Int? =
        if (useTrophyIncoming) (incomingValue ?: localValue) else (localValue ?: incomingValue)
    return local.copy(
        steamAppId = local.steamAppId ?: incoming.steamAppId,
        switchAppId = local.switchAppId ?: incoming.switchAppId,
        psnTitleId = local.psnTitleId ?: incoming.psnTitleId,
        bangumiId = local.bangumiId ?: incoming.bangumiId,
        platformsCsv = mergedPlatformCsv(local, incoming),
        // 累计时长单调：两边取大
        steamPlaytimeMin = maxNullable(local.steamPlaytimeMin, incoming.steamPlaytimeMin),
        psnPlaytimeMin = maxNullable(local.psnPlaytimeMin, incoming.psnPlaytimeMin),
        // 同步时间与奖杯：谁的同步更新用谁的
        steamSyncedAt = if (useSteamIncoming) (incoming.steamSyncedAt ?: local.steamSyncedAt)
        else (local.steamSyncedAt ?: incoming.steamSyncedAt),
        psnSyncedAt = if (usePsnIncoming) (incoming.psnSyncedAt ?: local.psnSyncedAt)
        else (local.psnSyncedAt ?: incoming.psnSyncedAt),
        trophyPlatinum = trophy(local.trophyPlatinum, incoming.trophyPlatinum),
        trophyGold = trophy(local.trophyGold, incoming.trophyGold),
        trophySilver = trophy(local.trophySilver, incoming.trophySilver),
        trophyBronze = trophy(local.trophyBronze, incoming.trophyBronze),
        trophyProgress = trophy(local.trophyProgress, incoming.trophyProgress),
        trophyUpdatedAt = if (useTrophyIncoming) (incoming.trophyUpdatedAt ?: local.trophyUpdatedAt)
        else (local.trophyUpdatedAt ?: incoming.trophyUpdatedAt),
    )
}

/**
 * 覆盖匹配记录：备份的编辑字段盖过去，主键与平台绑定按「备份非空才覆盖」处理。
 *
 * 累计时长仍然取大 —— 用户要的是「用备份的编辑」，不是「把时长退回备份那天的数」。
 */
internal fun mergeOverwrite(local: Game, incoming: Game): Game =
    incoming.copy(
        // 主键必须是本地的，否则 play_sessions 的外键全断
        id = local.id,
        steamAppId = incoming.steamAppId ?: local.steamAppId,
        switchAppId = incoming.switchAppId ?: local.switchAppId,
        psnTitleId = incoming.psnTitleId ?: local.psnTitleId,
        bangumiId = incoming.bangumiId ?: local.bangumiId,
        platformsCsv = mergedPlatformCsv(local, incoming),
        steamPlaytimeMin = maxNullable(local.steamPlaytimeMin, incoming.steamPlaytimeMin),
        psnPlaytimeMin = maxNullable(local.psnPlaytimeMin, incoming.psnPlaytimeMin),
    )

/** 按模式选一条合并策略，执行器只调这一个入口 */
internal fun mergeGame(local: Game, incoming: Game, mode: RestoreMode): Game = when (mode) {
    RestoreMode.KEEP_EDIT -> mergeKeepEdit(local, incoming)
    RestoreMode.OVERWRITE_MATCHED -> mergeOverwrite(local, incoming)
}

/**
 * 实体藏品的合并（v0.33）：天然键是添加时生成的 uid。
 * - 保留已有编辑：本机这一条整条不动
 * - 覆盖匹配记录：用备份里的整条内容覆盖（uid 保持一致）
 * 备份独有 / 本机独有的条目由执行器直接补入或保留，两种模式都不删。
 */
internal fun mergeCollectionItem(
    local: CollectionItem,
    incoming: CollectionItem,
    mode: RestoreMode,
): CollectionItem = when (mode) {
    RestoreMode.KEEP_EDIT -> local
    RestoreMode.OVERWRITE_MATCHED -> incoming.copy(uid = local.uid)
}

/** 每个来源（Steam / PSN / 奖杯）各比各的同步时间；一边缺时间时让另一边提供。 */
private fun pickNewer(localAt: LocalDateTime?, incomingAt: LocalDateTime?): Boolean = when {
    incomingAt == null -> false
    localAt == null -> true
    else -> incomingAt.isAfter(localAt)
}

/** 平台绑定取并集；只补不删，不能因为旧备份的平台少就降级成本地单平台。 */
private fun mergedPlatformCsv(local: Game, incoming: Game): String? {
    val merged = (local.platformSet() + incoming.platformSet()).filter { it != Platform.Multi }.toSet()
    return GameRepository.platformsToCsv(merged).ifEmpty { local.platformsCsv ?: incoming.platformsCsv }
}

/**
 * 两份游戏里「同步数据更新」的那一份。三个同步时间取最大者比较；
 * 都没有同步记录时返回 [incoming]（此时两边的奖杯字段本来也都是空）。
 */
internal fun fresherSync(local: Game, incoming: Game): Game {
    val localAt = latestSyncAt(local)
    val incomingAt = latestSyncAt(incoming)
    if (localAt == null && incomingAt == null) return incoming
    if (incomingAt == null) return local
    if (localAt == null) return incoming
    return if (incomingAt.isAfter(localAt)) incoming else local
}

/** 该游戏最近一次同步时刻（Steam / PSN / 奖杯三者取最大），全空返回 null */
internal fun latestSyncAt(game: Game): LocalDateTime? =
    listOfNotNull(game.steamSyncedAt, game.psnSyncedAt, game.trophyUpdatedAt).maxOrNull()

/** 可空长整型取大：任一为 null 时取另一个，都 null 返回 null */
internal fun maxNullable(a: Long?, b: Long?): Long? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}

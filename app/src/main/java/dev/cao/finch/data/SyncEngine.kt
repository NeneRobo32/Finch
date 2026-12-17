package dev.cao.finch.data

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 同步引擎：Steam/Switch/PSN 数据拉取 + 差分写 play_sessions 的核心逻辑。
 *  手动同步（ImportViewModel）和下拉刷新（FinchViewModel）共用同一实现，避免逻辑分叉。
 *  网络请求在事务外完成；库内写入整体包在 withTransaction 里，中断不会留半套数据。 */
object SyncEngine {

    data class SteamResult(
        val created: Int,
        val matched: Int,
        val skipped: Int,
        val sessionsAdded: Int,
    )

    data class SwitchResult(
        val created: Int,
        val matched: Int,
        val skipped: Int,
        val sessionsAdded: Int,
    )

    data class PsnResult(
        val created: Int,
        val matched: Int,
        val skipped: Int,
        val sessionsAdded: Int,
        /** 本次使用的 refresh_token（可能被 PSN 轮换），调用方须写回存储 */
        val refreshTokenOut: String,
        val refreshExpiresAtMillis: Long,
    )

    /** 每次同步最多查奖杯的标题数（每批 5 个 → 最多 20 次请求，控制请求预算） */
    private const val MAX_TROPHY_TITLES = 100

    // ---- Steam / PSN 共用的快照差分积木 ----

    /** 存一条快照（同 (source, refKey) REPLACE） */
    private suspend fun saveSnapshot(
        snapshotDao: SnapshotDao,
        source: String,
        refKey: String,
        refName: String,
        totalMin: Long,
        now: LocalDateTime,
    ) {
        snapshotDao.insert(
            PlaytimeSnapshot(source = source, refKey = refKey, refName = refName, totalMin = totalMin, at = now)
        )
    }

    /** 差分写入结果：写入条数 + 实际入账分钟（与既有占位同起点的份额会被跳过，避免重复计时长） */
    internal data class DiffWrite(val added: Int, val writtenMin: Long)

    /**
     * 快照差分写会话（Steam / PSN 共用，须在事务内调用）：
     *  ① 差分：上次快照之后新产生的增量，在「上次快照 → 现在」这个真实区间内逐日摊分写会话；
     *     同游戏同来源同开始时间视为同一条占位会话，已存在则不重写
     *  最后快照基线与官方累计对齐。
     *
     * v0.18.8 起不再做「官方累计 − 本地记录合计」的对账补写：云端只给终身累计、不给日期，
     * 摊出来的历史会话日期是编的，会把「本月/今年/热力图/平台分布」撑出几千小时，
     * 也让记录页混进用户从没玩过的日子。累计与记录的差额改为在详情页显式说明，不再造假数据。
     *
     * @param lastPlayedEpoch 数据源返回的真实「上次游玩时间」（秒），用于把今天的份额放到真实时刻
     * 返回本次写入的会话条数与入账分钟。
     */
    internal suspend fun diffWriteSessions(
        sessionDao: SessionDao,
        snapshotDao: SnapshotDao,
        source: String,
        refKey: String,
        refName: String,
        gameId: Long,
        totalMin: Long,
        prev: PlaytimeSnapshot?,
        lastPlayedEpoch: Long?,
        sessionSource: SessionSource,
        now: LocalDateTime,
        zone: ZoneId,
    ): DiffWrite {
        var added = 0
        var writtenMin = 0L
        // 差分：上次快照之后新产生的时长（首次同步没有基线，只有累计值可对账，不写记录）
        val deltaMin = if (prev == null) 0L else totalMin - prev.totalMin
        if (deltaMin > 0) {
            for (s in allocateSteamSessions(deltaMin, prev!!.at, now, zone, lastPlayedEpoch)) {
                val startMs = s.start.atZone(zone).toInstant().toEpochMilli()
                val endMs = s.end.atZone(zone).toInstant().toEpochMilli()
                val dup = sessionDao.at(gameId, startMs, sessionSource)
                if (dup == null) {
                    sessionDao.insert(
                        PlaySession(gameId = gameId, startTime = s.start, endTime = s.end, source = sessionSource)
                    )
                    added++
                } else {
                    // 同起点已有占位：把当天那一块延长即可（与 Switch 日报的幂等修正同一口径）。
                    // v0.19.1 前这里直接 continue，撞点那天的增量被永久丢掉；现在无论是否延长，
                    // 这一段份额都已在库里（占位本身或延长后的窗口），按「已落账」计入。
                    val dupEndMs = dup.endTime?.atZone(zone)?.toInstant()?.toEpochMilli()
                    if (dupEndMs != null && endMs > dupEndMs) {
                        sessionDao.update(dup.copy(endTime = s.end))
                    }
                }
                // 份额只要没被分配器丢弃（越过 now 的会被过滤掉），就代表这段时间已进库
                writtenMin += (endMs - startMs) / 60_000
            }
        }
        // 基线只推进「实际落账」的量（v0.19.1 丢记录修复）：份额放不下、或与既有占位同起点被跳过时，
        // 差值留到下次同步继续补；旧版无条件把基线对齐到官方累计，一旦本次没写成功就永久丢掉这段时长
        // （表现为「匹配更新 11 款、写入 0 条」，之后再同步增量恒为 0）。
        val nextBaseline = when {
            prev == null -> totalMin // 首次建档：只落基线，不写记录
            writtenMin >= deltaMin -> totalMin // 差额全部落账（含平台数据回落）→ 与官方对齐
            else -> prev.totalMin + writtenMin // 部分落账 → 只推进已写入量，余量下次再补
        }
        saveSnapshot(snapshotDao, source, refKey, refName, nextBaseline, now)
        return DiffWrite(added, writtenMin)
    }

    /** 拉 Steam 库并按快照差分写入会话。 */
    suspend fun runSteam(
        db: FinchDatabase,
        key: String,
        sid: String,
        base: String,
    ): SteamResult = SyncGate.run { runSteamLocked(db, key, sid, base) }

    private suspend fun runSteamLocked(
        db: FinchDatabase,
        key: String,
        sid: String,
        base: String,
    ): SteamResult {
        val games = withContext(Dispatchers.IO) {
            SteamClient.fetchOwnedGames(base, key, sid)
        }
        val gameDao = db.gameDao()
        val sessionDao = db.sessionDao()
        val snapshotDao = db.snapshotDao()
        var created = 0
        var matched = 0
        var skipped = 0
        var sessionAdded = 0
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        // 审查 P1：事务前读一次全表建内存索引，循环内不再逐条 allByName 全表扫
        val allGames = gameDao.all()
        val nameIndex = GameNameIndex(allGames)
        val steamById = allGames.mapNotNull { g -> g.steamAppId?.let { it to g } }.toMap().toMutableMap()
        db.withTransaction {
            for (g in games) {
                // 先按 appid 认领：Steam 官方改名后不能再靠新名字找旧行，否则会重复建档。
                val existing = steamById[g.appid]
                    ?: nameIndex.candidates(g.name).firstOrNull { it.platform == Platform.PC }
                if (existing != null) {
                    // 网络请求在事务外：写入前重读，避免用网络前快照覆盖用户刚改的评分/感想。
                    val fresh = gameDao.byId(existing.id) ?: existing
                    // Steam 改名兜底（v0.15.9）：Steam 侧改名（如去副标题）后按 appid 认领回同一行，
                    // 避免改名即建新游戏导致统计分裂。name 跟随 Steam 官方名，只动 name/cover。
                    val rename = shouldRenameSteam(fresh.steamAppId, fresh.name, g.name)
                    val updated = fresh.copy(
                        name = if (rename) g.name.trim() else fresh.name,
                        steamAppId = g.appid,
                        steamPlaytimeMin = g.playtimeMinutes,
                        steamSyncedAt = now,
                        coverUrl = fresh.coverUrl
                            ?: "https://cdn.cloudflare.steamstatic.com/steam/apps/${g.appid}/header.jpg",
                    )
                    gameDao.update(updated)
                    steamById[g.appid] = updated
                    nameIndex.replace(updated) // 审查 P1：改名/补 appId 后同步索引
                    matched++
                    val refKey = "steam:${g.appid}"
                    sessionAdded += diffWriteSessions(
                        sessionDao, snapshotDao,
                        source = "steam", refKey = refKey, refName = g.name,
                        gameId = existing.id, totalMin = g.playtimeMinutes,
                        prev = snapshotDao.byKey("steam", refKey),
                        lastPlayedEpoch = g.lastPlayedEpoch,
                        sessionSource = SessionSource.STEAM,
                        now = now, zone = zone,
                    ).added
                } else {
                    val cover = "https://cdn.cloudflare.steamstatic.com/steam/apps/${g.appid}/header.jpg"
                    val newGame = Game(
                        name = g.name,
                        platform = Platform.PC,
                        coverUrl = cover,
                        steamAppId = g.appid,
                        steamPlaytimeMin = g.playtimeMinutes,
                        steamSyncedAt = now,
                    )
                    val newId = gameDao.insert(newGame)
                    val stored = newGame.copy(id = newId)
                    nameIndex.add(stored) // 审查 P1：同批次同名不会重复建档
                    steamById[g.appid] = stored
                    created++
                    // 新建的游戏：差分基线为空，但官方累计要按对账补成历史会话（v0.18.4：
                    // 旧版这里只建档不写记录，导致「官方有累计、游玩记录空白」）
                    sessionAdded += diffWriteSessions(
                        sessionDao, snapshotDao,
                        source = "steam", refKey = "steam:${g.appid}", refName = g.name,
                        gameId = newId, totalMin = g.playtimeMinutes,
                        prev = null, lastPlayedEpoch = g.lastPlayedEpoch,
                        sessionSource = SessionSource.STEAM,
                        now = now, zone = zone,
                    ).added
                }
            }
        }
        return SteamResult(created, matched, skipped, sessionAdded)
    }

    /** 拉 Switch 日报并按日写会话。 */
    suspend fun runSwitch(
        db: FinchDatabase,
        token: String,
        naId: String,
    ): SwitchResult = SyncGate.run { runSwitchLocked(db, token, naId) }

    private suspend fun runSwitchLocked(
        db: FinchDatabase,
        token: String,
        naId: String,
    ): SwitchResult {
        val accessToken = withContext(Dispatchers.IO) {
            SwitchClient.exchangeForAccessToken(token)
        }
        val devices = withContext(Dispatchers.IO) {
            SwitchClient.getDevices(accessToken, naId)
        }
        if (devices.isEmpty()) {
            throw IllegalStateException("账号下没有可用的 Switch 主机（需先绑定家长监护）")
        }
        val records = withContext(Dispatchers.IO) {
            devices.flatMap { d -> SwitchClient.getDailySummaries(d.deviceId, accessToken) }
        }
            // 多台主机（Switch + Switch 2 等）同日同游戏的日报按 (date, appId) 求和：
            // 旧版 distinctBy 去重只留一台的时长，双机用户整天少算
            .groupBy { "${it.date}|${it.applicationId}" }
            .map { (_, list) -> list.first().copy(playingSeconds = list.sumOf { it.playingSeconds }) }
        if (records.isEmpty()) {
            throw IllegalStateException("没有拉到游玩记录（家长监护需开启游玩记录并联网同步）")
        }
        // 按 appId 聚合，建/匹配游戏 + 写会话
        val gameDao = db.gameDao()
        val sessionDao = db.sessionDao()
        var created = 0
        var matched = 0
        var skipped = 0
        var sessions = 0
        val seenSession = mutableSetOf<String>()
        val zone = ZoneId.systemDefault()
        // 审查 P1：事务前读一次全表建内存索引
        val allGames = gameDao.all()
        val nameIndex = GameNameIndex(allGames)
        val switchById = allGames.mapNotNull { g -> g.switchAppId?.takeIf { it.isNotBlank() }?.let { it to g } }.toMap().toMutableMap()
        db.withTransaction {
            for (r in records) {
                // 找既有游戏（switchAppId 或 同名；同名多行优先 SWITCH 行，其次未绑定 appId 的行）
                var g = switchById[r.applicationId]
                if (g == null) {
                    val candidates = nameIndex.candidates(r.title)
                    g = candidates.firstOrNull { it.platform == Platform.SWITCH && it.switchAppId.isNullOrBlank() }
                        ?: candidates.firstOrNull { it.switchAppId.isNullOrBlank() }
                        ?: candidates.firstOrNull()
                }
                // 同名但已绑定另一个 Switch applicationId：不是同一款，不能把日报挂错行。
                if (g != null && !g.switchAppId.isNullOrBlank() && g.switchAppId != r.applicationId) g = null
                // 网络可能跑了多台主机数秒，写入前重读，保留用户在等待期间做的编辑。
                g = g?.let { gameDao.byId(it.id) ?: it }
                // 英文名回填（v0.15.9）：Moon 现已发 en-GB，拿回的是英文 title；
                // 老库是 zh-CN 同步进来的中文名，bySwitchAppId 命中后必须把 name 刷成英文，
                // 否则 HLTB（纯英文库）按名搜永远匹配不上。只动 name/cover，不碰会话与统计。
                // 判断条件：同 appId 且标题不同（忽略大小写）→ 视为同一游戏的语言差异，直接改名。
                if (g != null && shouldRenameSwitch(g.switchAppId, g.name, r.title)) {
                    val renamed = g.copy(
                        name = r.title.trim(),
                        coverUrl = g.coverUrl ?: r.coverUrl,
                    )
                    gameDao.update(renamed)
                    g = gameDao.byId(g.id) ?: renamed
                    nameIndex.replace(g) // 审查 P1：改名后同步索引
                    switchById[r.applicationId] = g
                }
                if (g == null) {
                    val newGame = Game(
                        name = r.title,
                        platform = Platform.SWITCH,
                        coverUrl = r.coverUrl,
                        switchAppId = r.applicationId,
                    )
                    val createdId = gameDao.insert(newGame)
                    g = gameDao.byId(createdId)
                    if (g == null) { skipped++; continue } // 极端：回读失败则跳过本款
                    nameIndex.add(g) // 审查 P1
                    switchById[r.applicationId] = g
                    created++
                } else if (g.switchAppId.isNullOrBlank()) {
                    // 同名游戏补上 Switch appId 和封面
                    val bound = g.copy(switchAppId = r.applicationId, coverUrl = g.coverUrl ?: r.coverUrl)
                    gameDao.update(bound)
                    g = bound
                    nameIndex.replace(bound) // 审查 P1
                    switchById[r.applicationId] = bound
                    matched++
                } else if (g.platform != Platform.SWITCH && !g.name.equals(r.title, ignoreCase = true)) {
                    skipped++
                    continue
                }
                // 写入当日会话（同游戏同来源同起点 = 同一条日报占位：没有则写入，
                // 已存在则按当日总时长幂等修正终点——多台主机求和/当天续玩后日报会变长，旧版直接跳过会少算）
                val dayKey = "${r.date}|${g.id}"
                if (seenSession.add(dayKey)) {
                    // 占位起点固定为日报日期的 20:00。今天还没到 20:00 时本次先跳过，
                    // 不能把日期挪到昨天——同一个日期在 20:00 前后会落到两个不同日期，重复计时。
                    val now2 = LocalDateTime.now()
                    val start = r.date.atStartOfDay(zone).plusHours(20) // 晚上20:00起，贴近真实游玩时段
                    val end = start.plusSeconds(r.playingSeconds)
                    if (end.toLocalDateTime().isAfter(now2)) continue // 防御：占位时刻异常在未来则跳过
                    val startMs = start.toInstant().toEpochMilli()
                    val dup = sessionDao.at(g.id, startMs, SessionSource.SWITCH)
                    val endMs = end.toInstant().toEpochMilli()
                    when {
                        dup == null -> {
                            sessionDao.insert(
                                PlaySession(
                                    gameId = g.id,
                                    startTime = start.toLocalDateTime(),
                                    endTime = end.toLocalDateTime(),
                                    source = SessionSource.SWITCH,
                                )
                            )
                            sessions++
                        }
                        dup.endTime?.atZone(zone)?.toInstant()?.toEpochMilli() != endMs -> {
                            sessionDao.update(dup.copy(endTime = end.toLocalDateTime()))
                        }
                    }
                }
            }
        }
        return SwitchResult(created, matched, skipped, sessions)
    }

    /**
     * 拉 PSN 库内官方时长并按快照差分写会话。
     * refresh_token 每次经本函数刷新且可能被 PSN 轮换（旧 token 即失效）：刷新成功**立即**回调
     * [onTokensRefreshed] 写回存储，之后拉取失败也不会丢登录态；轮换结果也在返回值里（成功路径写回幂等）。
     */
    suspend fun runPSN(
        db: FinchDatabase,
        refreshToken: String,
        onTokensRefreshed: suspend (PsnClient.PsnTokens) -> Unit = {},
    ): PsnResult = SyncGate.run { runPSNLocked(db, refreshToken, onTokensRefreshed) }

    private suspend fun runPSNLocked(
        db: FinchDatabase,
        refreshToken: String,
        onTokensRefreshed: suspend (PsnClient.PsnTokens) -> Unit,
    ): PsnResult {
        val tokens = withContext(Dispatchers.IO) {
            PsnClient.refreshAccessToken(refreshToken)
        }
        onTokensRefreshed(tokens)
        val titles = withContext(Dispatchers.IO) {
            PsnClient.fetchTitleStats(tokens.accessToken)
        }
        val gameDao = db.gameDao()
        val sessionDao = db.sessionDao()
        val snapshotDao = db.snapshotDao()
        var created = 0
        var matched = 0
        var skipped = 0
        var sessionAdded = 0
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        // v0.25 真机联调：PSN 官方名普遍带商标符号（`Uncharted™: ...`、`Rise of the Ronin™`），
        // 而库里手输/Steam 导入的多半没有，等值 `allByName` 永远落空 → 每次都新建一条重复的 PS 游戏。
        // 归一化兜底口径已收进 GameNameIndex（审查 P1），这里不再单独挂一份索引；库名本身不改写。
        val allGames = gameDao.all()
        val nameIndex = GameNameIndex(allGames)
        val psnById = allGames.mapNotNull { g -> g.psnTitleId?.takeIf { it.isNotBlank() }?.let { it to g } }.toMap().toMutableMap()
        db.withTransaction {
            for (t in titles) {
                if (t.totalMinutes <= 0) { skipped++; continue } // 0 时长（未玩/仅入库）不建条目
                // 先按 titleId 认领：PSN 改名也不该另开一行重复统计。
                val existing = t.titleId?.let { psnById[it] }
                    ?: nameIndex.candidates(t.name).firstOrNull { it.platform == Platform.PS }
                var resolved: Game
                if (existing != null) {
                    val fresh = gameDao.byId(existing.id) ?: existing
                    val updated = fresh.copy(
                        psnTitleId = t.titleId ?: fresh.psnTitleId,
                        psnPlaytimeMin = t.totalMinutes,
                        psnSyncedAt = now,
                        coverUrl = fresh.coverUrl ?: t.imageUrl,
                    )
                    gameDao.update(updated)
                    nameIndex.replace(updated) // 审查 P1
                    t.titleId?.let { psnById[it] = updated }
                    resolved = updated
                    matched++
                } else {
                    val newGame = Game(
                        name = t.name,
                        platform = Platform.PS,
                        coverUrl = t.imageUrl,
                        psnTitleId = t.titleId,
                        psnPlaytimeMin = t.totalMinutes,
                        psnSyncedAt = now,
                    )
                    val newId = gameDao.insert(newGame)
                    resolved = newGame.copy(id = newId)
                    nameIndex.add(resolved) // 审查 P1
                    t.titleId?.let { psnById[it] = resolved }
                    created++
                }
                // 快照键优先稳定使用 titleId；某次接口暂时缺 titleId 时继续用已绑定的旧值，
                // 第一次拿到 titleId 时回查按名字存的旧快照，避免这次增量丢失。
                val titleKey = t.titleId ?: resolved.psnTitleId?.takeIf { it.isNotBlank() } ?: t.name
                val refKey = "psn:$titleKey"
                val nameKey = "psn:${t.name}"
                val prev = snapshotDao.byKey("psn", refKey)
                    ?: if (refKey != nameKey) snapshotDao.byKey("psn", nameKey) else null
                sessionAdded += diffWriteSessions(
                    sessionDao, snapshotDao,
                    source = "psn", refKey = refKey, refName = t.name,
                    gameId = resolved.id, totalMin = t.totalMinutes,
                    prev = prev, lastPlayedEpoch = t.lastPlayedEpochMillis?.let { it / 1000 },
                    sessionSource = SessionSource.PS,
                    now = now, zone = zone,
                ).added
            }
        }

        // 奖杯（v0.18.1 实测口径）：trophyTitles 概要接口没有 npTitleId，无法精确归认；
        // 改为按 games.psnTitleId 批量映射（/titles/trophyTitles，每批 5 个），失败静默跳过
        val trophyGames = gameDao.all()
            .filter { !it.psnTitleId.isNullOrBlank() }
            // 请求预算：最多 MAX_TROPHY_TITLES 个标题，按官方时长降序优先大游戏
            .sortedByDescending { it.psnPlaytimeMin ?: 0L }
            .take(MAX_TROPHY_TITLES)
        if (trophyGames.isNotEmpty()) {
            val byTitle = runCatching {
                withContext(Dispatchers.IO) {
                    PsnClient.fetchTrophiesForTitles(tokens.accessToken, trophyGames.mapNotNull { it.psnTitleId })
                }
            }.getOrNull().orEmpty()
            if (byTitle.isNotEmpty()) {
                db.withTransaction {
                    for (g in trophyGames) {
                        val sets = byTitle[g.psnTitleId ?: ""] ?: continue
                        val earned = PsnClient.aggregateTrophySets(sets) ?: continue
                        // 只写奖杯字段：请求可能耗时数十秒，期间用户改的评分/感想/收藏不能被旧整行覆盖。
                        gameDao.updateTrophies(
                            id = g.id,
                            platinum = earned.platinum,
                            gold = earned.gold,
                            silver = earned.silver,
                            bronze = earned.bronze,
                            progress = earned.progress,
                            updatedAt = now,
                        )
                    }
                }
            }
        }
        return PsnResult(
            created, matched, skipped, sessionAdded,
            refreshTokenOut = tokens.refreshToken.ifBlank { refreshToken },
            refreshExpiresAtMillis = tokens.refreshExpiresAtMillis,
        )
    }
}

/** Steam/PSN 差分摊出的单条占位会话 */
data class AllocatedSession(val start: LocalDateTime, val end: LocalDateTime)

/** Steam 改名认领条件（v0.15.9）：已有 Steam 绑定 + 名字不同 + 新名非空 → 跟随官方改名（纯函数，单测直接调用） */
internal fun shouldRenameSteam(existingSteamAppId: Long?, existingName: String, newName: String): Boolean =
    existingSteamAppId != null && !existingName.equals(newName, ignoreCase = true) && newName.isNotBlank()

/** Switch 英文名回填条件（v0.15.9）：同 appId 绑定 + 标题不同 + 新标题非空 → 同一游戏的语言差异改名（纯函数，单测直接调用） */
internal fun shouldRenameSwitch(existingSwitchAppId: String?, existingName: String, newTitle: String): Boolean =
    !existingSwitchAppId.isNullOrBlank() && !existingName.equals(newTitle, ignoreCase = true) && newTitle.isNotBlank()

/**
 * Steam/PSN 增量时长的逐日摊分（纯函数，可单测）。
 *
 * Steam 与 PSN 都只有总时长没有逐次记录，这里把 [prevAt, now] 区间内的增量按天均摊，
 * 每天整分钟（最后一天吃掉余数，总时长精确等于 delta），固定占位起点 20:00（贴近真实游玩时段）：
 *  - 若当前时刻还没到 20:00，「今天」这一份的 20:00 落在未来 → 今天不参与分配，摊到昨天及之前
 *  - 任何份额的起点不早于 [prevAt]（增量只可能是快照之后产生的；同时避开上次同步写下的占位窗口，
 *    同日二次同步不再撞车——撞上会被去重跳过，旧版因此丢过增量）
 *  - 若数据源返回了真实「上次游玩时间」且落在分摊日当天，用它的时刻作起点（比 20:00 真实）
 *  - 防御：任何产生未来结束时刻的会话直接丢弃（丢弃的份额由调用方留待下次差分补写，不丢时长）
 */
fun allocateSteamSessions(
    deltaMinutes: Long,
    prevAt: LocalDateTime,
    now: LocalDateTime,
    zone: ZoneId,
    lastPlayedEpoch: Long?,
): List<AllocatedSession> {
    if (deltaMinutes <= 0) return emptyList()
    val lastAllocDate = if (now.toLocalTime().isBefore(LocalTime.of(20, 0)))
        now.toLocalDate().minusDays(1) else now.toLocalDate()
    var dayCount = ChronoUnit.DAYS.between(prevAt.toLocalDate(), lastAllocDate) + 1
    if (dayCount < 1) dayCount = 1 // 极端：上次快照在今天（已过 20:00 前同步过）→ 至少摊 1 天
    val perDayMin = deltaMinutes / dayCount
    // 有真实上次游玩时刻且不早于上次快照 → 用它（否则回退固定 20:00）
    val lastPlayed = lastPlayedEpoch
        ?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDateTime() }
        ?.takeIf { !it.isBefore(prevAt) }
    val out = ArrayList<AllocatedSession>(dayCount.toInt())
    for (d in 0 until dayCount) {
        // 从最后一个可分配日倒推，保证日期不越过 lastAllocDate
        val date = lastAllocDate.minusDays(dayCount - 1L - d)
        if (date.isAfter(now.toLocalDate())) continue
        val isLast = d == dayCount - 1
        val mins = if (isLast) deltaMinutes - perDayMin * (dayCount - 1) else perDayMin
        if (mins <= 0) continue
        var start = if (lastPlayed != null && lastPlayed.toLocalDate() == date) lastPlayed
        else date.atStartOfDay(zone).plusHours(20).toLocalDateTime()
        // 份额起点不早于上次快照：delta 只含 prevAt 之后的游玩（dayCount 钳 1 的边缘场景
        // 会算出早于快照的日期，统一钳到 prevAt，也避开上一条同日占位的开始时间）
        if (start.isBefore(prevAt)) start = prevAt
        val end = start.plusMinutes(mins)
        if (end.isAfter(now)) continue // 防御：lastPlayed 真时刻异常在未来时跳过
        out += AllocatedSession(start, end)
    }
    return out
}

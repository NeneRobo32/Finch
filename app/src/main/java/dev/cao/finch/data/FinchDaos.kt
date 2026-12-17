package dev.cao.finch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime

@Dao
interface GameDao {
    @Insert
    suspend fun insert(game: Game): Long

    @Update
    suspend fun update(game: Game)

    /** 只更新 PSN 奖杯字段，避免同步网络返回后用旧整行覆盖用户期间改的评分/感想/收藏。 */
    @Query(
        "UPDATE games SET trophyPlatinum = :platinum, trophyGold = :gold, trophySilver = :silver, " +
            "trophyBronze = :bronze, trophyProgress = :progress, trophyUpdatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateTrophies(
        id: Long,
        platinum: Int,
        gold: Int,
        silver: Int,
        bronze: Int,
        progress: Int,
        updatedAt: LocalDateTime,
    )

    @Query("DELETE FROM games WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM games ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Game>>

    /** 按最近游玩排序（最后一次会话开始时间倒序，未玩过的按名字排最后） */
    @Query(
        """
        SELECT g.* FROM games g
        LEFT JOIN (SELECT gameId, MAX(startTime) AS lastPlayed FROM play_sessions GROUP BY gameId) s
        ON s.gameId = g.id
        ORDER BY s.lastPlayed IS NULL, s.lastPlayed DESC, g.name COLLATE NOCASE
        """
    )
    fun observeAllByRecentPlay(): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun byId(id: Long): Game?

    @Query("SELECT * FROM games WHERE switchAppId = :appId ORDER BY id LIMIT 1")
    suspend fun bySwitchAppId(appId: String): Game?

    @Query("SELECT * FROM games")
    suspend fun all(): List<Game>

    /** 同名游戏可能有多行（PC + Switch/PS 同名常见），按 id 定序保证挑选确定性 */
    @Query("SELECT * FROM games WHERE name = :name COLLATE NOCASE ORDER BY id")
    suspend fun allByName(name: String): List<Game>

    @Query("SELECT * FROM games WHERE name LIKE :query ESCAPE '\\' ORDER BY name COLLATE NOCASE LIMIT 10")
    suspend fun searchByName(query: String): List<Game>

    @Query("SELECT * FROM games WHERE bangumiId = :id ORDER BY id LIMIT 1")
    suspend fun byBangumiId(id: Long): Game?

    @Query("SELECT * FROM games WHERE steamAppId = :appid ORDER BY id LIMIT 1")
    suspend fun bySteamAppId(appid: Long): Game?

    @Query("UPDATE games SET bangumiId = :bangumiId WHERE id = :id")
    suspend fun setBangumiId(id: Long, bangumiId: Long)

    @Query("SELECT * FROM games WHERE id = :id")
    fun observeById(id: Long): Flow<Game?>

    @Query("SELECT COUNT(*) FROM games")
    suspend fun count(): Int
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: PlaySession): Long

    @Update
    suspend fun update(session: PlaySession)

    @Query("DELETE FROM play_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 修正异常的未来会话（同步占位偏差）：已结束的前移到「恰好在现在之前」结束（时长不变），
     *  进行中的起点拉回现在。旧版一律挪 24h，微超前的会话会被错挪到昨天 */
    @Query(
        "UPDATE play_sessions SET " +
            "endTime = CASE WHEN endTime IS NULL THEN NULL ELSE :nowMillis END, " +
            "startTime = CASE WHEN endTime IS NULL THEN :nowMillis ELSE :nowMillis - (endTime - startTime) END " +
            "WHERE startTime > :nowMillis"
    )
    suspend fun fixFutureSessions(nowMillis: Long)

    @Query("SELECT * FROM play_sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    fun observeRunning(): Flow<PlaySession?>

    @Query("SELECT * FROM play_sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    suspend fun running(): PlaySession?

    @Query("SELECT * FROM play_sessions WHERE id = :id")
    suspend fun byId(id: Long): PlaySession?

    /** 每款游戏的已完成会话累计（扣暂停），主页按总时长排序用 */
    @Query(
        "SELECT gameId, SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) AS totalMs " +
            "FROM play_sessions WHERE endTime IS NOT NULL GROUP BY gameId"
    )
    fun observeTotalsAll(): Flow<List<GameTotalMini>>

    /** 每款游戏最后游玩时间（会话里 endTime 非空才算完成游玩） */
    @Query(
        "SELECT gameId, MAX(startTime) AS lastPlayedAt FROM play_sessions " +
            "WHERE endTime IS NOT NULL GROUP BY gameId"
    )
    fun observeLastPlayedAll(): Flow<List<LastPlayedRow>>

    /** 某区间内玩过的不同游戏数 */
    @Query(
        "SELECT COUNT(DISTINCT gameId) FROM play_sessions " +
            "WHERE endTime IS NOT NULL AND startTime >= :fromMillis AND startTime < :toMillis"
    )
    fun observeDistinctGamesInRange(fromMillis: Long, toMillis: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM play_sessions WHERE endTime IS NULL")
    suspend fun runningCount(): Int

    /** 合并恢复用：全量会话（含未结束），按来源+起点建去重索引 */
    @Query("SELECT * FROM play_sessions")
    suspend fun allSessions(): List<PlaySession>

    @Query("SELECT COUNT(*) FROM play_sessions")
    suspend fun countAll(): Int

    @Transaction
    @Query("SELECT * FROM play_sessions ORDER BY startTime DESC LIMIT 300")
    fun observeRecentWithGame(): Flow<List<SessionWithGame>>

    @Query(
        """
        SELECT SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) FROM play_sessions
        WHERE endTime IS NOT NULL AND startTime >= :fromMillis AND startTime < :toMillis
        """
    )
    fun observeTotalBetween(fromMillis: Long, toMillis: Long): Flow<Long?>

    @Query(
        """
        SELECT SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) FROM play_sessions
        WHERE endTime IS NOT NULL AND startTime >= :fromMillis AND startTime < :toMillis
        """
    )
    suspend fun totalBetween(fromMillis: Long, toMillis: Long): Long?

    /** 区间重叠统计（已完成会话），供小组件“今日/本周”使用；跨日/跨周不会整条归错边。 */
    @Query(
        """
        SELECT COALESCE(SUM(MAX(0, MIN(endTime, :toMillis) - MAX(startTime, :fromMillis) - COALESCE(pauseAccumMs, 0))), 0)
        FROM play_sessions
        WHERE endTime IS NOT NULL AND endTime > :fromMillis AND startTime < :toMillis
        """
    )
    suspend fun totalBetweenOverlap(fromMillis: Long, toMillis: Long): Long

    /** 同游戏同来源同起点的占位会话（同步去重/幂等更新用；同一条占位只会有一行） */
    @Query(
        "SELECT * FROM play_sessions WHERE gameId = :gameId AND source = :source AND startTime = :startMillis LIMIT 1"
    )
    suspend fun at(gameId: Long, startMillis: Long, source: SessionSource): PlaySession?

    @Query(
        """
        SELECT strftime('%Y-%m-%d', startTime / 1000, 'unixepoch', 'localtime') AS day,
               SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) AS totalMs
        FROM play_sessions
        WHERE endTime IS NOT NULL AND startTime >= :fromMillis AND startTime < :toMillis
        GROUP BY day ORDER BY day
        """
    )
    fun observeDailyTotals(fromMillis: Long, toMillis: Long): Flow<List<DailyTotal>>

    @Query(
        """
        SELECT g.platform AS platform, SUM(MAX(0, s.endTime - s.startTime - COALESCE(s.pauseAccumMs, 0))) AS totalMs
        FROM play_sessions s JOIN games g ON g.id = s.gameId
        WHERE s.endTime IS NOT NULL AND s.startTime >= :fromMillis AND s.startTime < :toMillis
        GROUP BY g.platform
        """
    )
    fun observePlatformTotals(fromMillis: Long, toMillis: Long): Flow<List<PlatformTotal>>

    @Query("SELECT g.id AS gameId, g.name AS name, g.platform AS platform, g.coverUrl AS coverUrl,\n" +
        "       g.steamPlaytimeMin AS steamPlaytimeMin, SUM(MAX(0, s.endTime - s.startTime - COALESCE(s.pauseAccumMs, 0))) AS totalMs, COUNT(s.id) AS sessionCount\n" +
        "FROM play_sessions s JOIN games g ON g.id = s.gameId\n" +
        "WHERE s.endTime IS NOT NULL AND s.startTime >= :fromMillis AND s.startTime < :toMillis\n" +
        "GROUP BY g.id ORDER BY totalMs DESC")
    fun observeTopGamesWithCover(fromMillis: Long, toMillis: Long): Flow<List<TopGameRow>>

    /** 区间内时长最高的游戏名（小组件月 Top1 用）；进行中会话按 nowMillis 实时算入场，跨窗口按重叠时长。 */
    @Query(
        """
        SELECT name FROM (
            SELECT g.name AS name, SUM(
                CASE WHEN s.endTime IS NULL THEN
                    MAX(0, :nowMillis - s.startTime - COALESCE(s.pauseAccumMs, 0)
                        - CASE WHEN s.pauseStartedAt IS NULL THEN 0 ELSE MAX(0, :nowMillis - s.pauseStartedAt) END)
                ELSE MAX(0, MIN(s.endTime, :toMillis) - MAX(s.startTime, :fromMillis) - COALESCE(s.pauseAccumMs, 0))
                END
            ) AS totalMs
            FROM play_sessions s JOIN games g ON g.id = s.gameId
            WHERE s.startTime < :toMillis AND (s.endTime IS NULL OR s.endTime > :fromMillis)
            GROUP BY g.id
        )
        WHERE totalMs > 0
        ORDER BY totalMs DESC
        LIMIT 1
        """
    )
    suspend fun topGameNameBetween(fromMillis: Long, toMillis: Long, nowMillis: Long): String?

    /** Steam 同步的终身累计总分钟（只对账展示，不生成会话） */
    @Query("SELECT SUM(steamPlaytimeMin) FROM games WHERE steamPlaytimeMin IS NOT NULL")
    fun observeSteamTotalMinutes(): Flow<Long?>

    /** 某游戏的会话历史（最近 50 条已完成） */
    @Query("SELECT * FROM play_sessions WHERE gameId = :gameId AND endTime IS NOT NULL ORDER BY startTime DESC LIMIT 50")
    fun observeSessionsForGame(gameId: Long): Flow<List<PlaySession>>

    /** 某游戏的累计统计（总时长扣掉暂停 / 会话数 / 最近游玩） */
    @Query(
        """
        SELECT SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) AS totalMs, COUNT(id) AS sessionCount, MAX(startTime) AS lastPlayedAt
        FROM play_sessions WHERE gameId = :gameId AND endTime IS NOT NULL
        """
    )
    fun observeStatsForGame(gameId: Long): Flow<GameStatsRow?>

    /** 某游戏累计毫秒（通关联动封顶用，一次性 suspend 查询） */
    @Query(
        """
        SELECT COALESCE(SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))), 0) FROM play_sessions
        WHERE gameId = :gameId AND endTime IS NOT NULL
        """
    )
    suspend fun totalMsForGame(gameId: Long): Long

    /** 时段分布：按月聚合（1..12，本地时间），年视图用；时长扣暂停 */
    @Query(
        """
        SELECT CAST(strftime('%m', startTime / 1000, 'unixepoch', 'localtime') AS INTEGER) AS bucket,
               SUM(MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0))) AS totalMs
        FROM play_sessions
        WHERE endTime IS NOT NULL AND startTime >= :fromMillis AND startTime < :toMillis
        GROUP BY bucket ORDER BY bucket
        """
    )
    fun observeMonthTotals(fromMillis: Long, toMillis: Long): Flow<List<BucketTotal>>

    /**
     * 区间内的会话原始区间（v0.26 作息按时长摊分用）。
     *
     * 旧口径把整条会话按时长全算进 startTime 那个小时，一次 20:00 玩到 02:00 的记录
     * 会被记成 20 点玩了 6 小时，峰值时段直接失真。摊分只能在 Kotlin 里做
     * （SQL 逐小时展开要递归 CTE，不值得），所以这里只把区间捞出来。
     * 只取已完成会话；跨窗口边界的会话由调用方再裁。
     */
    @Query(
        """
        SELECT startTime AS startMillis,
               endTime AS endMillis,
               MAX(0, endTime - startTime - COALESCE(pauseAccumMs, 0)) AS effectiveMs
        FROM play_sessions
        WHERE endTime IS NOT NULL AND endTime > :fromMillis AND startTime < :toMillis
        """
    )
    fun observeSessionSpans(fromMillis: Long, toMillis: Long): Flow<List<SessionSpan>>
}

@Dao
interface SnapshotDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: PlaytimeSnapshot)

    @Query("SELECT * FROM playtime_snapshots WHERE source = :source AND refKey = :refKey LIMIT 1")
    suspend fun byKey(source: String, refKey: String): PlaytimeSnapshot?

    @Query("SELECT * FROM playtime_snapshots WHERE source = :source ORDER BY at DESC LIMIT 1")
    suspend fun latest(source: String): PlaytimeSnapshot?
}

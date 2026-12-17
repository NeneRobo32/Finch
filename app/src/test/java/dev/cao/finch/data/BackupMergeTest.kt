package dev.cao.finch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * 备份合并恢复的纯口径测试（v0.30）。
 *
 * 这一层的价值在于「合并语义」本身可以被单测锁住：匹配键怎么选、哪些字段能盖、
 * 累计时长为什么只增不减 —— 这些错了会静默改坏用户数据，比崩溃更糟。
 */
class BackupMergeTest {

    private fun game(
        id: Long = 1,
        name: String = "Elden Ring",
        platform: Platform = Platform.PC,
        steamAppId: Long? = 1234,
        switchAppId: String? = null,
        psnTitleId: String? = null,
        steamPlaytimeMin: Long? = 6000,
        rating: Int? = null,
        thoughts: String? = null,
        status: GameStatus? = null,
        favorite: Boolean = false,
        createdAt: LocalDateTime = LocalDateTime.of(2024, 1, 1, 0, 0),
        steamSyncedAt: LocalDateTime? = null,
        trophyProgress: Int? = null,
        trophyUpdatedAt: LocalDateTime? = null,
    ) = Game(
        id = id,
        name = name,
        platform = platform,
        steamAppId = steamAppId,
        switchAppId = switchAppId,
        psnTitleId = psnTitleId,
        steamPlaytimeMin = steamPlaytimeMin,
        rating = rating,
        thoughts = thoughts,
        status = status,
        favorite = favorite,
        createdAt = createdAt,
        steamSyncedAt = steamSyncedAt,
        trophyProgress = trophyProgress,
        trophyUpdatedAt = trophyUpdatedAt,
    )

    // ---- 名字归一 ----

    @Test
    fun `名字归一去空白并小写`() {
        assertEquals("elden ring", normalizeGameName("  Elden Ring  "))
        assertEquals("塞尔达传说", normalizeGameName("塞尔达传说"))
    }

    // ---- 匹配键 ----

    @Test
    fun `匹配键按可信度排序_平台ID在名字之前`() {
        val keys = gameKeys(game(steamAppId = 1234, psnTitleId = "CUSA01399_00"))
        assertEquals("steam:1234", keys[0])
        assertEquals("psn:CUSA01399_00", keys[1])
        assertEquals("name:elden ring|PC", keys[2])
    }

    @Test
    fun `同名不同平台不互相匹配`() {
        // 两个都刻意不给平台绑定 ID：只有这样才能真的测到「名字+平台」这一维
        val pc = game(id = 1, platform = Platform.PC, steamAppId = null)
        val switch = game(id = 2, platform = Platform.SWITCH, steamAppId = null)
        val index = localGameIndex(listOf(pc))
        // Switch 版的匹配键是 name:elden ring|SWITCH，本地只有 PC 那条
        assertNull(matchLocalGame(gameKeys(switch), index))
        assertNotNull(matchLocalGame(gameKeys(pc), index))
    }

    @Test
    fun `平台ID命中时忽略名字差异`() {
        val local = game(id = 7, name = "艾尔登法环", steamAppId = 1234)
        val incoming = game(id = 99, name = "ELDEN RING", steamAppId = 1234)
        assertEquals(local.id, matchLocalGame(gameKeys(incoming), localGameIndex(listOf(local)))?.id)
    }

    @Test
    fun `同名多行时认id最小的那条`() {
        val first = game(id = 3, steamAppId = null)
        val second = game(id = 8, steamAppId = null)
        val index = localGameIndex(listOf(second, first))
        assertEquals(3L, matchLocalGame(gameKeys(first), index)?.id)
    }

    // ---- 会话键 ----

    @Test
    fun `会话键三元组相同即同一条`() {
        val a = sessionKey(5, SessionSource.STEAM, 1000)
        val b = sessionKey(5, SessionSource.STEAM, 1000)
        assertEquals(a, b)
        assertTrue(a != sessionKey(5, SessionSource.PS, 1000))
        assertTrue(a != sessionKey(6, SessionSource.STEAM, 1000))
    }

    // ---- 保留已有编辑 ----

    @Test
    fun `保留编辑_本地评分与感想不被备份覆盖`() {
        val local = game(id = 1, rating = 5, thoughts = "神作", status = GameStatus.COMPLETED, favorite = true)
        val incoming = game(id = 99, rating = 2, thoughts = "一般", status = GameStatus.PAUSED, favorite = false)
        val merged = mergeGame(local, incoming, RestoreMode.KEEP_EDIT)
        assertEquals(5, merged.rating)
        assertEquals("神作", merged.thoughts)
        assertEquals(GameStatus.COMPLETED, merged.status)
        assertTrue(merged.favorite)
    }

    @Test
    fun `保留编辑_主键必须是本地的`() {
        val local = game(id = 1)
        val incoming = game(id = 99)
        assertEquals(1L, mergeGame(local, incoming, RestoreMode.KEEP_EDIT).id)
        assertEquals(1L, mergeGame(local, incoming, RestoreMode.OVERWRITE_MATCHED).id)
    }

    @Test
    fun `保留编辑_本地缺失的平台绑定从备份补上`() {
        val local = game(steamAppId = null, psnTitleId = null)
        val incoming = game(steamAppId = 1234, psnTitleId = "CUSA01399_00")
        val merged = mergeGame(local, incoming, RestoreMode.KEEP_EDIT)
        assertEquals(1234L, merged.steamAppId)
        assertEquals("CUSA01399_00", merged.psnTitleId)
    }

    @Test
    fun `保留编辑_已有平台绑定不被备份改指`() {
        val local = game(steamAppId = 1111)
        val incoming = game(steamAppId = 2222)
        assertEquals(1111L, mergeGame(local, incoming, RestoreMode.KEEP_EDIT).steamAppId)
    }

    @Test
    fun `累计时长单调_备份更旧也不会把时长改小`() {
        val local = game(steamPlaytimeMin = 9000)
        val incoming = game(steamPlaytimeMin = 6000)
        assertEquals(9000L, mergeGame(local, incoming, RestoreMode.KEEP_EDIT).steamPlaytimeMin)
        assertEquals(9000L, mergeGame(local, incoming, RestoreMode.OVERWRITE_MATCHED).steamPlaytimeMin)
    }

    @Test
    fun `累计时长单调_备份更新时取备份值`() {
        val local = game(steamPlaytimeMin = 6000)
        val incoming = game(steamPlaytimeMin = 9000)
        assertEquals(9000L, mergeGame(local, incoming, RestoreMode.KEEP_EDIT).steamPlaytimeMin)
    }

    @Test
    fun `累计时长任一边为null时取另一边`() {
        assertEquals(6000L, maxNullable(null, 6000L))
        assertEquals(6000L, maxNullable(6000L, null))
        assertNull(maxNullable(null, null))
    }

    // ---- 覆盖匹配记录 ----

    @Test
    fun `覆盖匹配_备份的编辑字段盖过本地`() {
        val local = game(id = 1, rating = 5, thoughts = "神作", status = GameStatus.COMPLETED)
        val incoming = game(id = 99, rating = 2, thoughts = "一般", status = GameStatus.PAUSED)
        val merged = mergeGame(local, incoming, RestoreMode.OVERWRITE_MATCHED)
        assertEquals(2, merged.rating)
        assertEquals("一般", merged.thoughts)
        assertEquals(GameStatus.PAUSED, merged.status)
    }

    @Test
    fun `覆盖匹配_备份缺平台绑定时保留本地的`() {
        val local = game(steamAppId = 1111, psnTitleId = "CUSA1")
        val incoming = game(steamAppId = null, psnTitleId = null)
        val merged = mergeGame(local, incoming, RestoreMode.OVERWRITE_MATCHED)
        assertEquals(1111L, merged.steamAppId)
        assertEquals("CUSA1", merged.psnTitleId)
    }

    // ---- 同步数据取新 ----

    @Test
    fun `同步时间更新的一方提供奖杯数据`() {
        val local = game(
            steamSyncedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
            trophyProgress = 10,
            trophyUpdatedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
        )
        val incoming = game(
            steamSyncedAt = LocalDateTime.of(2024, 6, 1, 0, 0),
            trophyProgress = 80,
            trophyUpdatedAt = LocalDateTime.of(2024, 6, 1, 0, 0),
        )
        val merged = mergeGame(local, incoming, RestoreMode.KEEP_EDIT)
        assertEquals(80, merged.trophyProgress)
        assertEquals(LocalDateTime.of(2024, 6, 1, 0, 0), merged.steamSyncedAt)
    }

    @Test
    fun `同步时间更旧的一方不覆盖奖杯`() {
        val local = game(
            steamSyncedAt = LocalDateTime.of(2024, 6, 1, 0, 0),
            trophyProgress = 80,
            trophyUpdatedAt = LocalDateTime.of(2024, 6, 1, 0, 0),
        )
        val incoming = game(
            steamSyncedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
            trophyProgress = 10,
            trophyUpdatedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
        )
        assertEquals(80, mergeGame(local, incoming, RestoreMode.KEEP_EDIT).trophyProgress)
    }

    @Test
    fun `都没有同步记录时视为备份更新`() {
        val local = game(steamSyncedAt = null)
        val incoming = game(steamSyncedAt = null)
        assertEquals(incoming, fresherSync(local, incoming))
    }

    @Test
    fun `最近同步时刻取三者最大`() {
        val g = game(
            steamSyncedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
            trophyUpdatedAt = LocalDateTime.of(2024, 5, 1, 0, 0),
        )
        assertEquals(LocalDateTime.of(2024, 5, 1, 0, 0), latestSyncAt(g))
        assertNull(latestSyncAt(game(steamSyncedAt = null, trophyUpdatedAt = null)))
    }

    // ---- 报告口径 ----

    @Test
    fun `报告_rowsWritten_是五类实际写入之和`() {
        val report = MergeReport(
            gamesAdded = 2, gamesMatched = 5, gamesUpdated = 1,
            sessionsAdded = 30, sessionsSkipped = 7,
            snapshotsMerged = 3, followsAdded = 1,
        )
        // matched 与 skipped 是「看过但没改」的计数，不该算进行数
        assertEquals(2 + 1 + 30 + 3 + 1, report.rowsWritten)
    }

    @Test
    fun `恢复模式的两档文案`() {
        assertEquals(2, RestoreMode.entries.size)
        assertTrue(RestoreMode.KEEP_EDIT.label.contains("保留"))
        assertTrue(RestoreMode.OVERWRITE_MATCHED.label.contains("覆盖"))
    }

    @Test
    fun `多平台游戏同时生成各平台名字键`() {
        val multi = game(platform = Platform.PC, steamAppId = null).copy(platformsCsv = "PC,SWITCH")
        val keys = gameKeys(multi)
        assertTrue("name:elden ring|PC" in keys)
        assertTrue("name:elden ring|SWITCH" in keys)
    }

    @Test
    fun `手动会话同起点但终点或备注不同不算重复`() {
        val a = sessionKey(1, SessionSource.MANUAL, 1000, 5000, "a")
        val b = sessionKey(1, SessionSource.MANUAL, 1000, 6000, "a")
        val c = sessionKey(1, SessionSource.MANUAL, 1000, 5000, "b")
        assertEquals(a, sessionKey(1, SessionSource.MANUAL, 1000, 5000, "a"))
        assertTrue(a != b && a != c)
    }

    @Test
    fun `合并保留编辑_平台取并集且不会降级`() {
        val local = game(platform = Platform.PC, steamAppId = null).copy(platformsCsv = "PC")
        val incoming = game(id = 2, platform = Platform.SWITCH, steamAppId = null).copy(platformsCsv = "PC,SWITCH")
        val merged = mergeGame(local, incoming, RestoreMode.KEEP_EDIT)
        assertTrue(merged.platformSet().containsAll(listOf(Platform.PC, Platform.SWITCH)))
        val overwrite = mergeGame(local, incoming, RestoreMode.OVERWRITE_MATCHED)
        assertTrue(overwrite.platformSet().containsAll(listOf(Platform.PC, Platform.SWITCH)))
    }

    @Test
    fun `保留编辑_各来源按自己的同步时间取新`() {
        val local = game(
            steamSyncedAt = LocalDateTime.of(2024, 6, 1, 0, 0),
            trophyProgress = 10,
            trophyUpdatedAt = LocalDateTime.of(2024, 1, 1, 0, 0),
        )
        val incoming = game(
            id = 99,
            steamSyncedAt = LocalDateTime.of(2024, 3, 1, 0, 0),
            trophyProgress = 80,
            trophyUpdatedAt = LocalDateTime.of(2024, 5, 1, 0, 0),
        )
        val merged = mergeGame(local, incoming, RestoreMode.KEEP_EDIT)
        assertEquals(LocalDateTime.of(2024, 6, 1, 0, 0), merged.steamSyncedAt)
        assertEquals(80, merged.trophyProgress)
        assertEquals(LocalDateTime.of(2024, 5, 1, 0, 0), merged.trophyUpdatedAt)
    }
}

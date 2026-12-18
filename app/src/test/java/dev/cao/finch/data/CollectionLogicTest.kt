package dev.cao.finch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 实体收藏（v0.33）的纯口径测试：金额解析/格式化、按币种合计、日期校验、
 * 筛选排序、备份合并语义与核心表校验。全部是 JVM 用例，不依赖 Android。
 */
class CollectionLogicTest {

    private fun item(
        uid: String,
        title: String = "游戏 $uid",
        platform: CollectionPlatform = CollectionPlatform.NS1,
        priceMinor: Long = 10000L,
        paidUnrecorded: Boolean = false,
        currency: CollectionCurrency = CollectionCurrency.CNY,
        acquiredDate: String? = null,
        addedAt: Long = 1000L,
    ) = CollectionItem(
        uid = uid,
        title = title,
        platform = platform,
        priceMinor = priceMinor,
        paidUnrecorded = paidUnrecorded,
        currency = currency,
        acquiredDate = acquiredDate,
        addedAt = addedAt,
        createdAt = addedAt,
    )

    // ---- 价格解析 ----

    @Test
    fun `价格解析_整数与小数与千分位`() {
        assertEquals(10000L, parseCollectionPriceMinor("100"))
        assertEquals(10050L, parseCollectionPriceMinor("100.5"))
        assertEquals(10050L, parseCollectionPriceMinor("100.50"))
        assertEquals(129899L, parseCollectionPriceMinor("1,298.99"))
        assertEquals(0L, parseCollectionPriceMinor("0"))
        assertEquals(5L, parseCollectionPriceMinor("0.05"))
    }

    @Test
    fun `价格解析_非法输入返回null`() {
        assertNull(parseCollectionPriceMinor(""))
        assertNull(parseCollectionPriceMinor("  "))
        assertNull(parseCollectionPriceMinor("-1"))
        assertNull(parseCollectionPriceMinor("1.234"))
        assertNull(parseCollectionPriceMinor("abc"))
        assertNull(parseCollectionPriceMinor("12..3"))
        assertNull(parseCollectionPriceMinor("1000000000")) // 10 位整数，超上限
        assertEquals(99_999_999_999L, parseCollectionPriceMinor("999999999.99"))
    }

    @Test
    fun `价格格式化_币种符号与小数位`() {
        assertEquals("0", formatCollectionAmount(0))
        assertEquals("0.05", formatCollectionAmount(5))
        assertEquals("123.45", formatCollectionAmount(12345))
        assertEquals("12,345.67", formatCollectionAmount(1_234_567))
        assertEquals("¥100", formatCollectionPrice(10000, CollectionCurrency.CNY, false))
        assertEquals("HK$388.50", formatCollectionPrice(38850, CollectionCurrency.HKD, false))
        assertEquals("价格未记录", formatCollectionPrice(0, CollectionCurrency.USD, true))
    }

    @Test
    fun `价格输入回填_不带符号且去掉多余的00`() {
        assertEquals("100", collectionPriceInput(10000))
        assertEquals("100.50", collectionPriceInput(10050))
        assertEquals("0.05", collectionPriceInput(5))
        assertEquals("0", collectionPriceInput(0))
    }

    @Test
    fun `币种合计_各币种分别相加_未记录不计入`() {
        val rows = listOf(
            item("a", priceMinor = 10000, currency = CollectionCurrency.CNY),
            item("b", priceMinor = 2550, currency = CollectionCurrency.CNY),
            item("c", priceMinor = 38800, currency = CollectionCurrency.HKD),
            item("d", priceMinor = 0, paidUnrecorded = true, currency = CollectionCurrency.USD),
            item("e", priceMinor = 0, currency = CollectionCurrency.JPY),
        )
        assertEquals("CNY ¥125.50 · HKD HK$388 · JPY ¥0", collectionTotals(rows))
        assertNull(collectionTotals(listOf(item("x", paidUnrecorded = true))))
        assertNull(collectionTotals(emptyList()))
    }

    @Test
    fun `平台计数_固定四档且含0`() {
        val counts = collectionPlatformCounts(
            listOf(
                item("a", platform = CollectionPlatform.NS1),
                item("b", platform = CollectionPlatform.PS5),
                item("c", platform = CollectionPlatform.PS5),
            )
        )
        assertEquals(
            mapOf(
                CollectionPlatform.NS1 to 1,
                CollectionPlatform.NS2 to 0,
                CollectionPlatform.PS4 to 0,
                CollectionPlatform.PS5 to 2,
            ),
            counts,
        )
    }

    // ---- 日期校验 ----

    @Test
    fun `购买日期_合法ISO与空串与非法`() {
        assertEquals("", normalizeCollectionDate("   "))
        assertEquals("2026-12-18", normalizeCollectionDate(" 2026-12-18 "))
        assertNull(normalizeCollectionDate("2026-2-3"))
        assertNull(normalizeCollectionDate("2026-02-30"))
        assertNull(normalizeCollectionDate("2026/12/18"))
        assertNull(normalizeCollectionDate("not-a-date"))
    }

    // ---- 筛选与排序 ----

    @Test
    fun `筛选_平台与搜索词忽略大小写`() {
        val rows = listOf(
            item("a", title = "God of War", platform = CollectionPlatform.PS5),
            item("b", title = "god of war ragnarok", platform = CollectionPlatform.PS4),
            item("c", title = "Splatoon 3", platform = CollectionPlatform.NS1),
        )
        assertEquals(
            listOf("a"),
            filterAndSortCollection(rows, CollectionPlatform.PS5, "  GOD ", CollectionSortMode.ADDED).map { it.uid },
        )
        assertEquals(
            setOf("a", "b", "c"),
            filterAndSortCollection(rows, null, "o", CollectionSortMode.ADDED).map { it.uid }.toSet(),
        )
        assertEquals(
            listOf("a", "b"),
            filterAndSortCollection(rows, null, "god", CollectionSortMode.ADDED).sortedBy { it.uid }.map { it.uid },
        )
    }

    @Test
    fun `排序_添加时间倒序`() {
        val rows = listOf(
            item("old", addedAt = 100),
            item("new", addedAt = 300),
            item("mid", addedAt = 200),
        )
        assertEquals(
            listOf("new", "mid", "old"),
            filterAndSortCollection(rows, null, "", CollectionSortMode.ADDED).map { it.uid },
        )
    }

    @Test
    fun `排序_入手价按币种分组组内从高到低_未记录垫底`() {
        val rows = listOf(
            item("cnyLow", priceMinor = 1000, currency = CollectionCurrency.CNY, addedAt = 1),
            item("cnyHigh", priceMinor = 30000, currency = CollectionCurrency.CNY, addedAt = 2),
            item("hkd", priceMinor = 38800, currency = CollectionCurrency.HKD, addedAt = 3),
            item("unrecorded", paidUnrecorded = true, currency = CollectionCurrency.HKD, addedAt = 4),
            item("jpy", priceMinor = 798000, currency = CollectionCurrency.JPY, addedAt = 5),
            item("usd", priceMinor = 6999, currency = CollectionCurrency.USD, addedAt = 6),
        )
        assertEquals(
            listOf("cnyHigh", "cnyLow", "hkd", "usd", "jpy", "unrecorded"),
            filterAndSortCollection(rows, null, "", CollectionSortMode.PRICE).map { it.uid },
        )
    }

    @Test
    fun `排序_购买日期新的在前_没有日期的垫底`() {
        val rows = listOf(
            item("none1", acquiredDate = null, addedAt = 900),
            item("old", acquiredDate = "2024-01-01", addedAt = 100),
            item("new", acquiredDate = "2026-12-18", addedAt = 50),
            item("none2", acquiredDate = "  ", addedAt = 1000),
        )
        assertEquals(
            listOf("new", "old", "none2", "none1"),
            filterAndSortCollection(rows, null, "", CollectionSortMode.PURCHASED).map { it.uid },
        )
    }

    @Test
    fun `排序_名称按字母顺序`() {
        val rows = listOf(
            item("b", title = "Beta", addedAt = 1),
            item("c", title = "Gamma", addedAt = 2),
            item("a", title = "Alpha", addedAt = 3),
        )
        assertEquals(
            listOf("a", "b", "c"),
            filterAndSortCollection(rows, null, "", CollectionSortMode.NAME).map { it.uid },
        )
    }

    // ---- 备份合并口径 ----

    @Test
    fun `合并_保留已有编辑时本机整条不被备份改动`() {
        val local = item("same", title = "本地标题", priceMinor = 10000, platform = CollectionPlatform.PS5)
        val incoming = item("same", title = "备份标题", priceMinor = 99999, platform = CollectionPlatform.NS1)
        assertEquals(local, mergeCollectionItem(local, incoming, RestoreMode.KEEP_EDIT))
    }

    @Test
    fun `合并_覆盖匹配记录时用备份整条覆盖但uid不变`() {
        val local = item("same", title = "本地标题", priceMinor = 10000, platform = CollectionPlatform.PS5)
        val incoming = item("same", title = "备份标题", priceMinor = 99999, platform = CollectionPlatform.NS1)
        val merged = mergeCollectionItem(local, incoming, RestoreMode.OVERWRITE_MATCHED)
        assertEquals("same", merged.uid)
        assertEquals("备份标题", merged.title)
        assertEquals(99999L, merged.priceMinor)
        assertEquals(CollectionPlatform.NS1, merged.platform)
        assertNotEquals(local, merged)
    }

    @Test
    fun `合并报告_rowsWritten_包含收藏新增与更新`() {
        val report = MergeReport(gamesAdded = 1, collectionAdded = 2, collectionUpdated = 3)
        assertEquals(6, report.rowsWritten)
    }

    @Test
    fun `备份核心表_24起要求收藏表_旧版本备份不要求`() {
        val old = setOf("games", "play_sessions", "playtime_snapshots", "release_follows")
        val full = old + "collection_items"
        // DB 23 及以前的备份根本没有 collection_items，必须照常通过校验
        assertEquals(emptyList<String>(), BackupManager.missingCoreTables(old, 23))
        assertEquals(emptyList<String>(), BackupManager.missingCoreTables(old, 12))
        // DB 24 起的备份必须带收藏表
        assertEquals(listOf("collection_items"), BackupManager.missingCoreTables(old, 24))
        assertEquals(emptyList<String>(), BackupManager.missingCoreTables(full, 24))
    }
}

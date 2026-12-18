package dev.cao.finch.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/**
 * Room 手写迁移链的端到端测试（Robolectric，JVM 可跑，无需设备）。
 *
 * 方法：用 app/schemas 的历史 schema JSON 建出「起始版本 v」的库并插样例行 →
 * Room 挂全量 MIGRATION_* 打开（Room 自带 schema 校验，迁移 SQL 与实体不一致会抛
 * IllegalStateException —— v0.15.0 的启动闪退就是这么炸的）→ 断言样例数据保留、列值正确。
 *
 * 覆盖起始版本 7..24 逐版升到 FINCH_DB_VERSION=25。
 * 1..6 无 schema JSON（schemas 从 7 起入库），无法起测，已在报告注明。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
// 原生 SQLite（nativeruntime JNI）替代 legacy 的 sqlite4java 解压加载：
// legacy 路径要把 sqlite4java.dll 解压到临时目录再 load，本开发机沙箱下该写盘被确定性拒绝；
// 原生模式不走解压，且对迁移测试更接近真机 SQLite 行为
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MigrationTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val dbName = "finch.db"

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    // ---- 起始版本 7..15 各一测（每个都是完整升级链到 v16）----

    @Test
    fun `v7升级到当前_数据保留`() = checkFrom(7)

    @Test
    fun `v8升级到当前_数据保留`() = checkFrom(8)

    @Test
    fun `v9升级到当前_数据保留`() = checkFrom(9)

    @Test
    fun `v10升级到当前_数据保留`() = checkFrom(10)

    @Test
    fun `v11升级到当前_数据保留`() = checkFrom(11)

    @Test
    fun `v12升级到当前_数据保留`() = checkFrom(12)

    @Test
    fun `v13升级到当前_数据保留`() = checkFrom(13)

    @Test
    fun `v14升级到当前_数据保留`() = checkFrom(14)

    @Test
    fun `v15升级到当前_数据保留`() = checkFrom(15)

    @Test
    fun `v16升级到当前_数据保留`() = checkFrom(16)

    @Test
    fun `v17升级到当前_数据保留`() = checkFrom(17)

    @Test
    fun `v18升级到当前_数据保留`() = checkFrom(18)

    @Test
    fun `v19升级到当前_数据保留`() = checkFrom(19)

    @Test
    fun `v20升级到当前_数据保留`() = checkFrom(20)

    @Test
    fun `v21升级到当前_数据保留`() = checkFrom(21)

    @Test
    fun `v22升级到当前_数据保留`() = checkFrom(22)

    @Test
    fun `v23升级到当前_数据保留`() = checkFrom(23)

    @Test
    fun `v24升级到当前_数据保留`() = checkFrom(24)

    // ---- 专项：24→25 收藏表加自动导入标记与隐藏墓碑（纯附加列，旧收藏默认手动、可见）----

    @Test
    fun `v24到25_收藏表新增自动标记与隐藏列_旧收藏保留`() {
        createOldDb(24)
        val room = openWithMigrations()
        try {
            runBlocking {
                val dao = room.collectionDao()
                val cols = mutableSetOf<String>()
                db(room).query("PRAGMA table_info(`collection_items`)").use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) cols += c.getString(nameIdx)
                }
                assertTrue(cols.contains("autoImported"))
                assertTrue(cols.contains("dismissed"))
                // v24 的旧收藏行升级后：字段不丢，默认是手动添加（autoImported=false）且可见
                val old = dao.byUid("seed-col-1")
                assertNotNull(old)
                assertEquals("旧收藏", old!!.title)
                assertEquals(CollectionPlatform.PS5, old.platform)
                assertEquals(29800L, old.priceMinor)
                assertEquals(CollectionCurrency.HKD, old.currency)
                assertEquals(false, old.autoImported)
                assertEquals(false, old.dismissed)
                // 新列可写：自动项 + 墓碑隐藏
                val auto = CollectionItem(
                    uid = "auto-1",
                    title = "自动加入的游戏",
                    platform = CollectionPlatform.NS1,
                    gameId = 7L,
                    paidUnrecorded = true,
                    autoImported = true,
                )
                dao.insertAll(listOf(auto))
                assertEquals(true, dao.byUid("auto-1")?.autoImported)
                dao.hideByUid("auto-1")
                assertEquals(true, dao.byUid("auto-1")?.dismissed)
                // observeAll 只出未隐藏的（旧收藏在，隐藏的 auto-1 不在）
                val visible = dao.observeAll().first().map { it.uid }
                assertEquals(listOf("seed-col-1"), visible)
                // 含墓碑的全量仍能看到隐藏项，自动同步据此不再重复添加
                assertEquals(setOf("seed-col-1", "auto-1"), dao.allIncludingDismissed().map { it.uid }.toSet())
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：23→24 新增收藏表（纯加表，不动既有四张表）----

    @Test
    fun `v23到24_收藏表新增可读写_旧数据保留`() {
        createOldDb(23)
        val room = openWithMigrations()
        try {
            runBlocking {
                val dao = room.collectionDao()
                assertEquals(0, dao.countAll())
                val item = CollectionItem(
                    uid = "u-1",
                    title = "战神：诸神黄昏",
                    platform = CollectionPlatform.PS5,
                    priceMinor = 39800L,
                    paidUnrecorded = false,
                    currency = CollectionCurrency.HKD,
                    acquiredDate = "2026-12-18",
                    source = "香港",
                    note = "首发",
                    addedAt = 1700000000000L,
                    createdAt = 1700000000000L,
                )
                dao.insert(item)
                assertEquals(item, dao.byUid("u-1"))
                assertEquals(1, dao.countAll())
                // 升级前的游戏/会话/关注数据都还在
                assertEquals(2, room.gameDao().count())
                assertEquals("Sample Follow", room.releaseFollowDao().byKey("k1")?.name)
                // 编辑（更新）与删除都能用
                dao.update(item.copy(note = "已改备注", platform = CollectionPlatform.NS2))
                assertEquals("已改备注", dao.byUid("u-1")?.note)
                assertEquals(CollectionPlatform.NS2, dao.byUid("u-1")?.platform)
                dao.deleteByUid("u-1")
                assertEquals(0, dao.countAll())
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：22→23 关注表补价格快照列 ----

    @Test
    fun `v22到23_关注表新增价格快照列_旧数据保留`() {
        createOldDb(22)
        val room = openWithMigrations()
        try {
            val db = room.openHelper.writableDatabase
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`release_follows`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) cols += c.getString(nameIdx)
            }
            // v0.29 愿望单页要显示价格/折扣，5 列全部必须加上
            listOf("priceText", "basePriceText", "discountText", "saleEndIso", "productId").forEach {
                assertTrue("release_follows 缺列 $it", cols.contains(it))
            }
            runBlocking {
                val f = room.releaseFollowDao().byKey("k1")!!
                assertEquals("Sample Follow", f.name)
                // 旧行没有价格快照，升级后应为 null 而不是崩溃
                assertEquals(null, f.priceText)
                assertEquals(null, f.discountText)
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：21→22 删掉会话标签列 ----

    @Test
    fun `v21到22_标签列被移除_备注与其余数据保留`() {
        createOldDb(21)
        val room = openWithMigrations()
        try {
            val db = room.openHelper.writableDatabase
            var hasTag = false
            var hasNote = false
            db.query("PRAGMA table_info(`play_sessions`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    when (c.getString(nameIdx)) {
                        "tag" -> hasTag = true
                        "note" -> hasNote = true
                    }
                }
            }
            assertTrue("v0.26.1 起 play_sessions 不应再有 tag 列", !hasTag)
            assertTrue("note 列必须活下来", hasNote)
            runBlocking {
                val sessions = room.sessionDao()
                val s = sessions.byId(1L)!!
                assertEquals(1L, s.gameId)
                assertEquals(42L, s.pauseAccumMs)
                assertEquals("旧备注", s.note)
                assertEquals(3_600_000L - 42L, sessions.totalMsForGame(1L))
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：18→19 删掉推算会话并移除 estimated 列 ----

    @Test
    fun `v18到19_推算会话被清掉_estimated列移除_真实会话保留`() {
        createOldDb(18)
        // v18 库里追加一条 estimated=1 的推算会话（云端累计摊出来的历史，日期是编的）
        val file = context.getDatabasePath(dbName)
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            insertRow(
                raw, "play_sessions", mapOf(
                    "id" to 2L, "gameId" to 1L,
                    "startTime" to 1698000000000L, "endTime" to 1718438400000L,
                    "source" to "PS", "pauseAccumMs" to 0L, "estimated" to 1L,
                )
            )
        } finally {
            raw.close()
        }
        val room = openWithMigrations()
        try {
            val db = room.openHelper.writableDatabase
            // estimated 列必须已从表结构里消失
            var hasEstimated = false
            db.query("PRAGMA table_info(`play_sessions`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == "estimated") hasEstimated = true
                }
            }
            assertEquals("estimated 列应已移除", false, hasEstimated)
            runBlocking {
                val sessions = room.sessionDao()
                // 推算会话被删除；本机真实计时会话原样保留
                assertEquals(null, sessions.byId(2L))
                val real = sessions.byId(1L)
                assertNotNull(real)
                assertEquals(42L, real!!.pauseAccumMs)
                // 累计口径现在只含真实会话，不再被推算历史撑大
                assertEquals(3_600_000L - 42L, sessions.totalMsForGame(1L))
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：15→16 重建 play_sessions 的 DDL 与索引 ----

    @Test
    fun `v15到16重建后_pauseAccumMs带DEFAULT0_两条索引齐全`() {
        createOldDb(15)
        val room = openWithMigrations()
        try {
            val db = room.openHelper.writableDatabase
            // pauseAccumMs 的 DDL 必须带 DEFAULT 0（与实体 defaultValue="0" 一致，升级装/新装统一）
            var dflt: String? = null
            db.query("PRAGMA table_info(`play_sessions`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                val dfltIdx = c.getColumnIndex("dflt_value")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == "pauseAccumMs") {
                        dflt = if (c.isNull(dfltIdx)) null else c.getString(dfltIdx)
                    }
                }
            }
            assertEquals("pauseAccumMs 的 DEFAULT 应为 0", "0", dflt)
            // 重建后两条索引必须回来
            val idx = mutableSetOf<String>()
            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name IN " +
                    "('index_play_sessions_gameId','index_play_sessions_startTime')"
            ).use { c ->
                while (c.moveToNext()) idx += c.getString(0)
            }
            assertEquals(setOf("index_play_sessions_gameId", "index_play_sessions_startTime"), idx)
            // 重建不丢数据、不丢暂停累计
            runBlocking {
                val s = room.sessionDao().byId(1L)
                assertNotNull(s)
                assertEquals(42L, s!!.pauseAccumMs)
            }
        } finally {
            room.close()
        }
    }

    // ---- 专项：20→21 备注列 ----

    @Test
    fun `v20到21_note列加入_老会话为null_可写入备注`() {
        createOldDb(20)
        val room = openWithMigrations()
        try {
            val db = room.openHelper.writableDatabase
            var hasNote = false
            var noteDefault: String? = null
            db.query("PRAGMA table_info(`play_sessions`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                val dfltIdx = c.getColumnIndex("dflt_value")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == "note") {
                        hasNote = true
                        noteDefault = if (c.isNull(dfltIdx)) null else c.getString(dfltIdx)
                    }
                }
            }
            assertTrue("v0.19.1 起 play_sessions 应有 note 列", hasNote)
            assertEquals(null, noteDefault)
            runBlocking {
                val sessions = room.sessionDao()
                assertEquals(null, sessions.byId(1L)!!.note)
                // 写备注后能读回；清空回到 null；时长口径不受备注影响
                sessions.update(sessions.byId(1L)!!.copy(note = "打到第三章"))
                assertEquals("打到第三章", sessions.byId(1L)!!.note)
                assertEquals(3_600_000L - 42L, sessions.totalMsForGame(1L))
                sessions.update(sessions.byId(1L)!!.copy(note = null))
                assertEquals(null, sessions.byId(1L)!!.note)
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `新装库直接建v25_可正常读写`() {
        // 无旧文件：Room 直接按实体建 v25（与迁移结果同构是 Room 校验口径统一的前提）
        val room = openWithMigrations()
        try {
            runBlocking {
                assertEquals(0, room.gameDao().count())
                assertTrue(room.sessionDao().totalMsForGame(1L) == 0L)
                // 新装的 v24 收藏表同样能写能读
                val item = CollectionItem(
                    uid = "fresh-1",
                    title = "新装样例收藏",
                    platform = CollectionPlatform.NS1,
                )
                room.collectionDao().insert(item)
                assertEquals(item, room.collectionDao().byUid("fresh-1"))
                assertEquals(false, room.collectionDao().byUid("fresh-1")?.autoImported)
                // 新装库直接可用（外键先建游戏）：会话能写能读
                val gid = room.gameDao().insert(Game(name = "新装样例", platform = Platform.PC))
                room.sessionDao().insert(
                    PlaySession(gameId = gid, startTime = java.time.LocalDateTime.now())
                )
                assertNotNull(room.sessionDao().byId(1L))
            }
        } finally {
            room.close()
        }
    }

    // ---- 断言主体：升级后样例行保留、列值符合该起始版本的演进语义 ----

    private fun checkFrom(version: Int) {
        createOldDb(version)
        val room = openWithMigrations()
        try {
            runBlocking {
                val games = room.gameDao()
                val sessions = room.sessionDao()
                val snaps = room.snapshotDao()

                assertEquals(2, games.count())
                val g1 = games.byId(1L)!!
                assertEquals("Sample Game", g1.name)
                assertEquals(Platform.PC, g1.platform)
                assertEquals(500L, g1.steamPlaytimeMin)

                val g2 = games.byId(2L)!!
                assertEquals("通关游戏", g2.name)
                assertEquals(Platform.SWITCH, g2.platform)
                assertEquals("0100ABCDEF000000", g2.switchAppId)
                if (version >= 8) {
                    // 7→8 才加这些列：v8+ 起点的样例值必须原样活过 10→11 / 13→14 / 15→16 三次重建
                    assertEquals(5, g2.rating)
                    assertEquals("好游戏", g2.thoughts)
                    assertEquals(true, g2.favorite)
                    assertEquals(true, g2.completed)
                    assertEquals(
                        1700001000000L,
                        g2.completedAt?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                    )
                } else {
                    assertEquals(null, g2.rating)
                    assertEquals(false, g2.favorite)
                }
                // hltbMainMin：11→12 加列；13→14 重建保留
                assertEquals(if (version >= 12) 360L else null, g2.hltbMainMin)
                // hltbExtra/hltb100：v13 起点插入过，但 13→14 重建按当年产品决策删除、14→15 加回为空；
                // 只有 v15+ 起点的值能活到现在
                assertEquals(if (version >= 15) 500L else null, g2.hltbExtraMin)
                assertEquals(if (version >= 15) 720L else null, g2.hltb100Min)

                // 会话：pauseAccumMs 在 v9 起点是 42，v7/8 起点经 8→9 ALTER 落默认 0
                val s = sessions.byId(1L)!!
                assertEquals(1L, s.gameId)
                assertEquals(if (version >= 9) 42L else 0L, s.pauseAccumMs)
                // 时长口径：endTime - startTime - pauseAccumMs（样例会话 1 小时）
                assertEquals(3_600_000L - s.pauseAccumMs, sessions.totalMsForGame(1L))

                // 快照保留
                val snap = snaps.byKey("steam", "steam:1")
                assertNotNull(snap)
                assertEquals(123L, snap!!.totalMin)

                // release_follows：DB 12 起才有（样例行只在 v12+ 起点插入；更早起点升级后表为空）
                val followName = db(room).query("SELECT name FROM release_follows WHERE `key` = 'k1'").use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
                if (version >= 12) assertEquals("Sample Follow", followName) else assertEquals(null, followName)
            }
        } finally {
            room.close()
        }
    }

    private fun db(room: FinchDatabase): androidx.sqlite.db.SupportSQLiteDatabase = room.openHelper.writableDatabase

    // ---- 旧版本库构建：按 schema JSON 的 createSql/indexSql 建表 + 插样例行 ----

    private fun schemaFile(version: Int): File =
        listOf("schemas", "app/schemas")
            .map { File("$it/dev.cao.finch.data.FinchDatabase/$version.json") }
            .firstOrNull { it.exists() }
            ?: error("找不到 schema JSON（v$version）——请先跑一次构建生成 app/schemas")

    private fun createOldDb(version: Int) {
        val database = JSONObject(schemaFile(version).readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = database.getJSONArray("entities")
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            db.execSQL("PRAGMA foreign_keys=OFF")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            seed(db)
            db.version = version
        } finally {
            db.close()
        }
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table))
            .use { it.moveToFirst() }

    /** 插样例行（含边界值）：values 里多余的列名自动忽略（旧版本无该列），NOT NULL 无默认列按类型补占位 */
    private fun seed(db: SQLiteDatabase) {
        if (tableExists(db, "games")) {
            insertRow(
                db, "games", mapOf(
                    "id" to 1L, "name" to "Sample Game", "platform" to "PC",
                    "createdAt" to 1700000000000L, "steamAppId" to 400L,
                    "steamPlaytimeMin" to 500L, "steamSyncedAt" to 1700000000000L,
                )
            )
            insertRow(
                db, "games", mapOf(
                    "id" to 2L, "name" to "通关游戏", "platform" to "SWITCH",
                    "createdAt" to 1700000600000L, "switchAppId" to "0100ABCDEF000000",
                    "favorite" to 1, "completed" to 1, "completedAt" to 1700001000000L,
                    "rating" to 5, "thoughts" to "好游戏",
                    "hltbMainMin" to 360L, "hltbExtraMin" to 500L, "hltb100Min" to 720L,
                    "igdbId" to 999L,
                )
            )
        }
        if (tableExists(db, "play_sessions")) {
            insertRow(
                db, "play_sessions", mapOf(
                    "id" to 1L, "gameId" to 1L,
                    "startTime" to 1700000000000L, "endTime" to 1700003600000L,
                    "source" to "TIMER", "pauseAccumMs" to 42L, "note" to "旧备注",
                )
            )
        }
        if (tableExists(db, "playtime_snapshots")) {
            insertRow(
                db, "playtime_snapshots", mapOf(
                    "id" to 1L, "source" to "steam", "refKey" to "steam:1",
                    "refName" to "Sample Game", "totalMin" to 123L, "at" to 1700000000000L,
                )
            )
        }
        if (tableExists(db, "release_follows")) {
            insertRow(
                db, "release_follows", mapOf(
                    "id" to 1L, "key" to "k1", "name" to "Sample Follow",
                    "source" to "bangumi", "notifyDays" to 3, "addedAt" to 1700000000000L,
                    "dateIso" to "2027-01-01",
                )
            )
        }
        if (tableExists(db, "collection_items")) {
            insertRow(
                db, "collection_items", mapOf(
                    "uid" to "seed-col-1", "title" to "旧收藏", "platform" to "PS5",
                    "priceMinor" to 29800L, "paidUnrecorded" to 0L, "currency" to "HKD",
                    "acquiredDate" to "2026-12-01", "source" to "香港", "note" to "老备注",
                    "addedAt" to 1700000000000L, "createdAt" to 1700000000000L,
                )
            )
        }
    }

    private fun insertRow(db: SQLiteDatabase, table: String, values: Map<String, Any?>) {
        val cv = ContentValues()
        db.rawQuery("PRAGMA table_info(`$table`)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            val typeIdx = c.getColumnIndex("type")
            val notNullIdx = c.getColumnIndex("notnull")
            val dfltIdx = c.getColumnIndex("dflt_value")
            while (c.moveToNext()) {
                val name = c.getString(nameIdx)
                val notNull = c.getInt(notNullIdx) == 1
                val hasDefault = !c.isNull(dfltIdx)
                when {
                    values.containsKey(name) -> put(cv, name, values[name])
                    // NOT NULL 且无默认且调用方没给值：按亲和性补占位（id 除外，交给自增）
                    notNull && !hasDefault && !name.equals("id", ignoreCase = true) -> {
                        val type = c.getString(typeIdx).uppercase()
                        put(
                            cv, name, when {
                                type.contains("INT") -> 0L
                                type.contains("REAL") || type.contains("FLOA") || type.contains("DOUB") -> 0.0
                                type.contains("BLOB") -> ByteArray(0)
                                else -> "x"
                            }
                        )
                    }
                    // 其余列留 NULL / 走默认
                }
            }
        }
        db.insertOrThrow(table, null, cv)
    }

    private fun put(cv: ContentValues, key: String, v: Any?) {
        when (v) {
            null -> cv.putNull(key)
            is Long -> cv.put(key, v)
            is Int -> cv.put(key, v)
            is Double -> cv.put(key, v)
            is String -> cv.put(key, v)
            is ByteArray -> cv.put(key, v)
            else -> error("不支持的绑定类型：${v::class}")
        }
    }

    /** 挂全量手写迁移打开 Room：迁移 SQL 与实体不一致时 Room 校验直接抛异常（测试要的断言点）。
     *  迁移链取自生产 [FinchDatabase.ALL_MIGRATIONS]，测试不再自己抄一份（v0.17 曾因两处不同步漏测 16→17） */
    private fun openWithMigrations(): FinchDatabase =
        Room.databaseBuilder(context, FinchDatabase::class.java, dbName)
            .addMigrations(*FinchDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
}

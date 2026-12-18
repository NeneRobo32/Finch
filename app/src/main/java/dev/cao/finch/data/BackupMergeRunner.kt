package dev.cao.finch.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipInputStream

/**
 * 合并恢复执行器（v0.30）：把备份库里的数据**并进**当前库，而不是覆盖。
 *
 * 与 [BackupManager] 的分工：那边负责「整库覆盖」（关库、替换文件、重启进程），
 * 这边负责「合并且不重启」—— 全程走 Room 事务，进程保持存活，恢复完立刻能继续用。
 *
 * 流程：`readSummary`（只读，给弹窗确认）→ `merge`（事务内写）。
 * 读取阶段任何异常都不会动到当前库。
 */
object BackupMergeRunner {

    private const val DB_NAME = "finch.db"
    private const val DB_ENTRY = "finch.db"
    private const val META_ENTRY = "meta.json"

    /** 解压上限，与 `BackupManager.MAX_DB_BYTES` 同口径 */
    private const val MAX_DB_BYTES = 200L * 1024 * 1024
    private const val MAX_META_BYTES = 64L * 1024

    private data class BackupMeta(val app: String?, val version: Int?, val exportedAt: String?)

    /** 备份里读出来的各张表；[close] 负责关只读连接并删临时文件 */
    private class BackupSnapshot(
        val schemaVersion: Int,
        val exportedAt: String?,
        val games: List<Game>,
        val sessions: List<PlaySession>,
        val snapshots: List<PlaytimeSnapshot>,
        val follows: List<ReleaseFollow>,
        val collection: List<CollectionItem>,
        val close: () -> Unit,
    )

    /** 备份文件概览：选完文件先让用户看清「里面有什么」，再选恢复方式 */
    fun readSummary(context: Context, zipFile: File): BackupSummary {
        val backup = openBackup(context, zipFile)
        return try {
            BackupSummary(
                schemaVersion = backup.schemaVersion,
                exportedAt = backup.exportedAt,
                gameCount = backup.games.size,
                sessionCount = backup.sessions.size,
                followCount = backup.follows.size,
                // 概览只数可见藏品（隐藏墓碑仅用于防自动同步重复加回，不打扰用户感知）
                collectionCount = backup.collection.count { !it.dismissed },
                sampleNames = backup.games.sortedByDescending { it.createdAt }.take(3).map { it.name },
            )
        } finally {
            backup.close()
        }
    }

    /**
     * 把备份并进当前库。整体一个事务：任一行失败全部回滚，不留半套数据
     * （与 `SyncEngine` 的 `withTransaction` 同约定）。
     */
    suspend fun merge(
        context: Context,
        db: FinchDatabase,
        zipFile: File,
        mode: RestoreMode,
    ): MergeReport {
        val backup = openBackup(context, zipFile)
        try {
            return db.withTransaction {
                val gameDao = db.gameDao()
                val sessionDao = db.sessionDao()
                val snapshotDao = db.snapshotDao()
                val followDao = db.releaseFollowDao()
                val collectionDao = db.collectionDao()

                // 备份旧 id → 当前库 id，会话靠它重新挂外键
                val idMap = HashMap<Long, Long>(backup.games.size * 2)
                val index = HashMap<String, Game>().apply { putAll(localGameIndex(gameDao.all())) }

                var gamesAdded = 0
                var gamesMatched = 0
                var gamesUpdated = 0

                for (incoming in backup.games) {
                    val local = matchLocalGame(gameKeys(incoming), index)
                    if (local == null) {
                        val newId = gameDao.insert(incoming.copy(id = 0))
                        val inserted = incoming.copy(id = newId)
                        idMap[incoming.id] = newId
                        // 同批后续条目要能匹配到刚插入的这条（备份内部可能有重复来源行）
                        for (key in gameKeys(inserted)) index.putIfAbsent(key, inserted)
                        gamesAdded++
                    } else {
                        idMap[incoming.id] = local.id
                        val merged = mergeGame(local, incoming, mode)
                        if (merged != local) {
                            gameDao.update(merged)
                            gamesUpdated++
                        }
                        gamesMatched++
                    }
                }

                // 会话：按「目标 gameId + 来源 + 起点」去重，只补本地没有的
                val present = HashSet<String>(sessionDao.countAll() * 2)
                for (existing in sessionDao.allSessions()) {
                    present += sessionKey(
                        existing.gameId, existing.source, toMillis(existing.startTime),
                        existing.endTime?.let(::toMillis), existing.note,
                    )
                }
                var sessionsAdded = 0
                var sessionsSkipped = 0
                for (incoming in backup.sessions) {
                    val target = idMap[incoming.gameId] ?: continue
                    val key = sessionKey(
                        target, incoming.source, toMillis(incoming.startTime),
                        incoming.endTime?.let(::toMillis), incoming.note,
                    )
                    if (!present.add(key)) {
                        sessionsSkipped++
                        continue
                    }
                    sessionDao.insert(incoming.copy(id = 0, gameId = target))
                    sessionsAdded++
                }

                // 平台累计快照：source+refKey 唯一，按「累计取大、时间取新」合并
                var snapshotsMerged = 0
                for (incoming in backup.snapshots) {
                    val local = snapshotDao.byKey(incoming.source, incoming.refKey)
                    if (local == null) {
                        snapshotDao.insert(incoming.copy(id = 0))
                        snapshotsMerged++
                    } else {
                        val total = maxOf(local.totalMin, incoming.totalMin)
                        val at = if (incoming.at.isAfter(local.at)) incoming.at else local.at
                        if (total != local.totalMin || at != local.at) {
                            snapshotDao.insert(local.copy(totalMin = total, at = at))
                            snapshotsMerged++
                        }
                    }
                }

                // 愿望单：key 唯一，已存在就让位给本地（关注是人为动作，不该被备份覆盖）
                var followsAdded = 0
                for (incoming in backup.follows) {
                    if (followDao.byKey(incoming.key) != null) continue
                    followDao.insert(incoming.copy(id = 0))
                    followsAdded++
                }

                // 实体收藏（v0.33）：按 uid 认同一条；本机没有就补入，已有按恢复模式决定
                // 保留本地或让备份覆盖。只补不删，本机独有的藏品原样保留。
                var collectionAdded = 0
                var collectionUpdated = 0
                for (incoming in backup.collection) {
                    val local = collectionDao.byUid(incoming.uid)
                    if (local == null) {
                        collectionDao.insert(incoming)
                        collectionAdded++
                    } else {
                        val merged = mergeCollectionItem(local, incoming, mode)
                        if (merged != local) {
                            collectionDao.update(merged)
                            collectionUpdated++
                        }
                    }
                }

                MergeReport(
                    gamesAdded = gamesAdded,
                    gamesMatched = gamesMatched,
                    gamesUpdated = gamesUpdated,
                    sessionsAdded = sessionsAdded,
                    sessionsSkipped = sessionsSkipped,
                    snapshotsMerged = snapshotsMerged,
                    followsAdded = followsAdded,
                    collectionAdded = collectionAdded,
                    collectionUpdated = collectionUpdated,
                )
            }
        } finally {
            backup.close()
        }
    }

    // ---------------------------------------------------------------- 备份读取

    /**
     * 解包 → 打开备份库（只读）→ 读四张表。核心表判据复用 [BackupManager.missingCoreTables]，
     * 保证「哪些文件算 Finch 备份」全工程只有一套。
     */
    private fun openBackup(context: Context, zipFile: File): BackupSnapshot {
        val meta = readMeta(zipFile)
        val metaVersion = meta.version ?: -1
        BackupManager.validateBackupMeta(meta.app, metaVersion, FINCH_DB_VERSION)?.let { throw IOException(it) }
        val extracted = File(context.cacheDir, "merge-$DB_NAME")
        extracted.delete()
        unzip(zipFile, extracted)
        val sqlite = SQLiteDatabase.openDatabase(
            extracted.absolutePath, null, SQLiteDatabase.OPEN_READONLY,
        )
        val close: () -> Unit = {
            runCatching { sqlite.close() }
            extracted.delete()
            Unit
        }
        try {
            if (sqlite.version > FINCH_DB_VERSION || sqlite.version != metaVersion) {
                throw IOException("备份元信息与数据库版本不一致（meta v$metaVersion / db v${sqlite.version}）")
            }
            val present = CORE_TABLES.filter { hasTable(sqlite, it) }.toSet()
            val missing = BackupManager.missingCoreTables(present, sqlite.version)
            if (missing.isNotEmpty()) {
                throw IOException("备份缺少核心表（${missing.joinToString()}），不是 Finch 备份")
            }
            return BackupSnapshot(
                schemaVersion = sqlite.version,
                exportedAt = meta.exportedAt,
                games = readGames(sqlite),
                sessions = readSessions(sqlite),
                snapshots = readSnapshots(sqlite),
                follows = if (hasTable(sqlite, "release_follows")) readFollows(sqlite) else emptyList(),
                collection = if (hasTable(sqlite, "collection_items")) readCollection(sqlite) else emptyList(),
                close = close,
            )
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private val CORE_TABLES =
        listOf("games", "play_sessions", "playtime_snapshots", "release_follows", "collection_items")

    private fun hasTable(db: SQLiteDatabase, name: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name))
            .use { it.moveToFirst() }

    /** 备份 meta.json；缺失或损坏抛异常，读取前限制条目大小。 */
    private fun readMeta(zipFile: File): BackupMeta {
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == META_ENTRY) {
                        val text = BackupManager.readEntryLimited(zip, MAX_META_BYTES, META_ENTRY).toString(Charsets.UTF_8)
                        zip.closeEntry()
                        val json = org.json.JSONObject(text)
                        val app = if (json.has("app") && !json.isNull("app")) json.optString("app") else null
                        val version = if (json.has("schemaVersion")) json.optInt("schemaVersion") else null
                        val exported = if (json.has("exportedAt")) json.optString("exportedAt") else null
                        return BackupMeta(app, version, exported)
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            throw IOException("备份里的 $META_ENTRY 读取失败", e)
        }
        throw IOException("备份里没有 $META_ENTRY，不是 Finch 备份")
    }

    private fun unzip(zipFile: File, out: File) {
        var found = false
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == DB_ENTRY) {
                        out.outputStream().use { os ->
                            BackupManager.copyLimited(zip, os, MAX_DB_BYTES, "备份数据库")
                        }
                        found = true
                    }
                    zip.closeEntry()
                    if (found) break
                }
            }
        } catch (e: IOException) {
            out.delete()
            throw e
        } catch (e: Exception) {
            out.delete()
            throw IOException("备份文件读取失败（不是有效的 zip）", e)
        }
        if (!found) {
            out.delete()
            throw IOException("备份里没有 $DB_ENTRY，不是 Finch 备份")
        }
        val header = ByteArray(16)
        out.inputStream().use { it.read(header) }
        if (!String(header, Charsets.US_ASCII).startsWith("SQLite format 3")) {
            out.delete()
            throw IOException("备份文件不完整或不是 Finch 备份")
        }
    }

    // ---------------------------------------------------------------- 行读取
    // 全部用 getColumnIndex 而非 getColumnIndexOrThrow：旧版备份可能没有 v0.29 之后才加的列

    private fun readGames(db: SQLiteDatabase): List<Game> = db.rawQuery(
        "SELECT * FROM games ORDER BY id", null,
    ).use { c ->
        val out = ArrayList<Game>(c.count)
        while (c.moveToNext()) {
            out += Game(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                name = c.str("name") ?: continue,
                platform = c.str("platform")?.let { runCatching { Platform.valueOf(it) }.getOrNull() } ?: Platform.PC,
                platformsCsv = c.str("platformsCsv"),
                coverUrl = c.str("coverUrl"),
                bangumiId = c.long("bangumiId"),
                createdAt = c.time("createdAt") ?: LocalDateTime.now(),
                steamAppId = c.long("steamAppId"),
                steamPlaytimeMin = c.long("steamPlaytimeMin"),
                steamSyncedAt = c.time("steamSyncedAt"),
                switchAppId = c.str("switchAppId"),
                psnTitleId = c.str("psnTitleId"),
                psnPlaytimeMin = c.long("psnPlaytimeMin"),
                psnSyncedAt = c.time("psnSyncedAt"),
                favorite = c.int("favorite") == 1,
                completed = c.int("completed") == 1,
                completedAt = c.time("completedAt"),
                rating = c.int("rating"),
                thoughts = c.str("thoughts"),
                status = c.str("status")?.let { GameStatus.fromNameOrDefault(it) },
                statusUpdatedAt = c.time("statusUpdatedAt"),
                hltbMainMin = c.long("hltbMainMin"),
                hltbExtraMin = c.long("hltbExtraMin"),
                hltb100Min = c.long("hltb100Min"),
                trophyPlatinum = c.int("trophyPlatinum"),
                trophyGold = c.int("trophyGold"),
                trophySilver = c.int("trophySilver"),
                trophyBronze = c.int("trophyBronze"),
                trophyProgress = c.int("trophyProgress"),
                trophyUpdatedAt = c.time("trophyUpdatedAt"),
            )
        }
        out
    }

    private fun readSessions(db: SQLiteDatabase): List<PlaySession> = db.rawQuery(
        "SELECT * FROM play_sessions ORDER BY id", null,
    ).use { c ->
        val out = ArrayList<PlaySession>(c.count)
        val estimatedCol = c.getColumnIndex("estimated")
        while (c.moveToNext()) {
            val start = c.time("startTime") ?: continue
            val end = c.time("endTime") ?: continue // 备份里的进行中会话不能变成幽灵计时
            // 旧版对账摊出的估算会话早已在 DB19 清除，合并恢复也不能把它们拌回来
            if (estimatedCol >= 0 && !c.isNull(estimatedCol) && c.getInt(estimatedCol) == 1) continue
            val source = c.str("source")?.let { name ->
                SessionSource.entries.firstOrNull { it.name == name }
            } ?: continue // 未知来源不能静默降级为 MANUAL，避免污染去重键
            out += PlaySession(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                gameId = c.getLong(c.getColumnIndexOrThrow("gameId")),
                startTime = start,
                endTime = end,
                source = source,
                pauseAccumMs = c.long("pauseAccumMs") ?: 0L,
                pauseStartedAt = c.time("pauseStartedAt"),
                note = c.str("note"),
            )
        }
        out
    }

    private fun readSnapshots(db: SQLiteDatabase): List<PlaytimeSnapshot> = db.rawQuery(
        "SELECT * FROM playtime_snapshots ORDER BY id", null,
    ).use { c ->
        val out = ArrayList<PlaytimeSnapshot>(c.count)
        while (c.moveToNext()) {
            val source = c.str("source") ?: continue
            val refKey = c.str("refKey") ?: continue
            out += PlaytimeSnapshot(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                source = source,
                refKey = refKey,
                refName = c.str("refName") ?: "",
                totalMin = c.long("totalMin") ?: 0L,
                at = c.time("at") ?: LocalDateTime.now(),
            )
        }
        out
    }

    private fun readFollows(db: SQLiteDatabase): List<ReleaseFollow> = db.rawQuery(
        "SELECT * FROM release_follows ORDER BY id", null,
    ).use { c ->
        val out = ArrayList<ReleaseFollow>(c.count)
        while (c.moveToNext()) {
            val key = c.str("key") ?: continue
            out += ReleaseFollow(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                key = key,
                name = c.str("name") ?: "",
                coverUrl = c.str("coverUrl"),
                dateIso = c.str("dateIso"),
                source = c.str("source") ?: "",
                notifyDays = c.int("notifyDays") ?: 3,
                addedAt = c.long("addedAt") ?: System.currentTimeMillis(),
                notifiedFor = c.str("notifiedFor"),
                priceText = c.str("priceText"),
                basePriceText = c.str("basePriceText"),
                discountText = c.str("discountText"),
                saleEndIso = c.str("saleEndIso"),
                productId = c.str("productId"),
            )
        }
        out
    }

    /** 实体收藏表（v0.33 / DB 24 起才有；旧备份在 openBackup 里已按缺表返回空） */
    private fun readCollection(db: SQLiteDatabase): List<CollectionItem> = db.rawQuery(
        "SELECT * FROM collection_items ORDER BY addedAt DESC, uid ASC", null,
    ).use { c ->
        val out = ArrayList<CollectionItem>(c.count)
        while (c.moveToNext()) {
            val uid = c.str("uid") ?: continue
            val title = c.str("title") ?: continue
            val platform = CollectionPlatform.fromName(c.str("platform")) ?: continue
            val currency = CollectionCurrency.fromName(c.str("currency")) ?: CollectionCurrency.CNY
            val price = c.long("priceMinor") ?: 0L
            val unrecorded = c.int("paidUnrecorded") == 1
            out += CollectionItem(
                uid = uid,
                title = title,
                platform = platform,
                catalogId = c.str("catalogId"),
                gameId = c.long("gameId"),
                coverUrl = c.str("coverUrl"),
                priceMinor = if (unrecorded) 0L else price.coerceAtLeast(0L),
                paidUnrecorded = unrecorded,
                currency = currency,
                acquiredDate = c.str("acquiredDate"),
                source = c.str("source"),
                note = c.str("note"),
                addedAt = c.long("addedAt") ?: System.currentTimeMillis(),
                createdAt = c.long("createdAt") ?: System.currentTimeMillis(),
                // v0.34 新列：旧备份（schema 24）没有这两列，缺省按手动添加 / 未隐藏处理
                autoImported = c.int("autoImported") == 1,
                dismissed = c.int("dismissed") == 1,
            )
        }
        out
    }

    // ---------------------------------------------------------------- 游标助手

    private fun Cursor.str(name: String): String? {
        val i = getColumnIndex(name)
        return if (i < 0 || isNull(i)) null else getString(i)
    }

    private fun Cursor.long(name: String): Long? {
        val i = getColumnIndex(name)
        return if (i < 0 || isNull(i)) null else getLong(i)
    }

    private fun Cursor.int(name: String): Int? {
        val i = getColumnIndex(name)
        return if (i < 0 || isNull(i)) null else getInt(i)
    }

    private fun Cursor.time(name: String): LocalDateTime? {
        val i = getColumnIndex(name)
        if (i < 0 || isNull(i)) return null
        return Instant.ofEpochMilli(getLong(i)).atZone(ZoneId.systemDefault()).toLocalDateTime()
    }

    private fun toMillis(value: LocalDateTime): Long =
        value.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

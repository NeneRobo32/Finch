package dev.cao.finch.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
import dev.cao.finch.FinchApp
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 数据备份/恢复：把 Room 数据库（finch.db）打包成 zip 导出，导入时校验后整库替换。
 *
 * - 导出优先 `VACUUM INTO` 生成一致性快照（WAL 内容一并固化）；旧 SQLite 设备
 *   （低于 3.27 无 VACUUM INTO）回退 `wal_checkpoint(FULL)` + 拷贝主文件。
 * - zip 里只有 finch.db + meta.json，**不含** Steam Key / Switch token 等密钥
 *   （它们在 finch_settings.xml，且已被备份规则排除）。
 * - 恢复会覆盖当前全部游玩记录，成功后由调用方重启进程让 Room 重新挂库。
 * - v0.16 自动备份：同一套打包流程定期写应用私有目录（[autoBackup]），保留最近 4 份。
 */
object BackupManager {

    private const val DB_NAME = "finch.db"
    private const val DB_ENTRY = "finch.db"
    private const val META_ENTRY = "meta.json"

    /** 自动备份目录（filesDir 下，随应用私有；换机/卸载前请手动导出）与保留份数 */
    private const val AUTO_BACKUP_DIR = "auto_backups"
    private const val AUTO_BACKUP_KEEP = 4

    /** 单份备份解压上限：正常库 < 50MB，留 4 倍余量。审查 S3 */
    private const val MAX_DB_BYTES = 200L * 1024 * 1024

    /** 原始 zip 与 meta 条目的大小上限：zip 会先落缓存，meta 会进堆，不能等解压后再判断 */
    internal const val MAX_ARCHIVE_BYTES = 200L * 1024 * 1024
    private const val MAX_META_BYTES = 64L * 1024

    /** 备份必备核心表全集（release_follows 自 DB 12 起、collection_items 自 DB 24 起才有） */
    private val CORE_TABLES =
        listOf("games", "play_sessions", "playtime_snapshots", "release_follows", "collection_items")

    /** 备份应含核心表中缺失的部分（纯函数，单测直接调用）：
     *  [schemaVersion] ≥ 12 还须有 release_follows（DB 12 才建表）；
     *  [schemaVersion] ≥ 24 还须有 collection_items（DB 24 才建表，旧备份缺表照常可导） */
    internal fun missingCoreTables(presentTables: Set<String>, schemaVersion: Int): List<String> {
        val required = mutableListOf("games", "play_sessions", "playtime_snapshots")
        if (schemaVersion >= 12) required += "release_follows"
        if (schemaVersion >= 24) required += "collection_items"
        return required.filterNot { it in presentTables }
    }

    /** 备份 meta.json 头部校验（纯函数，单测直接调用）：返回错误文案，null = 通过 */
    internal fun validateBackupMeta(app: String?, metaVersion: Int, maxVersion: Int): String? = when {
        app != "finch" -> "备份文件不完整或不是 Finch 备份"
        metaVersion > maxVersion -> "备份来自更新版本的应用（schema v$metaVersion > v$maxVersion），请先升级 App"
        else -> null
    }

    /** 导出到 SAF Uri（用户通过系统文件选择器选位置），返回写入的字节数 */
    suspend fun export(context: Context, db: FinchDatabase, target: Uri): Long {
        val out = context.contentResolver.openOutputStream(target)
            ?: throw IOException("无法写入所选位置")
        return out.use { writeBackupZip(context, db, it) }
    }

    /** 导出到本地临时 zip（WebDAV 上传用）：全程流式写文件，避免整库 ByteArray 进堆。 */
    suspend fun exportToFile(context: Context, db: FinchDatabase, target: File): Long =
        target.outputStream().buffered().use { writeBackupZip(context, db, it) }

    /** 从任意 zip 文件恢复；调用方负责临时文件生命周期。 */
    fun restoreFromFile(context: Context, db: FinchDatabase, zipFile: File) {
        restoreFromZip(context, db, zipFile)
    }

    /** 自动备份（v0.16）：整库 zip 写应用私有目录，保留最近 [AUTO_BACKUP_KEEP] 份，返回写入字节数 */
    suspend fun autoBackup(context: Context, db: FinchDatabase): Long {
        val dir = File(context.filesDir, AUTO_BACKUP_DIR).apply { mkdirs() }
        // 文件名含定长时间戳：按名排序即按时间排序（保留策略与最近份选取共用该口径）
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val target = File(dir, "finch-auto-$stamp.zip")
        val tmp = File(dir, "finch-auto-$stamp.zip.tmp")
        val bytes = try {
            val written = tmp.outputStream().buffered().use { writeBackupZip(context, db, it) }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            written
        } catch (e: Exception) {
            tmp.delete() // 半截 zip 不留在备份目录，免得恢复时踩雷
            if (!target.exists() || target.length() == 0L) target.delete()
            throw e
        }
        pruneAutoBackups(autoBackupFiles(context), AUTO_BACKUP_KEEP).forEach { it.delete() }
        return bytes
    }

    /** 自动备份保留策略（纯函数，单测直接调用）：按文件名（含时间戳）排序后返回应删除的旧备份 */
    internal fun pruneAutoBackups(files: List<File>, keep: Int): List<File> =
        files.sortedBy { it.name }.dropLast(keep.coerceAtLeast(0))

    /** 最近一份自动备份（没有则 null） */
    private fun autoBackupFiles(context: Context): List<File> =
        File(context.filesDir, AUTO_BACKUP_DIR).listFiles()?.filter {
            it.isFile && it.name.startsWith("finch-auto-") && it.name.endsWith(".zip")
        } ?: emptyList()

    fun latestAutoBackup(context: Context): File? = autoBackupFiles(context).maxByOrNull { it.name }

    /** 从最近一份自动备份恢复：校验 → 整库替换 → 重启应用（成功路径不返回） */
    fun restoreLatestAutoBackup(context: Context, db: FinchDatabase) {
        val candidates = autoBackupFiles(context).sortedByDescending { it.name }
        if (candidates.isEmpty()) throw IOException("还没有自动备份")
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                validate(candidate) // 先只读校验；只有通过后才允许关库替换
                restoreFromZip(context, db, candidate)
                return
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IOException("自动备份都不可用：${lastError?.message ?: "未知错误"}", lastError)
    }

    /** 备份打包主流程：一致性快照 + zip（finch.db + meta.json），返回写入的字节数 */
    private suspend fun writeBackupZip(context: Context, db: FinchDatabase, out: OutputStream): Long {
        val dbFile = context.getDatabasePath(DB_NAME)
        if (!dbFile.exists()) throw IOException("数据库文件不存在")
        // 一致性快照：优先 VACUUM INTO（SQLite 3.27+），checkpoint 与拷贝之间不会撕裂；
        // 旧设备系统 SQLite 可能低于 3.27（minSdk 26），捕获异常回退 WAL checkpoint + 拷贝
        val snapshot = File(context.cacheDir, "export-$DB_NAME")
        snapshot.delete()
        val useSnapshot = try {
            db.openHelper.writableDatabase.execSQL(
                "VACUUM INTO '${snapshot.absolutePath.replace("'", "''")}'"
            )
            true
        } catch (e: Exception) {
            snapshot.delete()
            // 回退：把 -wal 里的数据回写进主文件，再直接拷主文件
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            false
        }
        try {
            var written = 0L
            val meta = JSONObject()
                .put("app", "finch")
                .put("schemaVersion", db.openHelper.writableDatabase.version)
                .put("exportedAt", LocalDateTime.now().toString())
            val metaBytes = meta.toString().toByteArray(Charsets.UTF_8)
            suspend fun writeZip(src: File) {
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry(DB_ENTRY))
                    src.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                    written += src.length()
                    zip.putNextEntry(ZipEntry(META_ENTRY))
                    zip.write(metaBytes)
                    zip.closeEntry()
                    written += metaBytes.size
                }
            }
            if (useSnapshot) {
                writeZip(snapshot)
            } else {
                // 旧 SQLite 没有 VACUUM INTO：先完整 checkpoint 并检查结果，再在同一 Room
                // 写事务内复制主库，阻断拷贝期间的并发写入。checkpoint 失败就明确报错，绝不静默导坏包。
                checkpointTruncate(db)?.let { throw IOException("备份导出失败：数据库 checkpoint 未完成（$it）") }
                db.withTransaction { writeZip(dbFile) }
            }
            return written
        } finally {
            snapshot.delete()
        }
    }

    /** 执行 TRUNCATE checkpoint；成功返回 null，失败返回可读原因。旧版/非 WAL 库允许无日志。 */
    private fun checkpointTruncate(db: FinchDatabase): String? = try {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
            if (!c.moveToFirst()) return "无返回"
            val busy = c.getInt(0)
            val log = if (c.columnCount > 1) c.getInt(1) else 0
            val done = if (c.columnCount > 2) c.getInt(2) else log
            if (busy != 0) "busy=$busy" else if (log > 0 && done != log) "checkpointed=$done/$log" else null
        }
    } catch (e: Exception) {
        e.message ?: e.javaClass.simpleName
    }

    /**
     * 从 SAF Uri 恢复：校验 → 解包 → 关库 → 覆盖 finch.db（清除 -wal/-shm）→ 重启进程。
     * 成功路径不返回（进程重启）；失败抛异常由调用方提示。
     */
    fun restore(context: Context, db: FinchDatabase, source: Uri) {
        // SAF 流只能顺序读一次，先落成临时文件再校验、再覆盖
        val tmp = File(context.cacheDir, "restore-$DB_NAME")
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                tmp.outputStream().use { output -> copyLimited(input, output, MAX_ARCHIVE_BYTES, "所选备份文件") }
            } ?: throw IOException("无法读取所选文件")
            restoreFromZip(context, db, tmp)
        } finally {
            tmp.delete()
        }
    }

    /**
     * 恢复主流程（SAF 导入与自动备份共用）：校验 → 解包 → 关库 → 覆盖 finch.db → 重启进程。
     * 不删除 [zipFile]（临时文件生命周期归调用方管）；成功路径不返回（进程重启）。
     */
    private fun restoreFromZip(context: Context, db: FinchDatabase, zipFile: File) {
        val backupVersion = validate(zipFile)
        if (backupVersion > FINCH_DB_VERSION) {
            throw IOException("备份来自更新版本的应用（schema v$backupVersion > v$FINCH_DB_VERSION），请先升级 App")
        }
        // 先解包（此时失败 Room 仍可用），全部校验通过后才关库替换
        val extracted = unzipDb(zipFile, context.cacheDir)
        val dbFile = context.getDatabasePath(DB_NAME)
        db.close()
        val oldBackup = File(dbFile.parentFile, "$DB_NAME.bak")
        oldBackup.delete()
        val hadOld = dbFile.exists()
        val movedOld = hadOld && dbFile.renameTo(oldBackup)
        try {
            if (hadOld && !movedOld) dbFile.delete()
            if (!extracted.renameTo(dbFile)) {
                // rename 跨目录可能失败，退化成复制
                extracted.copyTo(dbFile, overwrite = true)
                extracted.delete()
            }
            // 清掉旧 WAL/SHM，避免旧事务日志污染新库
            File(dbFile.parentFile, "$DB_NAME-wal").delete()
            File(dbFile.parentFile, "$DB_NAME-shm").delete()
            oldBackup.delete()
        } catch (e: Exception) {
            // 替换失败尽量恢复旧库；Room 已关闭，仍重启让下一次启动重新挂载。
            runCatching {
                dbFile.delete()
                if (movedOld && oldBackup.exists()) oldBackup.renameTo(dbFile)
            }
            // 替换阶段失败时 Room 已关死、进程内无法自愈：重启兜底，绝不留半死状态
            restartApp(context)
            throw IOException("恢复失败，请重新导入备份", e)
        }
        restartApp(context)
    }

    /** 校验 zip：meta.json 标识/版本 + finch.db 是含核心表的合法 SQLite 库，返回备份的 schema 版本 */
    private fun validate(zipFile: File): Int {
        val meta = readMeta(zipFile)
        val metaVersion = meta.optInt("schemaVersion", -1)
        validateBackupMeta(meta.optString("app"), metaVersion, FINCH_DB_VERSION)?.let { throw IOException(it) }
        val extracted = unzipDb(zipFile, zipFile.parentFile ?: File("."))
        try {
            val header = ByteArray(16)
            extracted.inputStream().use { it.read(header) }
            if (!String(header, Charsets.US_ASCII).startsWith("SQLite format 3")) {
                throw IOException("备份文件不完整或不是 Finch 备份")
            }
            val db = SQLiteDatabase.openDatabase(
                extracted.absolutePath, null, SQLiteDatabase.OPEN_READONLY
            )
            try {
                // 光有 SQLite 文件头不够：核心表必须齐全，防止任意 SQLite 文件顶掉 finch.db
                val present = CORE_TABLES.filter { db.hasTable(it) }.toSet()
                val missing = missingCoreTables(present, db.version)
                if (missing.isNotEmpty()) {
                    throw IOException("备份缺少核心表（${missing.joinToString()}），不是 Finch 备份")
                }
                val version = db.version
                // meta 与库内 user_version 交叉核对，防止拼接/篡改的备份
                if (metaVersion != version) {
                    throw IOException("备份元信息与数据库版本不一致（meta v$metaVersion / db v$version）")
                }
                return version
            } finally {
                db.close()
            }
        } finally {
            extracted.delete()
        }
    }

    /** 从 zip 里读出 meta.json（导出端写入：app / schemaVersion / exportedAt），缺失或损坏则抛异常 */
    private fun readMeta(zipFile: File): JSONObject {
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == META_ENTRY) {
                        val text = readEntryLimited(zip, MAX_META_BYTES, META_ENTRY).toString(Charsets.UTF_8)
                        zip.closeEntry()
                        return JSONObject(text)
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            throw IOException("备份里的 $META_ENTRY 读取失败", e)
        }
        throw IOException("备份里没有 $META_ENTRY，不是 Finch 备份")
    }

    /** 该库是否存在指定表 */
    private fun SQLiteDatabase.hasTable(name: String): Boolean =
        rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name))
            .use { it.moveToFirst() }

    /** 从当前 zip entry 最多读 limit 字节；超过立即报错，防压缩炸弹/OOM。 */
    internal fun readEntryLimited(zip: ZipInputStream, limit: Long, label: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IOException("$label 异常（超过 ${limit / 1024}KB），已中止")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** 把输入流复制到输出，累计超过 limit 立即抛异常（不会等整个文件落盘）。 */
    internal fun copyLimited(input: java.io.InputStream, output: OutputStream, limit: Long, label: String): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IOException("$label 异常（超过 ${limit / 1024 / 1024}MB），已中止")
            output.write(buf, 0, n)
        }
        return total
    }

    /**
     * 从 zip 里解出 finch.db 到 dir，找不到该条目或 zip 损坏则抛异常。
     * 审查 S3：边读边累计字节数，超过 [MAX_DB_BYTES] 立刻中止 —— 手工构造的 zip 可以声明
     * 几十 GB 的解压尺寸，无上限的 `copyTo` 会把 cacheDir 写爆。
     */
    private fun unzipDb(zipFile: File, dir: File): File {
        val out = File(dir, "restored-$DB_NAME")
        out.delete()
        var found = false
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == DB_ENTRY) {
                        out.outputStream().use { os ->
                            val buf = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > MAX_DB_BYTES) {
                                    throw IOException("备份文件异常（解压后超过 200MB），已中止")
                                }
                                os.write(buf, 0, n)
                            }
                        }
                        found = true
                    }
                    zip.closeEntry()
                    if (found) break
                }
            }
        } catch (e: IOException) {
            out.delete() // 审查 S3：中止时别在 cache 里留半截文件
            throw e
        } catch (e: Exception) {
            out.delete()
            throw IOException("备份文件读取失败（不是有效的 zip）", e)
        }
        if (!found) {
            out.delete()
            throw IOException("备份里没有 $DB_ENTRY，不是 Finch 备份")
        }
        return out
    }

    /**
     * 重启应用。
     * 审查 C1：原来直接 `Runtime.exit(0)`，跳过所有生命周期回调，而且 SharedPreferences 的
     * `apply()` 是异步写 —— 恢复流程前后刚写进去的时间戳可能还没落盘就被杀掉。
     * 现在先 flush 一次 SP，再走 `Process.killProcess` 的正常死亡路径（不弹「应用已停止」）。
     */
    private fun restartApp(context: Context) {
        (context.applicationContext as? FinchApp)?.settings?.flush()
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        intent?.let {
            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(it)
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

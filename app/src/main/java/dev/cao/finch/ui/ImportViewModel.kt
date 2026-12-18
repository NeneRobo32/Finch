package dev.cao.finch.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import android.net.Uri
import androidx.lifecycle.viewModelScope
import dev.cao.finch.FinchApp
import dev.cao.finch.data.BackupManager
import dev.cao.finch.data.BackupMergeRunner
import dev.cao.finch.data.BackupSummary
import dev.cao.finch.data.Game
import dev.cao.finch.data.MergeReport
import dev.cao.finch.data.RestoreMode
import dev.cao.finch.data.PlaySession
import dev.cao.finch.data.PlatinumWatch
import dev.cao.finch.data.PsnClient
import dev.cao.finch.data.PsnAuthGuard
import dev.cao.finch.data.SessionSource
import dev.cao.finch.data.SettingsStore
import dev.cao.finch.data.networkErrorKind
import dev.cao.finch.data.SwitchClient
import dev.cao.finch.data.SyncEngine
import dev.cao.finch.data.SyncGate
import dev.cao.finch.data.UpdateChecker
import dev.cao.finch.data.WebDavClient
import dev.cao.finch.timer.TimerServiceBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 合并结果的收尾文案（纯函数，单测 `MergeDoneTextTest` 直接调）。
 * 只报「真的写进库了多少」——匹配上但字段没变的行不算成果，不该拿去凑数字。
 */
internal fun mergeDoneText(report: MergeReport): String {
    if (report.rowsWritten == 0) {
        return "备份里的记录本地都有，没有新增（游戏 ${report.gamesMatched} 款已匹配）"
    }
    return buildString {
        append("已合并：")
        val parts = buildList {
            if (report.gamesAdded > 0) add("新增 ${report.gamesAdded} 款游戏")
            if (report.gamesUpdated > 0) add("更新 ${report.gamesUpdated} 款资料")
            if (report.sessionsAdded > 0) add("补入 ${report.sessionsAdded} 条记录")
            if (report.snapshotsMerged > 0) add("${report.snapshotsMerged} 份平台快照")
            if (report.followsAdded > 0) add("${report.followsAdded} 个关注")
            if (report.collectionAdded > 0) add("${report.collectionAdded} 件收藏")
            if (report.collectionUpdated > 0) add("更新 ${report.collectionUpdated} 件收藏")
        }
        append(parts.joinToString("、"))
        if (report.sessionsSkipped > 0) append("；${report.sessionsSkipped} 条记录本地已有，跳过")
    }
}

class ImportViewModel(app: Application) : AndroidViewModel(app) {
    private companion object {
        /** PSN refresh_token 实测只有约 10 天，剩不到 2 天才值得打扰用户重新授权 */
        const val PSN_EXPIRING_WINDOW_MS = 2L * 24 * 3600 * 1000
    }

    private val db = (app as FinchApp).database
    private val sessionDao = db.sessionDao()
    private val settings = (app as FinchApp).settings

    // ---- Steam 配置 ----（StateFlow 只读暴露：写入口只有 saveSteamConfig，UI 不直写 .value）
    private val _steamKey = MutableStateFlow(settings.steamApiKey)
    val steamKey: StateFlow<String> = _steamKey
    private val _steamId = MutableStateFlow(settings.steamId)
    val steamId: StateFlow<String> = _steamId
    private val _steamBase = MutableStateFlow(settings.steamBaseUrl)
    val steamBase: StateFlow<String> = _steamBase

    // ---- Switch 配置 ----（登录态写入口：switchAuthorize / logoutSwitch）
    private val _switchLoggedIn = MutableStateFlow(settings.switchSessionToken.isNotBlank())
    val switchLoggedIn: StateFlow<Boolean> = _switchLoggedIn
    private val _switchState = MutableStateFlow<SyncState>(SyncState.Idle)
    val switchState: StateFlow<SyncState> = _switchState

    // ---- 同步状态 ----
    private val _steamState = MutableStateFlow<SyncState>(SyncState.Idle)
    val steamState: StateFlow<SyncState> = _steamState

    private val _manualState = MutableStateFlow<SyncState>(SyncState.Idle)
    val manualState: StateFlow<SyncState> = _manualState

    sealed class SyncState {
        object Idle : SyncState()
        object Running : SyncState()
        data class Done(val message: String) : SyncState()
        data class Failed(val message: String) : SyncState()
    }

    /**
     * 保存 Steam 配置。
     * 审查 S2：API 基址必须 https，非法值直接驳回并把原因写进同步面板，不落盘。
     */
    fun saveSteamConfig(key: String, id: String, base: String): Boolean {
        val normalizedBase = try {
            SettingsStore.normalizeSteamBase(base)
        } catch (e: IllegalArgumentException) {
            _steamState.value = SyncState.Failed(e.message ?: "API 地址不合法")
            return false
        }
        settings.steamApiKey = key
        settings.steamId = id
        settings.steamBaseUrl = normalizedBase
        // 同步回 StateFlow，保持内存态一致
        _steamKey.value = key.trim()
        _steamId.value = id.trim()
        _steamBase.value = normalizedBase
        if (_steamState.value is SyncState.Failed) _steamState.value = SyncState.Idle
        return true
    }

    /** 拉取 Steam 库，按名字匹配/新建游戏并写入总时长。值以点击瞬间界面输入为准。 */
    fun syncSteam(keyInput: String? = null, idInput: String? = null, baseInput: String? = null) {
        if (_steamState.value is SyncState.Running) return
        if (SyncGate.running.value) {
            _steamState.value = SyncState.Failed("已有同步正在进行，请稍后再试")
            return
        }
        val key = keyInput?.trim() ?: steamKey.value
        val sid = idInput?.trim() ?: steamId.value
        val base = try {
            SettingsStore.normalizeSteamBase(baseInput?.takeIf { it.isNotBlank() } ?: steamBase.value)
        } catch (e: IllegalArgumentException) {
            _steamState.value = SyncState.Failed(e.message ?: "API 地址不合法")
            return
        }
        if (key.isBlank() || sid.isBlank()) {
            _steamState.value = SyncState.Failed("先填 API Key 和 SteamID")
            return
        }
        _steamState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val r = SyncEngine.runSteam(db, key, sid, base)
                _steamState.value = SyncState.Done(
                    "同步完成：新增 ${r.created} 款，匹配更新 ${r.matched} 款，跳过 ${r.skipped} 款，写入 ${r.sessionsAdded} 条游玩记录"
                )
            } catch (e: Exception) {
                _steamState.value = SyncState.Failed(
                    when (e.networkErrorKind()) {
                        dev.cao.finch.data.NetworkErrorKind.DNS -> "域名解析失败：该 API 地址不通，请换一个 Steam 反代地址"
                        dev.cao.finch.data.NetworkErrorKind.CONNECT -> "连接失败：该 API 地址不通，请换一个 Steam 反代地址"
                        dev.cao.finch.data.NetworkErrorKind.TIMEOUT -> "连接超时：该 API 地址不通，请换一个 Steam 反代地址"
                        dev.cao.finch.data.NetworkErrorKind.SSL -> "SSL/连接中断：当前 API 地址响应不完整，多试一次或换反代地址"
                        dev.cao.finch.data.NetworkErrorKind.IO -> "响应中断（unexpected end of stream 常见）：反代不稳定，重试或换地址"
                        dev.cao.finch.data.NetworkErrorKind.OTHER -> e.message ?: e.toString()
                    }
                )
            }
        }
    }

    /** 手动补录一条历史会话 */
    fun addManualSession(gameId: Long, dateText: String, startText: String, endText: String) {
        _manualState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val date = LocalDate.parse(dateText.trim(), DateTimeFormatter.ofPattern("yyyy-M-d"))
                val start = LocalTime.parse(startText.trim(), DateTimeFormatter.ofPattern("H:mm"))
                val end = LocalTime.parse(endText.trim(), DateTimeFormatter.ofPattern("H:mm"))
                var startTime = LocalDateTime.of(date, start)
                var endTime = LocalDateTime.of(date, end)
                if (endTime.isBefore(startTime)) endTime = endTime.plusDays(1) // 跨夜
                if (!endTime.isAfter(startTime)) throw IllegalArgumentException("结束时间需晚于开始时间")
                if (endTime.isAfter(LocalDateTime.now())) throw IllegalArgumentException("不能补录未来时间")
                sessionDao.insert(
                    PlaySession(
                        gameId = gameId,
                        startTime = startTime,
                        endTime = endTime,
                        source = SessionSource.MANUAL,
                    )
                )
                _manualState.value = SyncState.Done("已补录一条记录")
            } catch (e: Exception) {
                _manualState.value = SyncState.Failed(
                    when (e) {
                        is java.time.format.DateTimeParseException -> "日期/时间格式不对（示例：2025-8-30、21:30）"
                        is IllegalArgumentException -> e.message ?: "参数错误"
                        else -> e.message ?: e.toString()
                    }
                )
            }
        }
    }

    /** 授权回调传入 session_token_code → 换 token 存本地 */
    fun switchAuthorize(code: String, verifier: String) {
        _switchState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val auth = withContext(Dispatchers.IO) {
                    SwitchClient.exchangeCode(code, verifier)
                }
                settings.switchSessionToken = auth.sessionToken
                settings.switchNaId = auth.naId
                _switchLoggedIn.value = true
                _switchState.value = SyncState.Done("任天堂账号已授权")
            } catch (e: Exception) {
                _switchState.value = SyncState.Failed("授权失败：" + (e.message ?: e.toString()))
            }
        }
    }

    /** 用已存 session_token 拉 Switch 游玩记录，按 appId 匹配/新建游戏，写入会话（按 时间+游戏 去重） */
    fun syncSwitch() {
        if (_switchState.value is SyncState.Running) return
        if (SyncGate.running.value) {
            _switchState.value = SyncState.Failed("已有同步正在进行，请稍后再试")
            return
        }
        val token = settings.switchSessionToken
        if (token.isBlank()) {
            _switchState.value = SyncState.Failed("尚未登录任天堂账号，请先授权")
            return
        }
        _switchState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val r = SyncEngine.runSwitch(db, token, settings.switchNaId)
                _switchState.value = SyncState.Done(
                    "同步完成：新增 ${r.created} 款、补信息 ${r.matched} 款、跳过 ${r.skipped} 款，写入 ${r.sessionsAdded} 条游玩记录"
                )
            } catch (e: Exception) {
                _switchState.value = SyncState.Failed(
                    when (e.networkErrorKind()) {
                        dev.cao.finch.data.NetworkErrorKind.DNS -> "域名解析失败：可能需科学上网才能连任天堂 API"
                        dev.cao.finch.data.NetworkErrorKind.TIMEOUT -> "连接超时：任天堂 API 响应慢，重试一次"
                        dev.cao.finch.data.NetworkErrorKind.SSL -> "SSL中断：网络不稳，重试"
                        else -> e.message ?: e.toString()
                    }
                )
            }
        }
    }

    // ---- PSN 配置 ----
    private val _psnLoggedIn = MutableStateFlow(settings.psnRefreshToken.isNotBlank())
    val psnLoggedIn: StateFlow<Boolean> = _psnLoggedIn
    private val _psnState = MutableStateFlow<SyncState>(SyncState.Idle)
    val psnState: StateFlow<SyncState> = _psnState

    /** PSN 授权是否快过期，用于卡片提示。refresh_token 实测只有约 10 天，
     *  原本按「7 天内」判会在授权后第 4 天起长期提示，改按「2 天内」才提醒。 */
    private val _psnExpiringSoon = MutableStateFlow(
        settings.psnRefreshExpiresAtMillis in 1..(System.currentTimeMillis() + PSN_EXPIRING_WINDOW_MS)
    )
    val psnExpiringSoon: StateFlow<Boolean> = _psnExpiringSoon

    /** npsso（64 位）→ refresh_token 存本地 */
    fun psnLogin(npsso: String) {
        if (npsso.isBlank()) {
            _psnState.value = SyncState.Failed("先填 npsso")
            return
        }
        _psnState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val t = withContext(Dispatchers.IO) {
                    PsnClient.exchangeNpsso(npsso)
                }
                PsnAuthGuard.invalidate()
                settings.psnRefreshToken = t.refreshToken
                settings.psnRefreshExpiresAtMillis = t.refreshExpiresAtMillis
                _psnLoggedIn.value = true
                _psnExpiringSoon.value = false
                _psnState.value = SyncState.Done("PSN 已授权，点同步拉取时长")
            } catch (e: Exception) {
                _psnState.value = SyncState.Failed("授权失败：" + (e.message ?: e.toString()))
            }
        }
    }

    /** 用已存 refresh_token 拉库内官方时长，快照差分写会话（token 轮换后写回） */
    fun syncPSN() {
        if (_psnState.value is SyncState.Running) return
        if (SyncGate.running.value) {
            _psnState.value = SyncState.Failed("已有同步正在进行，请稍后再试")
            return
        }
        val token = settings.psnRefreshToken
        if (token.isBlank()) {
            _psnState.value = SyncState.Failed("尚未授权 PSN，先填 npsso 登录")
            return
        }
        _psnState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val authGen = PsnAuthGuard.begin()
                // v0.27：两条 PSN 同步入口（这里 + 主页下拉刷新）都要能触发白金庆祝
                val before = PlatinumWatch.snapshot(db.gameDao())
                val r = SyncEngine.runPSN(db, token) { t ->
                    // 轮换后的 token 立即落盘：后续拉取失败也不掉登录（PSN 旧 refresh_token 即刻失效）
                    withContext(Dispatchers.IO) {
                        PsnAuthGuard.persistIfCurrent(
                            authGen, token, settings,
                            t.refreshToken.ifBlank { token }, t.refreshExpiresAtMillis,
                        )
                    }
                }
                val stillCurrent = withContext(Dispatchers.IO) {
                    PsnAuthGuard.persistIfCurrent(
                        authGen, token, settings, r.refreshTokenOut, r.refreshExpiresAtMillis,
                    )
                }
                if (!stillCurrent) {
                    // 同步期间用户已退出/重新授权：丢弃本次结果，不把登录态写回
                    _psnState.value = SyncState.Idle
                    return@launch
                }
                _psnExpiringSoon.value =
                    r.refreshExpiresAtMillis in 1..(System.currentTimeMillis() + PSN_EXPIRING_WINDOW_MS)
                _psnState.value = SyncState.Done(
                    "同步完成：新增 ${r.created} 款，匹配更新 ${r.matched} 款，跳过 ${r.skipped} 款，写入 ${r.sessionsAdded} 条游玩记录"
                )
                PlatinumWatch.scan(db.gameDao(), settings, before)
            } catch (e: Exception) {
                _psnState.value = SyncState.Failed(
                    when (e.networkErrorKind()) {
                        dev.cao.finch.data.NetworkErrorKind.DNS -> "域名解析失败：PSN 接口网络不通（可能需科学上网）"
                        dev.cao.finch.data.NetworkErrorKind.CONNECT -> "连接失败：PSN 接口网络不通（可能需科学上网）"
                        dev.cao.finch.data.NetworkErrorKind.TIMEOUT -> "连接超时：PSN 接口响应慢，重试一次"
                        dev.cao.finch.data.NetworkErrorKind.SSL -> "SSL 中断：网络不稳，重试"
                        else -> e.message ?: e.toString()
                    }
                )
            }
        }
    }

    fun clearStates() {
        _steamState.value = SyncState.Idle
        _manualState.value = SyncState.Idle
        _switchState.value = SyncState.Idle
        _psnState.value = SyncState.Idle
    }

    // ---- 备份与恢复 ----

    private val _backupState = MutableStateFlow<SyncState>(SyncState.Idle)
    val backupState: StateFlow<SyncState> = _backupState

    /** 导出游玩记录库（zip，不含密钥）到用户选的位置 */
    fun exportBackup(uri: Uri) {
        if (_backupState.value is SyncState.Running) return
        _backupState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    BackupManager.export(getApplication(), db, uri)
                }
                _backupState.value = SyncState.Done("已导出（${bytes / 1024} KB）到所选位置")
            } catch (e: Exception) {
                _backupState.value = SyncState.Failed("导出失败：" + (e.message ?: e.toString()))
            }
        }
    }

    // ---- 合并恢复（v0.30）：不覆盖、不重启，只往当前库里补 ----

    /** 读完备份概览后暂存的源文件（用户确认合并前一直留着） */
    private var pendingMergeFile: java.io.File? = null

    private val _mergeSummary = MutableStateFlow<BackupSummary?>(null)

    /** 非 null 时 UI 弹「合并恢复」确认框；[BackupSummary] 给用户看清备份里有什么 */
    val mergeSummary: StateFlow<BackupSummary?> = _mergeSummary

    private val _mergeReport = MutableStateFlow<MergeReport?>(null)
    val mergeReport: StateFlow<MergeReport?> = _mergeReport

    /**
     * 第一步：选完备份文件后先只读一遍，把概览放进 [mergeSummary] 让用户确认。
     * 只解包到 cacheDir，不动当前库；任何异常只更新 backupState 的失败文案。
     */
    fun beginMergeRestore(uri: Uri) {
        if (_backupState.value is SyncState.Running) return
        pendingMergeFile?.delete()
        pendingMergeFile = null
        _backupState.value = SyncState.Running
        _mergeReport.value = null
        viewModelScope.launch {
            var tmp: java.io.File? = null
            try {
                val result = withContext(Dispatchers.IO) {
                    val file = java.io.File.createTempFile("merge-source-", ".zip", getApplication<Application>().cacheDir)
                    tmp = file
                    try {
                        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                            file.outputStream().use { output ->
                                BackupManager.copyLimited(input, output, BackupManager.MAX_ARCHIVE_BYTES, "所选备份文件")
                            }
                        } ?: throw java.io.IOException("无法读取所选文件")
                        val summary = BackupMergeRunner.readSummary(getApplication(), file)
                        file to summary
                    } catch (e: Exception) {
                        file.delete()
                        throw e
                    }
                }
                pendingMergeFile = result.first
                _mergeSummary.value = result.second
                _backupState.value = SyncState.Idle
            } catch (e: Exception) {
                tmp?.delete()
                _backupState.value = SyncState.Failed("读取备份失败：" + (e.message ?: e.toString()))
            }
        }
    }

    /** 取消合并：丢掉暂存文件与概览 */
    fun cancelMergeRestore() {
        pendingMergeFile?.delete()
        pendingMergeFile = null
        _mergeSummary.value = null
    }

    /** 第二步：用户选好 [mode] 后真正合并。全程在 Room 事务里，进程不重启。 */
    fun confirmMergeRestore(mode: RestoreMode) {
        val file = pendingMergeFile
        val summary = _mergeSummary.value
        if (file == null || summary == null) {
            _backupState.value = SyncState.Failed("备份文件已失效，请重新选择")
            return
        }
        _mergeSummary.value = null
        _backupState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    BackupMergeRunner.merge(getApplication(), db, file, mode)
                }
                pendingMergeFile = null
                file.delete()
                _mergeReport.value = report
                _backupState.value = SyncState.Done(mergeDoneText(report))
            } catch (e: Exception) {
                pendingMergeFile = null
                file.delete()
                _backupState.value = SyncState.Failed("合并失败，本地数据未改动：" + (e.message ?: e.toString()))
            }
        }
    }

    /** 关掉合并结果卡 */
    fun dismissMergeReport() {
        _mergeReport.value = null
    }

    /** 从备份恢复：校验后整库替换并重启应用（成功路径不会返回） */
    fun importBackup(uri: Uri) {
        if (_backupState.value is SyncState.Running) return
        _backupState.value = SyncState.Running
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    BackupManager.restore(getApplication(), db, uri)
                }
                // restore 成功会重启进程，走不到这里
            } catch (e: Exception) {
                _backupState.value = SyncState.Failed("恢复失败：" + (e.message ?: e.toString()))
            }
        }
    }

    /** Switch 登出唯一入口：清 token + 置未登录（UI 不直写 _switchLoggedIn） */
    fun logoutSwitch() {
        settings.switchSessionToken = ""
        settings.switchNaId = ""
        _switchLoggedIn.value = false
    }

    /** PSN 登出唯一入口：清 refresh_token 与过期时间 + 置未登录（UI 不直写 _psnLoggedIn） */
    fun logoutPSN() {
        PsnAuthGuard.invalidate()
        settings.psnRefreshToken = ""
        settings.psnRefreshExpiresAtMillis = 0L
        _psnLoggedIn.value = false
    }

    // ---- 自动备份（v0.16）----

    private val _autoBackupEnabled = MutableStateFlow(settings.autoBackupEnabled)
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled
    private val _lastAutoBackupAt = MutableStateFlow(settings.lastAutoBackupAt)
    val lastAutoBackupAt: StateFlow<Long> = _lastAutoBackupAt

    /** 自动备份开关唯一入口（UI 不直写状态）；后台任务自己按周跑，开关只在运行时生效 */
    fun setAutoBackupEnabled(enabled: Boolean) {
        settings.autoBackupEnabled = enabled
        _autoBackupEnabled.value = enabled
    }

    /** 从最近一份自动备份恢复：校验后整库替换并重启应用（成功路径不会返回） */
    fun restoreAutoBackup() {
        if (_backupState.value is SyncState.Running) return
        _backupState.value = SyncState.Running
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    BackupManager.restoreLatestAutoBackup(getApplication(), db)
                }
                // restore 成功会重启进程，走不到这里
            } catch (e: Exception) {
                _backupState.value = SyncState.Failed("恢复失败：" + (e.message ?: e.toString()))
            }
        }
    }

    // ---- WebDAV 云备份（v0.25）：只有手动触发，不做后台定时 ----

    private val _cloudState = MutableStateFlow<SyncState>(SyncState.Idle)
    val cloudState: StateFlow<SyncState> = _cloudState

    private val _webDavUrl = MutableStateFlow(settings.webDavUrl)
    val webDavUrl: StateFlow<String> = _webDavUrl
    private val _webDavUser = MutableStateFlow(settings.webDavUser)
    val webDavUser: StateFlow<String> = _webDavUser
    private val _webDavPassword = MutableStateFlow(settings.webDavPassword)
    val webDavPassword: StateFlow<String> = _webDavPassword
    private val _webDavEnabled = MutableStateFlow(settings.webDavEnabled)
    val webDavEnabled: StateFlow<Boolean> = _webDavEnabled
    private val _lastWebDavBackupAt = MutableStateFlow(settings.lastWebDavBackupAt)
    val lastWebDavBackupAt: StateFlow<Long> = _lastWebDavBackupAt

    /**
     * 保存 WebDAV 配置；地址会被归一化成「带协议、以 / 结尾」的目录形式。
     * 审查 S1：公网 http 地址会被 [WebDavClient.normalizeBase] 拒绝，
     * 这里转成云同步面板上的错误提示，而不是让异常冒到 UI 线程崩掉。
     */
    fun saveWebDavConfig(url: String, user: String, password: String): Boolean {
        val normalized = try {
            WebDavClient.normalizeBase(url)
        } catch (e: IllegalArgumentException) {
            _cloudState.value = SyncState.Failed(e.message ?: "目录地址不合法")
            return false
        }
        settings.webDavUrl = normalized
        settings.webDavUser = user
        settings.webDavPassword = password
        _webDavUrl.value = normalized
        _webDavUser.value = user
        _webDavPassword.value = password
        return true
    }

    /** 云备份开关唯一入口（UI 不直写状态） */
    fun setWebDavEnabled(enabled: Boolean) {
        settings.webDavEnabled = enabled
        _webDavEnabled.value = enabled
    }

    private fun webDavConfig(): WebDavClient.Config = WebDavClient.Config(
        baseUrl = _webDavUrl.value,
        username = _webDavUser.value,
        password = _webDavPassword.value,
    )

    /** 探活：只发一次 PROPFIND，验证地址/账号/密码 */
    fun testWebDav() {
        if (_cloudState.value is SyncState.Running) return
        _cloudState.value = SyncState.Running
        viewModelScope.launch {
            try {
                val server = withContext(Dispatchers.IO) { WebDavClient.probe(webDavConfig()) }
                _cloudState.value = SyncState.Done(
                    if (server.isBlank()) "连接成功" else "连接成功（$server）"
                )
            } catch (e: Exception) {
                _cloudState.value = SyncState.Failed("连接失败：" + cloudErrorText(e))
            }
        }
    }

    /** 上传一份新的整库备份到云端（不删远端旧文件，用户在网盘侧自己清理） */
    fun uploadCloudBackup() {
        if (_cloudState.value is SyncState.Running) return
        _cloudState.value = SyncState.Running
        viewModelScope.launch {
            var tmp: java.io.File? = null
            try {
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                val name = WebDavClient.buildName(stamp)
                val bytes = withContext(Dispatchers.IO) {
                    val file = java.io.File.createTempFile("cloud-upload-", ".zip", getApplication<Application>().cacheDir)
                    tmp = file
                    val size = BackupManager.exportToFile(getApplication(), db, file)
                    WebDavClient.upload(webDavConfig(), name, file)
                    size
                }
                settings.lastWebDavBackupAt = System.currentTimeMillis()
                _lastWebDavBackupAt.value = settings.lastWebDavBackupAt
                _cloudState.value = SyncState.Done("已上传 ${bytes / 1024} KB 到云端")
            } catch (e: Exception) {
                _cloudState.value = SyncState.Failed("上传失败：" + cloudErrorText(e))
            } finally {
                tmp?.delete()
            }
        }
    }

    /** 从云端最新一份备份恢复：校验后整库替换并重启应用（成功路径不会返回） */
    fun restoreCloudBackup() {
        if (_cloudState.value is SyncState.Running) return
        _cloudState.value = SyncState.Running
        viewModelScope.launch {
            var tmp: java.io.File? = null
            try {
                val latest = withContext(Dispatchers.IO) {
                    WebDavClient.pickLatest(WebDavClient.list(webDavConfig()))
                } ?: throw IllegalArgumentException("云端还没有备份文件")

                _cloudState.value = SyncState.Done("正在恢复 ${latest.name}…")
                withContext(Dispatchers.IO) {
                    val file = java.io.File.createTempFile("cloud-restore-", ".zip", getApplication<Application>().cacheDir)
                    tmp = file
                    WebDavClient.downloadTo(webDavConfig(), latest.name, file)
                    BackupManager.restoreFromFile(getApplication(), db, file)
                }
                // restore 成功会重启进程，走不到这里
            } catch (e: Exception) {
                _cloudState.value = SyncState.Failed("恢复失败：" + cloudErrorText(e))
            } finally {
                tmp?.delete()
            }
        }
    }

    /**
     * 云端错误文案：网络类错误按 Steam/PSN 那套分类给提示，
     * WebDAV 特有的状态码文案已经在 [WebDavClient] 里写好，这里只兜底转换。
     */
    private fun cloudErrorText(e: Exception): String = when (e.networkErrorKind()) {
        dev.cao.finch.data.NetworkErrorKind.DNS -> "域名解析失败：这个地址不通"
        dev.cao.finch.data.NetworkErrorKind.CONNECT -> "连接失败：地址或端口不通"
        dev.cao.finch.data.NetworkErrorKind.TIMEOUT -> "连接超时：云端响应太慢"
        dev.cao.finch.data.NetworkErrorKind.SSL -> "SSL 握手失败：自签证书需要用 https 且证书受信"
        dev.cao.finch.data.NetworkErrorKind.IO -> e.message ?: "网络中断"
        dev.cao.finch.data.NetworkErrorKind.OTHER -> e.message ?: e.toString()
    }

    // ---- 版本检查（v0.16）：点按钮才查一次，不后台轮询 ----

    private val _updateState = MutableStateFlow<SyncState>(SyncState.Idle)
    val updateState: StateFlow<SyncState> = _updateState
    /** 有新版本时的 Release 下载页（空串 = 无需下载） */
    private val _updateUrl = MutableStateFlow("")
    val updateUrl: StateFlow<String> = _updateUrl

    fun checkUpdate() {
        _updateState.value = SyncState.Running
        _updateUrl.value = ""
        viewModelScope.launch {
            try {
                val latest = UpdateChecker.fetchLatest()
                val current = currentVersionName()
                _updateState.value = when {
                    UpdateChecker.isNewerVersion(latest.version, current) -> {
                        _updateUrl.value = latest.url
                        SyncState.Done("发现新版本 v${latest.version}（当前 v$current）")
                    }
                    latest.version == current -> SyncState.Done("已是最新版本（v$current）")
                    else -> SyncState.Done("本地 v$current 比线上最新 v${latest.version} 还新（开发版？）")
                }
            } catch (e: Exception) {
                _updateState.value = SyncState.Failed(
                    when (e.networkErrorKind()) {
                        dev.cao.finch.data.NetworkErrorKind.DNS,
                        dev.cao.finch.data.NetworkErrorKind.CONNECT,
                        dev.cao.finch.data.NetworkErrorKind.TIMEOUT -> "检查失败：连不上 GitHub（部分地区需代理），稍后再试"
                        dev.cao.finch.data.NetworkErrorKind.SSL,
                        dev.cao.finch.data.NetworkErrorKind.IO -> "检查失败：网络不稳定，重试一次"
                        dev.cao.finch.data.NetworkErrorKind.OTHER -> "检查失败：" + (e.message ?: e.toString())
                    }
                )
            }
        }
    }

    /** 本机 versionName（打包时写入，检查更新比对用） */
    private fun currentVersionName(): String = runCatching {
        val app = getApplication<Application>()
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    }.getOrDefault("")
}

package dev.cao.finch.data

import android.content.Context
import android.util.Log

/**
 * 轻量配置存储（只存本机）。
 * F.1：Steam API Key / Switch session_token / PSN refresh_token 三类凭据经
 * CredentialCipher（Android Keystore + AES/GCM）加密落盘；其余设置项明文不动。
 * 对调用方透明：属性签名不变，旧明文在首次读取时惰性迁移为密文。
 */
class SettingsStore(context: Context) {
    private val sp = context.getSharedPreferences("finch_settings", Context.MODE_PRIVATE)

    var steamApiKey: String
        get() = readSecret(KEY_STEAM_KEY)
        set(value) = writeSecret(KEY_STEAM_KEY, value.trim())

    var steamId: String
        get() = sp.getString(KEY_STEAM_ID, "") ?: ""
        set(value) = sp.edit().putString(KEY_STEAM_ID, value.trim()).apply()

    /**
     * Steam API 基址。
     * 审查 S2：这个字段的语义是「反代地址」，用户会从网上抄第三方地址填进来，
     * 而 Steam Key 是长期凭据、以 query 明文出网 —— 所以读写两侧都只认 https。
     * 读取侧顺手兜底历史脏值，避免老库里存着的 http 地址继续生效。
     */
    var steamBaseUrl: String
        get() = sp.getString(KEY_STEAM_BASE, DEFAULT_BASE)
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: DEFAULT_BASE
        set(value) = sp.edit().putString(KEY_STEAM_BASE, normalizeSteamBase(value)).apply()

    /** Switch 家长监护 token（session_token，用于免登录换 access_token；加密落盘） */
    var switchSessionToken: String
        get() = readSecret(KEY_SWITCH_TOKEN)
        set(value) = writeSecret(KEY_SWITCH_TOKEN, value.trim())

    var switchNaId: String
        get() = sp.getString(KEY_SWITCH_NAID, "") ?: ""
        set(value) = sp.edit().putString(KEY_SWITCH_NAID, value.trim()).apply()

    /** PSN refresh token（npsso 换取，实测约 10 天有效；同步后写回最新值；加密落盘） */
    var psnRefreshToken: String
        get() = readSecret(KEY_PSN_REFRESH)
        set(value) = writeSecret(KEY_PSN_REFRESH, value)

    /** PSN refresh token 过期时间（epochMillis，0=未知），用于 UI 提示快过期 */
    var psnRefreshExpiresAtMillis: Long
        get() = sp.getLong(KEY_PSN_REFRESH_EXP, 0L)
        set(value) = sp.edit().putLong(KEY_PSN_REFRESH_EXP, value).apply()

    /** 上次自动同步的时间戳（epochMillis，0=从未），用于自动同步节流（每 6 小时最多一次） */
    var lastAutoSyncAt: Long
        get() = sp.getLong(KEY_LAST_AUTO_SYNC, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_AUTO_SYNC, value).apply()

    /** 是否开启启动自动同步（默认开） */
    var autoSyncEnabled: Boolean
        get() = sp.getBoolean(KEY_AUTO_SYNC_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_SYNC_ENABLED, value).apply()

    /** 是否开启每周自动备份（v0.16，默认开）：整库 zip 落应用私有目录、保留最近 4 份，不联网 */
    var autoBackupEnabled: Boolean
        get() = sp.getBoolean(KEY_AUTO_BACKUP_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, value).apply()

    /** 上次自动备份时间戳（epochMillis，0=从未），导入页展示用 */
    var lastAutoBackupAt: Long
        get() = sp.getLong(KEY_LAST_AUTO_BACKUP, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_AUTO_BACKUP, value).apply()

    /** 计时服务最近一次心跳（epochMillis，0=无）；用于服务被杀/设备重启后的孤儿会话收尾。 */
    var timerHeartbeatAtMillis: Long
        get() = sp.getLong(KEY_TIMER_HEARTBEAT, 0L)
        set(value) = sp.edit().putLong(KEY_TIMER_HEARTBEAT, value).apply()

    /**
     * 联网获取通关时长（默认开）：
     * 开启后点开无三围的详情页会自动查一次 HLTB 中转服务（只发游戏名/appid，
     * 不发游玩记录与密钥）；关闭则纯手动，一个包都不发。
     */
    var hltbOnlineEnabled: Boolean
        get() = sp.getBoolean(KEY_HLTB_ONLINE, true)
        set(value) = sp.edit().putBoolean(KEY_HLTB_ONLINE, value).apply()

    /** 主题：system / light / dark（默认跟随系统） */
    var themeMode: String
        get() = sp.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM
        set(value) = sp.edit().putString(KEY_THEME_MODE, value).apply()

    /** 风格主题（三套：jingying/yaolan/yizhi，默认琉璃） */
    var finchTheme: String
        get() = sp.getString(KEY_FINCH_THEME, "jingying") ?: "jingying"
        set(value) = sp.edit().putString(KEY_FINCH_THEME, value).apply()

    /**
     * 实验性「玻璃化界面」（默认关）：
     * 开启后卡片/底栏走 backdrop 全玻璃（采样 + 模糊 + 边缘折射），
     * 关闭则是实色面板——低端机、或运行时着色器不可用时也能正常显示。
     */
    var experimentalGlassEnabled: Boolean
        get() = sp.getBoolean(KEY_EXPERIMENTAL_GLASS, false)
        set(value) = sp.edit().putBoolean(KEY_EXPERIMENTAL_GLASS, value).apply()

    /**
     * 动画速度（v0.31，默认「优雅」）：
     * 之前动效没有统一口径——设置页折叠展开铺得开、别处转场却一晃就没了。
     * 现在只有一起快慢的倍率，落盘用稳定 key（elegant / fast），改名不影响老用户。
     */
    var animationSpeed: String
        get() = sp.getString(KEY_ANIMATION_SPEED, ANIMATION_ELEGANT) ?: ANIMATION_ELEGANT
        set(value) = sp.edit().putString(KEY_ANIMATION_SPEED, value).apply()

    /**
     * 背景样式（v0.21）：aurora = 主题氛围光（默认）、ps5 = 粒子星空、custom = 自定义图片。
     * 背景是玻璃的采样源，换背景等于换玻璃下面透出来的东西。
     */
    var backgroundStyle: String
        get() = sp.getString(KEY_BACKGROUND_STYLE, "aurora") ?: "aurora"
        set(value) = sp.edit().putString(KEY_BACKGROUND_STYLE, value).apply()

    /** 自定义背景图的私有副本路径（选图后复制进 filesDir，避免 content:// 授权过期） */
    var backgroundImagePath: String
        get() = sp.getString(KEY_BACKGROUND_IMAGE, "") ?: ""
        set(value) = sp.edit().putString(KEY_BACKGROUND_IMAGE, value).apply()

    /**
     * 获得白金奖杯时弹一次庆祝动画（v0.27，默认开）：
     * 只在「同步前后白金数从 0 变 1」那一刻触发，同一次获得只播一次
     * （播完后把 gameId 记进 [platinumCelebratedGameIds]，重新安装/清数据不会重播）。
     */
    var trophyCelebrationEnabled: Boolean
        get() = sp.getBoolean(KEY_TROPHY_CELEBRATION, true)
        set(value) = sp.edit().putBoolean(KEY_TROPHY_CELEBRATION, value).apply()

    /** 已经播过白金庆祝的游戏 id 集合（逗号分隔；同步时判定「是否首次获得」用） */
    var platinumCelebratedGameIds: Set<String>
        get() = sp.getStringSet(KEY_PLATINUM_CELEBRATED, emptySet()).orEmpty()
        set(value) = sp.edit().putStringSet(KEY_PLATINUM_CELEBRATED, value).apply()

    /**
     * WebDAV 云端备份（v0.25，默认关）：
     * 目录地址留空即未配置；账号明文、应用密码走 Keystore 加密（Basic 认证要还原明文）。
     * 只上传一份最新 zip，不删远端文件、不做双向合并。
     */
    var webDavUrl: String
        get() = sp.getString(KEY_WEBDAV_URL, "") ?: ""
        set(value) = sp.edit().putString(KEY_WEBDAV_URL, value.trim()).apply()

    var webDavUser: String
        get() = sp.getString(KEY_WEBDAV_USER, "") ?: ""
        set(value) = sp.edit().putString(KEY_WEBDAV_USER, value.trim()).apply()

    /** WebDAV 应用密码（与 Steam Key 同一条加密路径） */
    var webDavPassword: String
        get() = readSecret(KEY_WEBDAV_PASSWORD)
        set(value) = writeSecret(KEY_WEBDAV_PASSWORD, value)

    /** 上次云端备份成功的时间戳（epochMillis，0=从未） */
    var lastWebDavBackupAt: Long
        get() = sp.getLong(KEY_WEBDAV_LAST, 0L)
        set(value) = sp.edit().putLong(KEY_WEBDAV_LAST, value).apply()

    /** 云备份开关（默认关）：关闭时设置页只保留配置，不触发任何上传 */
    var webDavEnabled: Boolean
        get() = sp.getBoolean(KEY_WEBDAV_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_WEBDAV_ENABLED, value).apply()

    /**
     * 时长目标（v0.19，纯配置不进 DB）：
     * 月目标分钟数 / 年目标分钟数，0 = 未设置（总结页不显示进度环）。
     */
    var monthGoalMin: Long
        get() = sp.getLong(KEY_MONTH_GOAL, 0L)
        set(value) = sp.edit().putLong(KEY_MONTH_GOAL, value.coerceAtLeast(0L)).apply()

    var yearGoalMin: Long
        get() = sp.getLong(KEY_YEAR_GOAL, 0L)
        set(value) = sp.edit().putLong(KEY_YEAR_GOAL, value.coerceAtLeast(0L)).apply()

    // ---- 凭据加解密（F.1，对调用方透明）----

    /**
     * 把排队中的 [android.content.SharedPreferences.Editor.apply] 异步写强制落盘。
     * 审查 C1：恢复备份前要重启进程，`apply()` 的写入队列可能还没刷到磁盘就被杀。
     * 写一个哨兵值并用 `commit()` 阻塞等待 —— SP 的写队列是单线程有序的，
     * 这一次同步写完成时，之前排队的 apply 也都已经落地。
     */
    fun flush() {
        sp.edit().putLong(KEY_FLUSH_MARK, System.currentTimeMillis()).commit()
    }

    /** 读凭据：密文解密；旧版明文原样返回并顺手加密回写（惰性迁移）。
     *  解密失败（换机恢复出的密文、Keystore 密钥丢失）删坏值返回空串：
     *  宁可让用户重填 token，不让启动崩溃；PSN 空串上层已有「尚未授权」分支，行为安全。 */
    private fun readSecret(key: String): String {
        val raw = sp.getString(key, null) ?: return ""
        if (!CredentialCipher.isEncrypted(raw)) {
            writeSecret(key, raw) // 存量明文 → 立即加密回写
            return raw
        }
        return CredentialCipher.decrypt(raw) ?: run {
            Log.w("SettingsStore", "凭据解密失败，清除坏值：$key")
            sp.edit().remove(key).apply()
            ""
        }
    }

    /** 写凭据：一律加密落盘；Keystore 不可用时降级存明文（旧格式，下次读取时再尝试迁移）。空值即删除 */
    private fun writeSecret(key: String, value: String) {
        if (value.isEmpty()) {
            sp.edit().remove(key).apply()
            return
        }
        val stored = try {
            CredentialCipher.encrypt(value)
        } catch (e: Exception) {
            Log.w("SettingsStore", "凭据加密不可用，降级明文存储：$key", e)
            value
        }
        sp.edit().putString(key, stored).apply()
    }

    companion object {
        /** 校验 Steam API 基址：必须是 https 且主机名非空；空串回落默认值。审查 S2 */
        fun normalizeSteamBase(raw: String): String {
            val trimmed = raw.trim().ifBlank { DEFAULT_BASE }.trimEnd('/')
            val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
                ?: throw IllegalArgumentException("API 地址格式不对，示例：https://api.steampowered.com")
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
                throw IllegalArgumentException("API 地址必须是 https（http 会让 Steam Key 明文出网）")
            }
            return trimmed
        }

        private const val KEY_FLUSH_MARK = "flush_mark"
        private const val KEY_STEAM_KEY = "steam_api_key"
        private const val KEY_STEAM_ID = "steam_id"
        private const val KEY_STEAM_BASE = "steam_base_url"
        private const val KEY_SWITCH_TOKEN = "switch_session_token"
        private const val KEY_SWITCH_NAID = "switch_na_id"
        private const val KEY_PSN_REFRESH = "psn_refresh_token"
        private const val KEY_PSN_REFRESH_EXP = "psn_refresh_expires_at"
        private const val KEY_LAST_AUTO_SYNC = "last_auto_sync_at"
        private const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_LAST_AUTO_BACKUP = "last_auto_backup_at"
        private const val KEY_TIMER_HEARTBEAT = "timer_heartbeat_at_ms"
        private const val KEY_HLTB_ONLINE = "hltb_online_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_FINCH_THEME = "finch_theme"
        private const val KEY_EXPERIMENTAL_GLASS = "experimental_glass_enabled"
        private const val KEY_ANIMATION_SPEED = "animation_speed"
        private const val KEY_BACKGROUND_STYLE = "background_style"
        private const val KEY_BACKGROUND_IMAGE = "background_image_path"
        private const val KEY_TROPHY_CELEBRATION = "trophy_celebration_enabled"
        private const val KEY_PLATINUM_CELEBRATED = "platinum_celebrated_game_ids"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_USER = "webdav_user"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_WEBDAV_LAST = "webdav_last_backup_at"
        private const val KEY_WEBDAV_ENABLED = "webdav_enabled"
        private const val KEY_MONTH_GOAL = "month_goal_min"
        private const val KEY_YEAR_GOAL = "year_goal_min"
        const val DEFAULT_BASE = "https://api.steampowered.com"
        const val ANIMATION_ELEGANT = "elegant"
        const val ANIMATION_FAST = "fast"
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
    }
}

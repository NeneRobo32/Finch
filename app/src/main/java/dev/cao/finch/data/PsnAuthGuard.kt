package dev.cao.finch.data

/**
 * PSN 刷新令牌是会被轮换的一次性凭据：登出/重新登录后，在途同步不能把新 token 写回来。
 * 所有写回都带上发起同步时的 generation 与 token 快照，不一致就丢弃。
 */
internal object PsnAuthGuard {
    private val lock = Any()
    private var generation = 0L

    fun begin(): Long = synchronized(lock) { generation }

    /** 登出或重新授权时调用，使所有在途同步的写回失效。 */
    fun invalidate() = synchronized(lock) { generation++ }

    fun persistIfCurrent(
        generation: Long,
        expectedToken: String,
        settings: SettingsStore,
        newToken: String,
        expiresAtMillis: Long,
    ): Boolean = synchronized(lock) {
        if (generation != this.generation) return false
        if (settings.psnRefreshToken != expectedToken) return false
        if (newToken.isNotBlank()) settings.psnRefreshToken = newToken
        settings.psnRefreshExpiresAtMillis = expiresAtMillis
        // 刷新令牌轮换后旧值立即失效；这次同步写入必须真正落盘，不能停在 apply 队列里。
        settings.flush()
        true
    }
}

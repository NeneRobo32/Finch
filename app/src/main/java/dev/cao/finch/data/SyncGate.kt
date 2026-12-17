package dev.cao.finch.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 应用级同步互斥：设置页的手动同步与主页下拉刷新共用一把锁。
 * 各 ViewModel 自己的 syncing 标记只保护单一入口，无法阻止两个入口同时跑。
 */
internal object SyncGate {
    private val mutex = Mutex()
    val running = MutableStateFlow(false)

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock {
        running.value = true
        try {
            block()
        } finally {
            running.value = false
        }
    }
}

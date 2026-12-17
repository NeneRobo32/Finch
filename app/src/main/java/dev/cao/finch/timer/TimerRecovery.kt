package dev.cao.finch.timer

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.cao.finch.data.FinchDatabase
import dev.cao.finch.data.SettingsStore
import dev.cao.finch.widget.FinchWidgetSync
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * App 进程启动时的计时对账：数据库里有 endTime=null 的会话，但内存桥为空，
 * 说明上次进程/服务已死（设备重启、强停、ROM 未按 START_STICKY 重建）。
 * 心跳新鲜（或无心跳可参考）则拉起计时服务恢复；心跳已过期则把会话结算到最后心跳，
 * 绝不能拖到用户下一次点“开玩”再把几天停机时间记成游玩。
 */
internal object TimerRecovery {
    private const val STALE_HEARTBEAT_MS = 2L * 60_000L

    suspend fun reconcile(context: Context, db: FinchDatabase, settings: SettingsStore) {
        if (TimerServiceBridge.runningGameId.value > 0L) return
        val running = db.sessionDao().running() ?: return
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val startMs = running.startTime.atZone(zone).toInstant().toEpochMilli()
        val lastBeat = settings.timerHeartbeatAtMillis
        if (running.pauseStartedAt == null && lastBeat > 0L && nowMs - lastBeat > STALE_HEARTBEAT_MS) {
            val endMs = lastBeat.coerceIn(minOf(startMs, nowMs), nowMs)
            db.sessionDao().update(
                running.copy(
                    endTime = Instant.ofEpochMilli(endMs).atZone(zone).toLocalDateTime(),
                    pauseStartedAt = null,
                )
            )
            settings.timerHeartbeatAtMillis = 0L
            FinchWidgetSync.update(context)
            return
        }
        // 服务还活着/刚死不久：交给 TimerService 走统一的恢复状态机与通知。
        val intent = Intent(context, TimerService::class.java)
            .setAction(TimerNotifications.ACTION_RESTORE)
        ContextCompat.startForegroundService(context, intent)
    }
}

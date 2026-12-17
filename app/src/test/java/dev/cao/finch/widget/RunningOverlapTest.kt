package dev.cao.finch.widget

import dev.cao.finch.data.PlaySession
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class RunningOverlapTest {
    private val zone: ZoneId = ZoneOffset.UTC

    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `跨午夜进行中会话只把今日部分算进今日`() {
        val session = PlaySession(
            id = 1, gameId = 1,
            startTime = LocalDateTime.of(2026, 1, 1, 23, 0),
        )
        val now = ms(2026, 1, 2, 1, 0)
        val todayStart = ms(2026, 1, 2, 0, 0)
        val todayEnd = ms(2026, 1, 3, 0, 0)
        assertEquals(60L * 60_000L, runningOverlapMillis(session, now, todayStart, todayEnd, zone))
    }

    @Test
    fun `昨日窗口不再算进行中会话_已结束会话不算运行中`() {
        val running = PlaySession(id = 1, gameId = 1, startTime = LocalDateTime.of(2026, 1, 2, 0, 30))
        val now = ms(2026, 1, 2, 1, 0)
        val yesterdayStart = ms(2026, 1, 1, 0, 0)
        val yesterdayEnd = ms(2026, 1, 2, 0, 0)
        assertEquals(0L, runningOverlapMillis(running, now, yesterdayStart, yesterdayEnd, zone))
        val done = running.copy(endTime = LocalDateTime.of(2026, 1, 2, 0, 45))
        assertEquals(0L, runningOverlapMillis(done, now, ms(2026, 1, 2, 0, 0), ms(2026, 1, 3, 0, 0), zone))
    }
}

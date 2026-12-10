package dev.cao.finch.ui.design

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 动画速度档位的纯函数单测（不依赖 Compose / Android）：
 * 换档位只该改倍率，不该把任何时长压到 0（0ms 等于瞬移，动效直接消失）。
 */
class AnimationSpeedTest {

    @Test
    fun `优雅档等于基准时长`() {
        assertEquals(220, scaledMillis(220, FinchAnimationSpeed.ELEGANT))
        assertEquals(130, scaledMillis(130, FinchAnimationSpeed.ELEGANT))
    }

    @Test
    fun `快速档按倍率缩短`() {
        assertEquals(132, scaledMillis(220, FinchAnimationSpeed.FAST))
        assertEquals(78, scaledMillis(130, FinchAnimationSpeed.FAST))
    }

    @Test
    fun `再短的基准也不会被压成零时长`() {
        // 40ms 基准在快速档下是 24ms，低于下限，兜底到 MIN_MOTION_MS
        assertEquals(MIN_MOTION_MS, scaledMillis(40, FinchAnimationSpeed.FAST))
        assertEquals(MIN_MOTION_MS, scaledMillis(1, FinchAnimationSpeed.FAST))
        assertEquals(MIN_MOTION_MS, scaledMillis(0, FinchAnimationSpeed.ELEGANT))
    }

    @Test
    fun `落盘key稳定且未知值回落优雅`() {
        assertEquals("elegant", FinchAnimationSpeed.ELEGANT.persistKey)
        assertEquals("fast", FinchAnimationSpeed.FAST.persistKey)
        assertEquals(FinchAnimationSpeed.ELEGANT, FinchAnimationSpeed.fromPersist(null))
        assertEquals(FinchAnimationSpeed.ELEGANT, FinchAnimationSpeed.fromPersist(""))
        assertEquals(FinchAnimationSpeed.ELEGANT, FinchAnimationSpeed.fromPersist("turbo"))
        assertEquals(FinchAnimationSpeed.FAST, FinchAnimationSpeed.fromPersist("fast"))
    }
}

package dev.cao.finch.ui.design

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 进场错开发号器的纯逻辑单测（不依赖 Compose）。
 *
 * 这一版修的就是「设置页一张张浮现、别的页整批同时弹出」——根因是只有设置页
 * 自己写了 order，别的页全拿默认 0。发号器把「谁第几个出场」变成组件树的职责，
 * 这两条断言就是那次修复的边界：首帧那批必须递增，之后组合出来的必须是 0。
 */
class RevealSlotsTest {

    @Test
    fun `首帧那批依次发号`() {
        val slots = FinchEnterSlots()
        assertEquals(0, slots.next())
        assertEquals(1, slots.next())
        assertEquals(2, slots.next())
    }

    @Test
    fun `首帧之后组合出来的不排队`() {
        val slots = FinchEnterSlots()
        slots.bursting = false
        assertEquals(0, slots.next())
        assertEquals(0, slots.next())
    }

    @Test
    fun `上限截断避免长列表越滚越慢`() {
        // 第 20 项按 20×60ms 等就要 1.2s，必须截到 MAX_STAGGER
        assertEquals(MAX_STAGGER, staggerIndex(20))
        assertEquals(3, staggerIndex(3))
        assertEquals(0, staggerIndex(-1))
    }
}

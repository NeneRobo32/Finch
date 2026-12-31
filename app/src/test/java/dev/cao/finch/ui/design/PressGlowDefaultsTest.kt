package dev.cao.finch.ui.design

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按压柔光的纯函数口径：光晕半径按短边为主计算并夹在上下限之间，
 * 浅色主题比深色更亮一点。
 */
class PressGlowDefaultsTest {

    private val density = object : Density {
        override val density: Float = 2f
        override val fontScale: Float = 1f
    }

    @Test
    fun `半径以短边为主并落在上下限内`() {
        // 400x60 @2x：短边 60、长边 400 → 60*1.2 + 400*0.15 = 132px，介于 80px..320px
        assertEquals(132f, PressGlowDefaults.radius(400f, 60f, density), 0.01f)
    }

    @Test
    fun `小控件取下限大面板取上限`() {
        assertEquals(80f, PressGlowDefaults.radius(20f, 10f, density), 0.01f)
        assertEquals(320f, PressGlowDefaults.radius(2000f, 1000f, density), 0.01f)
    }

    @Test
    fun `浅色主题柔光比深色更亮`() {
        val light = PressGlowDefaults.color(dark = false).alpha
        val dark = PressGlowDefaults.color(dark = true).alpha
        assertTrue(light > dark)
        assertTrue(dark > 0f)
    }
}

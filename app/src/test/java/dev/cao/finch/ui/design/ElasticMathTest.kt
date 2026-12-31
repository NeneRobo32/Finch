package dev.cao.finch.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 果冻拉伸 / 体积守恒的纯函数口径（v0.38） */
class ElasticMathTest {

    @Test
    fun `速度越快拉得越长但有上下限`() {
        assertEquals(0f, jellyStretch(0f), 0.0001f)
        assertTrue(jellyStretch(2f) > 0f)
        assertEquals(0.16f, jellyStretch(100f), 0.0001f)
        assertEquals(-0.10f, jellyStretch(-100f), 0.0001f)
    }

    @Test
    fun `拉长时另一方向按体积收缩`() {
        assertEquals(1f, jellyCrossScale(0f), 0.0001f)
        assertTrue(jellyCrossScale(0.16f) < 1f)
        assertTrue(jellyCrossScale(-0.10f) > 1f)
        // 正负对称幅度：拉伸越多，收缩越多
        assertTrue(jellyCrossScale(0.16f) < jellyCrossScale(0.05f))
    }
}

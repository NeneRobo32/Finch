package dev.cao.finch.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import dev.cao.finch.data.CollectionPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * 3D 模型渲染冒烟测试（v0.34，Robolectric 原生图形）：
 * 四个平台的正面 / 转动角度 / 背面都能在 Android Canvas 上画出来，且中心区域不是背景色。
 * 设置环境变量 FINCH_MODEL_PREVIEW=<目录> 时会把预览 PNG 落盘，便于人工看效果。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollectionModelRenderTest {

    private val title = "塞尔达传说 王国之泪"
    private val background = Color.rgb(244, 241, 234)
    private val previewDir: File? = System.getenv("FINCH_MODEL_PREVIEW")?.takeIf { it.isNotBlank() }?.let(::File)

    private fun fakeCover(w: Int = 500, h: Int = 500): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            Color.rgb(28, 60, 120), Color.rgb(220, 120, 40), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = Color.WHITE
        p.textSize = 80f
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true
        c.drawText("COVER", w / 2f, h / 2f + 24f, p)
        p.textSize = 40f
        c.drawText("ART", w / 2f, h / 2f + 88f, p)
        return bmp
    }

    private fun render(
        platform: CollectionPlatform,
        yaw: Float,
        pitch: Float,
        cover: Bitmap? = fakeCover(),
    ): Bitmap {
        val front = renderModelFront(platform, title, cover)
        val back = renderModelBack(platform, title)
        val faces = buildModelFaces(platform, front, back)
        val out = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(background)
        drawModelToCanvas(canvas, 900f, 900f, platform, faces, modelDimensions(platform), yaw, pitch)
        return out
    }

    private fun save(name: String, bitmap: Bitmap) {
        val dir = previewDir ?: return
        dir.mkdirs()
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun centerPixelsDiffer(bitmap: Bitmap): Boolean {
        // 模型在正中，中心与偏离中心的若干采样点至少有一个不是背景
        for (x in listOf(450, 420, 480, 390, 510)) {
            for (y in listOf(450, 360, 540, 300, 600)) {
                if (bitmap.getPixel(x, y) != background) return true
            }
        }
        return false
    }

    @Test
    fun `四平台正面都能渲染_含封面`() {
        for (platform in CollectionPlatform.entries) {
            val bmp = render(platform, 0f, 0f)
            assertTrue("${platform.label} 正面应有内容", centerPixelsDiffer(bmp))
            save("${platform.label.lowercase()}_front", bmp)
        }
    }

    @Test
    fun `转动角度与背面都能渲染`() {
        val ns2Side = render(CollectionPlatform.NS2, -0.62f, 0.16f)
        assertTrue(centerPixelsDiffer(ns2Side))
        save("ns2_angle", ns2Side)
        val ns2Back = render(CollectionPlatform.NS2, Math.PI.toFloat(), 0f)
        assertTrue(centerPixelsDiffer(ns2Back))
        save("ns2_back", ns2Back)
        val ns1Side = render(CollectionPlatform.NS1, 0.68f, -0.12f)
        assertTrue(centerPixelsDiffer(ns1Side))
        save("ns1_angle", ns1Side)
        val ps4Side = render(CollectionPlatform.PS4, -0.7f, 0.14f)
        assertTrue(centerPixelsDiffer(ps4Side))
        save("ps4_angle", ps4Side)
        val ps5Side = render(CollectionPlatform.PS5, 0.62f, -0.12f)
        assertTrue(centerPixelsDiffer(ps5Side))
        save("ps5_angle", ps5Side)
        val ps5Back = render(CollectionPlatform.PS5, Math.PI.toFloat(), 0f)
        assertTrue(centerPixelsDiffer(ps5Back))
        save("ps5_back", ps5Back)
    }

    @Test
    fun `无封面时用占位贴图也能渲染`() {
        val bmp = render(CollectionPlatform.NS1, 0f, 0f, cover = null)
        assertTrue(centerPixelsDiffer(bmp))
        save("ns1_no_cover", bmp)
        val ps5 = render(CollectionPlatform.PS5, 0.55f, 0.1f, cover = null)
        assertTrue(centerPixelsDiffer(ps5))
        save("ps5_no_cover", ps5)
    }

    @Test
    fun `模型尺寸与角度归一`() {
        val ns = modelDimensions(CollectionPlatform.NS1)
        assertEquals(2.14f, ns.w, 0.0001f)
        assertEquals(3.12f, ns.h, 0.0001f)
        val ps = modelDimensions(CollectionPlatform.PS5)
        assertTrue(ps.h > ps.w)
        assertEquals(0.5f, wrapYaw((2.0 * Math.PI + 0.5).toFloat()), 0.0001f)
        assertEquals(-1f, wrapYaw((-2.0 * Math.PI - 1.0).toFloat()), 0.0001f)
        assertEquals(-Math.PI.toFloat() / 2f, wrapYaw(-Math.PI.toFloat() / 2f), 0.0001f)
    }
}

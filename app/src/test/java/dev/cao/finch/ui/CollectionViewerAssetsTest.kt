package dev.cao.finch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v0.35 本地 3D 查看器资源策略：
 * - 只允许 https://appassets.androidplatform.net/ 下的页面、three.js 脚本与两个 GLB 卡带模型；
 * - 其他协议/主机 403，路径穿越/未知文件/未放行后缀 404；
 * - 打包进 APK 的 GLB 确实是有效模型文件（glTF 头 + 足够体积）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CollectionViewerAssetsTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun bytes(response: android.webkit.WebResourceResponse): ByteArray =
        response.data!!.use { it.readBytes() }

    @Test
    fun `放行本地查看器的页面脚本与两个卡带模型`() {
        val index = serveViewerAsset(context, "https", "appassets.androidplatform.net", "/index.html")
        assertEquals(200, index.statusCode)
        assertEquals("text/html", index.mimeType)
        val html = String(bytes(index), Charsets.UTF_8)
        assertTrue(html.contains("finch3d.js"))
        assertTrue(html.contains("stage"))

        val script = serveViewerAsset(context, "https", "appassets.androidplatform.net", "/finch3d.js")
        assertEquals(200, script.statusCode)
        assertEquals("application/javascript", script.mimeType)
        val js = bytes(script)
        assertTrue("查看器脚本应打包含 three.js 与业务逻辑", js.size > 500_000)
        val jsText = String(js, Charsets.ISO_8859_1)
        assertTrue(jsText.contains("Finch3D"))
        assertTrue(jsText.contains("models/ns1.glb") && jsText.contains("models/ns2.glb"))

        // PS4 / PS5 现成印刷模板（顶栏 LOGO + 书脊版式）也必须在 APK 里并由本地服务放行
        for (name in listOf("/templates/ps5-front.png", "/templates/ps5-spine.png", "/templates/ps4-front.png", "/templates/ps4-spine.png")) {
            val response = serveViewerAsset(context, "https", "appassets.androidplatform.net", name)
            assertEquals(200, response.statusCode)
            assertEquals("image/png", response.mimeType)
            val data = bytes(response)
            assertTrue(name + " 应有模板图体积", data.size > 10_000)
            assertEquals(0x89.toByte(), data[0])
            assertEquals(0x50.toByte(), data[1])
        }

        for (name in listOf("/models/ns1.glb", "/models/ns2.glb")) {
            val response = serveViewerAsset(context, "https", "appassets.androidplatform.net", name)
            assertEquals(200, response.statusCode)
            assertEquals("model/gltf-binary", response.mimeType)
            val data = bytes(response)
            assertTrue(name + " 应有模型体积", data.size > 4_000_000)
            assertEquals("glTF", String(data, 0, 4, Charsets.US_ASCII))
        }
    }

    @Test
    fun `封面走本地短地址提供且只认十六进制 token`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val token = ViewerCoverStore.put(jpeg)
        assertTrue(token.matches(Regex("[0-9a-f]{16}")))

        val ok = serveViewerAsset(context, "https", "appassets.androidplatform.net", "/cover/$token.jpg")
        assertEquals(200, ok.statusCode)
        assertEquals("image/jpeg", ok.mimeType)
        assertTrue(jpeg.contentEquals(bytes(ok)))

        // 不存在的 token、非十六进制 token、路径穿越一律 404
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/cover/0000000000000000.jpg").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/cover/../../x.jpg").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/cover/ABCDEF0123456789.jpg").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/cover/$token.png").statusCode)
    }

    @Test
    fun `拒绝其他协议主机路径穿越与未知文件`() {
        assertEquals(403, serveViewerAsset(context, "http", "appassets.androidplatform.net", "/index.html").statusCode)
        assertEquals(403, serveViewerAsset(context, "https", "evil.example", "/index.html").statusCode)
        assertEquals(403, serveViewerAsset(context, null, "appassets.androidplatform.net", "/index.html").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/../AndroidManifest.xml").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/models/../../x.glb").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/THIRD_PARTY_NOTICES.txt").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/nope.js").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", "/").statusCode)
        assertEquals(404, serveViewerAsset(context, "https", "appassets.androidplatform.net", null).statusCode)
    }
}

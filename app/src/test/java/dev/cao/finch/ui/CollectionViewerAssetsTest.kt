package dev.cao.finch.ui

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 收藏 3D 本地资源策略（v0.36.2 起）：
 * - 查看器直接加载 `file:///android_asset/collection3d/index.html`，不访问任何 http(s) 主机，不靠拦截器出页面；
 * - 脚本、GLB 数据与模板数据都以 `<script>` 本地文件形式打包在 `assets/collection3d/` 下（不走 fetch(file://)）；
 * - GLB 数据确实是有效的模型二进制（解出前 48 字节检查 glTF 头），模板是内联 data:image/png。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CollectionViewerAssetsTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun assetBytes(path: String): ByteArray =
        context.assets.open(path).use { it.readBytes() }

    @Test
    fun `本地入口与脚本数据文件完整打包`() {
        assertEquals("file:///android_asset/collection3d/index.html", VIEWER_LOCAL_ENTRY_URL)
        assertTrue(VIEWER_LOCAL_ENTRY_URL.startsWith("file:///android_asset/"))

        val html = String(assetBytes("collection3d/index.html"), Charsets.UTF_8)
        assertTrue(html.contains("finch3d.js"))
        assertTrue(html.contains("templates/data.js"))
        assertTrue(html.contains("id=\"stage\""))
        assertTrue(html.contains("id=\"loading\""))
        // 真机回归：html/body 用 100vh 或 px 尺寸，不能再只靠 height:100%（某些 WebView 会算成 0px）
        assertTrue(html.contains("100vh") && html.contains("position:fixed"))

        val js = assetBytes("collection3d/finch3d.js")
        assertTrue("查看器脚本应打包含 three.js 与业务逻辑", js.size > 500_000)
        val jsText = String(js, Charsets.ISO_8859_1)
        assertTrue(jsText.contains("Finch3D"))
        assertTrue(jsText.contains("-data.js"))
        assertTrue(jsText.contains("FINCH_TPL"))
        assertTrue(jsText.contains("innerHeight"))

        val tplData = String(assetBytes("collection3d/templates/data.js"), Charsets.US_ASCII)
        assertTrue(tplData.contains("data:image/png;base64,"))
        for (key in listOf("ps5-front", "ps5-spine", "ps4-front", "ps4-spine")) {
            assertTrue("模板 $key 的 data URL 应在打包数据里", tplData.contains("\"$key\""))
        }
        assertTrue("模板数据体积应足够", tplData.length > 900_000)

        for (key in listOf("ns1", "ns2")) {
            val dataJs = String(assetBytes("collection3d/models/$key-data.js"), Charsets.US_ASCII)
            assertTrue(dataJs.startsWith("window.__FINCH_GLB"))
            val b64 = dataJs.substring(dataJs.indexOf("= \"") + 3, dataJs.lastIndexOf('"'))
            assertTrue("$key 模型数据体积应足够", b64.length > 6_000_000)
            val head = Base64.decode(b64.take(64), Base64.DEFAULT)
            assertEquals("glTF", String(head, 0, 4, Charsets.US_ASCII))
        }
    }

    @Test
    fun `APK assets 不包含需要网络拦截的原始模型副本`() {
        // 原样 GLB 不再重复打进包（由 -data.js 提供），减小 APK 体积
        val dirNames = context.assets.list("collection3d/models")?.toList().orEmpty()
        assertTrue("models 目录只应有 data.js 数据脚本，实际：$dirNames", dirNames.all { it.endsWith("-data.js") })
        assertTrue(dirNames.size >= 2)
    }
}

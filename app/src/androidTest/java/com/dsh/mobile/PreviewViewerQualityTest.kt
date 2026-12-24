package com.dsh.mobile

import android.graphics.Bitmap
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dsh.mobile.data.SessionFile
import com.dsh.mobile.ui.FileViewerOverlay
import com.dsh.mobile.ui.decodePreviewBitmap
import com.dsh.mobile.ui.inlineSvgPage
import com.dsh.mobile.ui.theme.DshTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PreviewViewerQualityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun supportedImagesDecodeAndRespectPixelBudget() = runBlocking {
        val src = Bitmap.createBitmap(3600, 2400, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.BLUE)
        val bytes = ByteArrayOutputStream().use { out ->
            src.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        src.recycle()
        val image = decodePreviewBitmap(bytes)!!
        try {
            assertTrue(image.width.toLong() * image.height <= 6_000_000L)
            assertTrue(image.width <= 4096 && image.height <= 4096)
            // Preserve aspect ratio within one rounding pixel.
            assertEquals(1.5, image.width.toDouble() / image.height, 0.01)
            assertEquals(Color.BLUE, image.getPixel(image.width / 2, image.height / 2))
        } finally { image.recycle() }
    }

    @Test fun archiveShowsDownloadInsteadOfBrokenImage() {
        compose.setContent {
            DshTheme("light") {
                FileViewerOverlay(SessionFile("test.zip", "test.zip"), null, null, null, null, false, {}, {})
            }
        }
        compose.onNodeWithText("这个格式没法直接预览，先下载再用其它应用打开").assertIsDisplayed()
        compose.onNodeWithText("下载文件").assertIsDisplayed()
    }

    @Test fun tallSvgStaysInsideActualWebView() {
        checkSvg(500, 1600)
    }

    @Test fun wideSvgStaysInsideActualWebView() {
        checkSvg(1600, 500)
    }

    private fun checkSvg(width: Int, height: Int) {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height" viewBox="0 0 $width $height">
          <style>svg {display:block}</style>
          <rect width="$width" height="$height" fill="red"/>
        </svg>"""
        val ready = CountDownLatch(1)
        val result = AtomicReference<String>()
        compose.setContent {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                view.evaluateJavascript(
                                    """(function(){const r=document.querySelector('#dsh-preview-center>svg').getBoundingClientRect();
                                      return [r.x,r.y,r.width,r.height,window.innerWidth,window.innerHeight];})()""",
                                ) { value -> result.set(value); ready.countDown() }
                            }
                        }
                        loadDataWithBaseURL(null, inlineSvgPage(svg), "text/html", "utf-8", null)
                    }
                },
                modifier = Modifier.size(240.dp, 320.dp),
                onReset = null,
                onRelease = { it.destroy() },
                update = { },
            )
        }
        compose.waitForIdle()
        assertTrue("WebView did not finish layout", ready.await(10, TimeUnit.SECONDS))
        val r = JSONArray(result.get())
        val x = r.getDouble(0)
        val y = r.getDouble(1)
        val w = r.getDouble(2)
        val h = r.getDouble(3)
        val vw = r.getDouble(4)
        val vh = r.getDouble(5)
        val detail = "rect=($x,$y,$w,$h), viewport=($vw,$vh)"
        assertTrue(detail, w > 0 && h > 0)
        assertTrue(detail, x >= -1 && y >= -1 && x + w <= vw + 1 && y + h <= vh + 1)
        assertEquals(detail, width.toDouble() / height, w / h, 0.03)
    }
}

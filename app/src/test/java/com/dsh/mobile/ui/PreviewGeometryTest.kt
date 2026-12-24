package com.dsh.mobile.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.ceil

class PreviewGeometryTest {
    @Test fun smallImageKeepsNativePixels() {
        assertEquals(PreviewSize(1170, 2532), previewSize(1170, 2532))
        assertEquals(PreviewSize(640, 480), previewSize(640, 480))
    }

    @Test fun tallScreenshotPreservesAspectAndUsefulDetail() {
        val target = previewSize(1440, 10000)!!
        assertEquals(4096, target.height)
        assertEquals(589, target.width)
    }

    @Test fun enormousImagesStayInsideMemoryBudget() {
        for ((w, h) in listOf(10000 to 10000, 9000 to 5000, 2 to Int.MAX_VALUE, Int.MAX_VALUE to Int.MAX_VALUE)) {
            val target = previewSize(w, h)!!
            assertTrue(target.width.toLong() * target.height <= 6_000_000L)
            assertTrue(target.width <= 4096 && target.height <= 4096)
            assertTrue(target.width >= 1 && target.height >= 1)
            val sample = previewSample(w, h, target)
            assertTrue(sample >= 1 && (sample and (sample - 1)) == 0)
            assertTrue(ceil(w.toDouble() / sample) * ceil(h.toDouble() / sample) <= 6_000_000)
            assertTrue(ceil(maxOf(w, h).toDouble() / sample) <= 4096)
        }
        assertNull(previewSize(-1, 100))
        assertNull(previewSize(120, 0))
    }

    @Test fun landscapeLetterboxDoesNotPanIntoEmptyVerticalSpace() {
        val fit = previewFit(360f, 720f, 1920f, 1080f)
        assertEquals(360f, fit.width, 0.001f)
        assertEquals(202.5f, fit.height, 0.001f)
        assertEquals(PreviewTransform(2f, 180f, 0f),
            previewClamp(PreviewTransform(2f, 500f, 500f), 360f, 720f, fit))
    }

    @Test fun pinchIsAnchoredAtGestureFocalPoint() {
        val fit = previewFit(400f, 400f, 400f, 400f)
        val transformed = previewGesture(PreviewTransform(), 2f, 0f, 0f, 300f, 100f, 400f, 400f, fit)
        assertEquals(PreviewTransform(2f, -100f, 100f), transformed)
    }

    @Test fun resetAndResizeConstrainZoom() {
        val fit = previewFit(400f, 200f, 100f, 400f)
        assertEquals(PreviewTransform(), previewGesture(PreviewTransform(2f, 100f, 100f), 0.5f, 0f, 0f, 200f, 100f, 400f, 200f, fit))
        assertEquals(PreviewTransform(6f, 0f, -500f), previewClamp(PreviewTransform(8f, 70f, -900f), 400f, 200f, fit))
    }

    @Test fun previewCacheIsScopedByDeviceSessionAndFileRevision() {
        val a = PreviewSession("https://relay.example", "one", "s1")
        val b = a.copy(deviceId = "two")
        val c = a.copy(sessionId = "s2")
        assertNotEquals(previewKey(a, "result.png", 1, 100), previewKey(b, "result.png", 1, 100))
        assertNotEquals(previewKey(a, "result.png", 1, 100), previewKey(c, "result.png", 1, 100))
        assertNotEquals(previewKey(a, "result.png", 1, 100), previewKey(a, "result.png", 2, 100))
        assertNotEquals(previewKey(a, "result.png", 1, 100), previewKey(a, "result.png", 1, 101))
        assertNull(previewKey(a, "result.png", 0, 0))
        assertNull(previewKey(a.copy(deviceId = ""), "@generated/image.png", 0, 0))
        assertEquals(previewKey(a, "@generated/image.png", 0, 100), previewKey(a, "@generated/image.png", 0, 0))
    }

    @Test fun truncatedTextHasDownloadHintAndKeepsCodePointIntact() {
        assertEquals("短文本", boundedPreviewText("短文本", 5))
        val truncated = boundedPreviewText("a😀bcd", 2)
        assertTrue(truncated.startsWith("a\n\n"))
        assertTrue(truncated.contains("完整内容请下载查看"))
        assertFalse(truncated.contains("😀"))
    }
}

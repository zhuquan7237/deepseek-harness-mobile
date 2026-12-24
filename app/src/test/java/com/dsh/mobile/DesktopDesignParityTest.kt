package com.dsh.mobile

import androidx.compose.ui.graphics.toArgb
import com.dsh.mobile.ui.theme.DarkPalette
import com.dsh.mobile.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopDesignParityTest {
    @Test fun coreCanvasAndPrimaryMatchDesktop() {
        val expected = listOf(
            Triple(LightPalette, 0xFFFFFFFF.toInt(), 0xFF0F1115.toInt()),
            Triple(DarkPalette, 0xFF151517.toInt(), 0xFFF9FAFB.toInt()),
        )
        for ((palette, canvas, primary) in expected) {
            assertEquals(canvas, palette.bg.toArgb())
            assertEquals(primary, palette.primaryBtn.toArgb())
            assertEquals(canvas, palette.onPrimaryBtn.toArgb())
        }
        assertEquals(0xFFF9FAFB.toInt(), LightPalette.sidebarBg.toArgb())
        assertEquals(0xFF1B1B1C.toInt(), DarkPalette.sidebarBg.toArgb())
        assertEquals(0xFFEDF3FE.toInt(), LightPalette.bubbleUser.toArgb())
        assertEquals(0xFF283142.toInt(), DarkPalette.bubbleUser.toArgb())
    }
}

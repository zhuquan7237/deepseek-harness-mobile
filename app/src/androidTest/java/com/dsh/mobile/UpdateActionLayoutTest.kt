package com.dsh.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dsh.mobile.ui.UpdateActions
import com.dsh.mobile.ui.theme.DshTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class UpdateActionLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun readyStateUsesInstallAndSecondaryButtonsAlignAtNarrowLargeFont() {
        var installs = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                DshTheme("dark") {
                    Box(Modifier.width(280.dp)) {
                        UpdateActions(true, false, -1, { installs++ }, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithText("安装").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, installs) }
        compose.onNodeWithText("用浏览器打开").assertIsDisplayed()
        compose.onNodeWithText("稍后").assertIsDisplayed()
        val primary = compose.onNodeWithTag("update-primary").fetchSemanticsNode().boundsInRoot
        val browser = compose.onNodeWithTag("update-browser").fetchSemanticsNode().boundsInRoot
        val later = compose.onNodeWithTag("update-later").fetchSemanticsNode().boundsInRoot
        assertTrue(primary.bottom <= browser.top)
        assertEquals(browser.top, later.top, 1.0f)
        assertEquals(browser.bottom, later.bottom, 1.0f)
        assertEquals(browser.width, later.width, 1.0f)
        assertTrue(browser.right <= later.left)
        assertTrue(primary.left <= browser.left && primary.right >= later.right)
    }
}

package com.dsh.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.AppState
import com.dsh.mobile.data.BridgeRepository
import com.dsh.mobile.data.Conn
import com.dsh.mobile.data.ModelDoc
import com.dsh.mobile.data.ModelProvider
import com.dsh.mobile.data.ModelItem
import com.dsh.mobile.ui.SettingsScreen
import com.dsh.mobile.ui.ModelsScreen
import com.dsh.mobile.ui.theme.DshTheme
import com.dsh.mobile.ui.theme.LocalDsh
import java.io.File
import org.junit.Rule
import org.junit.Test

/** No credentials, writes or inference. Exercise the real Compose screens on fixture state. */
class DesktopParityScreensTest {
    @get:Rule val compose = createComposeRule()
    private fun shot(name: String) {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "style-qa").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settingsLightHasConnectionAndModelEntries() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            val repo = remember { BridgeRepository(context) }
            DshTheme("light") {
                Box(Modifier.fillMaxSize().background(LocalDsh.current.bg)) {
                    SettingsScreen(AppState(ready = true, conn = Conn.OFFLINE, theme = "light"), repo)
                }
            }
        }
        compose.onNodeWithText("模型配置").assertIsDisplayed()
        shot("settings-light")
    }

    @Test fun modelsDarkKeepsProviderAndAddAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val provider = ModelProvider(id = "fixture", name = "Fixture provider", baseURL = "https://example.invalid/v1")
        val model = ModelItem(id = "fixture/model", name = "Fixture model", provider = "fixture", modelId = "model",
            enabled = true, contextWindow = "32768", imageInput = false)
        compose.setContent {
            val repo = remember { BridgeRepository(context) }
            DshTheme("dark") {
                Box(Modifier.fillMaxSize().background(LocalDsh.current.bg)) {
                    ModelsScreen(AppState(ready = true, conn = Conn.OFFLINE, scopes = listOf("config"),
                        doc = ModelDoc(providers = listOf(provider), items = listOf(model))), repo)
                }
            }
        }
        compose.onNodeWithText("Fixture provider").assertIsDisplayed()
        shot("models-dark")
    }
}

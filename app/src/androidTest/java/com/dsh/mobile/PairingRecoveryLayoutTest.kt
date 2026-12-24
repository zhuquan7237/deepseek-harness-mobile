package com.dsh.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.AppState
import com.dsh.mobile.data.BridgeRepository
import com.dsh.mobile.data.PairingDraft
import com.dsh.mobile.data.ToastMsg
import com.dsh.mobile.ui.PairingScreen
import com.dsh.mobile.ui.theme.DshTheme
import org.junit.Rule
import org.junit.Test

/** Synthetic form state only; no network request or production pairing. */
class PairingRecoveryLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun scannerManualFallbackRevealsAddressAndCode() {
        val repo = BridgeRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        repo.pairingDraft = PairingDraft("https://example.invalid", "test phone", false)
        compose.setContent {
            DshTheme("light") {
                PairingScreen(AppState(ready = true), repo, manualRequested = true)
            }
        }
        compose.onNodeWithText("服务器地址").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("配对码").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("用配对码配对").performScrollTo().assertIsDisplayed()
    }

    @Test fun pairingFailureRemainsVisibleInFormWithDiagnosticEntry() {
        val repo = BridgeRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        compose.setContent {
            DshTheme("dark") {
                PairingScreen(
                    AppState(ready = true, toast = ToastMsg("配对失败：测试网络超时", 100)),
                    repo,
                )
            }
        }
        compose.onNodeWithText("配对失败：测试网络超时").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("查看诊断日志").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("服务器地址").performScrollTo().assertIsDisplayed()
    }
}

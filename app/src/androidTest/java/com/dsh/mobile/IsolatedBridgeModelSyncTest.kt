package com.dsh.mobile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.View
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Opt-in: run only against the desktop team's disposable loopback bridge fixture. */
@RunWith(AndroidJUnit4::class)
class IsolatedBridgeModelSyncTest {
    @Test fun newlyAddedDesktopModelAppearsWithoutManualRefresh() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val base = args.getString("qaBridge").orEmpty()
        val code = args.getString("qaPair").orEmpty()
        assumeTrue(base == "http://10.0.2.2:17877" && code.isNotBlank())
        val repo = (inst.targetContext.applicationContext as DshApp).repo
        fun await(label: String, predicate: () -> Boolean) {
            val end = System.currentTimeMillis() + 25000
            while (!predicate() && System.currentTimeMillis() < end) Thread.sleep(50)
            assertTrue(label, predicate())
        }
        fun hasModel(id: String) = repo.state.value.doc?.items?.any { it.provider == "qa" && it.modelId == id } == true
        await("repository initialized") { repo.state.value.ready }
        try {
            inst.runOnMainSync { repo.pair(base, code, "isolated-sync-emulator", withConfig = false) }
            await("paired and WebSocket online, original catalog loaded") {
                repo.state.value.connected && repo.state.value.view == View.SESSIONS && hasModel("qa-before")
            }
            assertTrue("fixture must not already contain added model", !hasModel("qa-added-desktop"))
            val start = System.currentTimeMillis()
            val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
            client.newCall(Request.Builder().url("$base/qa/add").post("".toRequestBody()).build()).execute().use {
                assertTrue("isolated desktop mutation succeeded", it.isSuccessful)
            }
            // No refresh call, no navigation, no restart: the desktop's real event must invalidate the catalog.
            await("live model appeared after desktop settings event") { hasModel("qa-added-desktop") && hasModel("qa-before") }
            println("DSH_ISOLATED_MODEL_SYNC_MS=" + (System.currentTimeMillis() - start))
        } finally { inst.runOnMainSync { repo.unpair() } }
    }
}

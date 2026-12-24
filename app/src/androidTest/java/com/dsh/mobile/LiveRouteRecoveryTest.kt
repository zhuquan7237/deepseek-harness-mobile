package com.dsh.mobile

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.BridgeApi
import com.dsh.mobile.data.BridgeRepository
import com.dsh.mobile.data.SettingsStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Live opt-in test; read-only disposable device, never writes production history. */
@RunWith(AndroidJUnit4::class)
class LiveRouteRecoveryTest {
    @Test fun restoresSameDeviceThroughHealthyAliasWithoutPairingAgain() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val nav = args.getString("relayBase").orEmpty()
        val code = args.getString("pairCode").orEmpty()
        assumeTrue(nav.startsWith("https://nav-cn.zhuquan.xyz/m/") && code.isNotEmpty())
        val direct = nav.replace("nav-cn.zhuquan.xyz", "cn.zhuquan.xyz:8443")
        val context = inst.targetContext.applicationContext
        val store = SettingsStore(context)
        val client = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
        val api = BridgeApi(client).apply { base = nav }
        val pair = runBlocking { api.pair(nav, code, "DSH Android Emulator QA Dec24", "Android QA", listOf("read")) }
        val token = pair.getString("token")
        val device = pair.getJSONObject("device")
        val id = device.getString("id")
        val directProbe = runBlocking { runCatching { BridgeApi(client).apply { base = direct }.meta(token) } }
        assumeTrue("requires current direct TLS failure to exercise fallback", directProbe.isFailure)
        var repo: BridgeRepository? = null
        runBlocking { store.saveRoutes("[]"); store.savePair(direct, token, device) }
        val started = SystemClock.elapsedRealtime()
        try {
            inst.runOnMainSync { repo = BridgeRepository(context) }
            val end = started + 35000
            while (SystemClock.elapsedRealtime() < end) {
                val state = repo!!.state.value
                if (state.connected && state.base != direct && state.sessions.isNotEmpty() && state.device?.id == id) break
                Thread.sleep(100)
            }
            val state = repo!!.state.value
            assertTrue("fallback connects and restores actual session list", state.connected && state.base != direct && state.sessions.isNotEmpty())
            assertEquals("same device", id, state.device?.id)
            assertTrue("same token", token == state.token)
            assertTrue("same mount", state.base.substringAfter("/m/") == nav.substringAfter("/m/"))
            println("DSH_ROUTE_RECOVERY_MS=" + (SystemClock.elapsedRealtime() - started))
        } finally {
            inst.runOnMainSync { repo?.unpair() }
            runBlocking { store.clearBinding(); store.saveRoutes("[]") }
        }
    }
}

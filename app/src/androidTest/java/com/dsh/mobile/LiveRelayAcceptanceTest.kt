package com.dsh.mobile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.BridgeApi
import com.dsh.mobile.data.EventStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Requires a disposable pairing code supplied at run time. No model inference. */
@RunWith(AndroidJUnit4::class)
class LiveRelayAcceptanceTest {
    @Test fun pairsReadsSessionsAndReceivesRealRelayEvents() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val base = args.getString("relayBase").orEmpty()
        val code = args.getString("pairCode").orEmpty()
        assumeTrue("requires explicitly supplied test route and temporary pairing code", base.isNotEmpty() && code.isNotEmpty())
        val client = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
        val api = BridgeApi(client).also { it.base = base }
        val pair = api.pair(base, code, "DSH Android Emulator QA Dec24", "Android QA", listOf("read"))
        val token = pair.optString("token")
        assertTrue("device token granted", pair.optBoolean("ok") && token.isNotEmpty())
        assertTrue("metadata on live bridge", api.meta(token).optBoolean("ok"))
        assertTrue("actual session list transport", api.sessions(token, "").optBoolean("ok"))
        val hello = CountDownLatch(1); val pong = CountDownLatch(1)
        val socket = client.newWebSocket(Request.Builder().url(EventStream.wsUrl(base, token)).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"hello","since":0,"epoch":""}""")
                webSocket.send("""{"type":"ping"}""")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = JSONObject(text)
                if (message.optString("kind") == "hello") hello.countDown()
                if (message.optString("title") == "pong") pong.countDown()
            }
        })
        try {
            assertTrue("relay event hello", hello.await(15, TimeUnit.SECONDS))
            assertTrue("relay heartbeat pong", pong.await(15, TimeUnit.SECONDS))
        } finally { socket.close(1000, "QA complete") }
    }
    @Test fun realAppRepositoryReachesOnlineSessionScreen() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val base = args.getString("relayBase").orEmpty(); val code = args.getString("pairCode").orEmpty()
        assumeTrue(base.isNotEmpty() && code.isNotEmpty())
        val repo = (inst.targetContext.applicationContext as DshApp).repo
        fun waitFor(label: String, predicate: () -> Boolean) {
            val end = android.os.SystemClock.elapsedRealtime() + 30000
            while (!predicate() && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(100)
            assertTrue(label, predicate())
        }
        waitFor("app initialized") { repo.state.value.ready }
        try {
            inst.runOnMainSync { repo.pair(base, code, "DSH Android Emulator QA Dec24", withConfig = false) }
            waitFor("app repository enters online session screen") {
                val state = repo.state.value
                state.connected && state.view == com.dsh.mobile.data.View.SESSIONS && state.device != null && state.server?.hostName?.isNotBlank() == true
            }
            waitFor("live session list arrived") { repo.state.value.sessions.isNotEmpty() }
            waitFor("live model catalog arrived automatically") { repo.state.value.doc != null && !repo.state.value.modelsLoading }
            val state = repo.state.value
            val liveApi = BridgeApi(OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()).apply { this.base = state.base }
            val expected = runBlocking {
                com.dsh.mobile.data.Wire.parseModelDoc(liveApi.models(state.token!!).getJSONObject("doc"))
            }
            assertTrue("desktop/mobile catalog identical", expected.items.map { it.provider to it.modelId } ==
                state.doc!!.items.map { it.provider to it.modelId })
            println("DSH verified model count=" + expected.items.size)
        } finally { inst.runOnMainSync { repo.unpair() } }
    }

}

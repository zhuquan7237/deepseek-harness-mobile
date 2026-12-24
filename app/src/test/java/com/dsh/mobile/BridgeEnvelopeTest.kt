package com.dsh.mobile

import com.dsh.mobile.data.BridgeApi
import com.dsh.mobile.data.BridgeException
import com.dsh.mobile.data.Wire
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class BridgeEnvelopeTest {
    private fun api(status: Int, body: String) = BridgeApi(OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status)
            .message("fixture").body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()).also { it.base = "https://relay.invalid/m/test" }
    @Test fun plainEngine401DoesNotRevokeDevice() = runBlocking {
        val error = runCatching { api(401, "unauthorized").meta("test") }.exceptionOrNull() as BridgeException
        assertEquals("E_GATEWAY", error.code)
    }
    @Test fun explicitBridge401RevokesDevice() = runBlocking {
        val error = runCatching { api(401, """{"ok":false,"code":"E_UNAUTHORIZED"}""").meta("test") }.exceptionOrNull() as BridgeException
        assertEquals("E_UNAUTHORIZED", error.code)
    }
    @Test fun jsonGateway503NeverLooksOnline() = runBlocking {
        val error = runCatching { api(503, """{"error":"offline"}""").meta("test") }.exceptionOrNull() as BridgeException
        assertEquals("E_GATEWAY", error.code)
    }
    @Test fun successEnvelopeMustProveDeviceIdentity() = runBlocking {
        val error = runCatching { api(200, "{}").meta("test") }.exceptionOrNull() as BridgeException
        assertEquals("E_PROTOCOL", error.code)
    }
    @Test fun successfulMeta() = runBlocking {
        assertTrue(api(200, """{"ok":true,"device":{"id":"qa"},"server":{}}""").meta("test").getBoolean("ok"))
    }
    @Test fun pastedQrBasePreservesDeviceMount() {
        assertEquals("https://nav-cn.zhuquan.xyz/m/fixture", Wire.normalizePairBase("https://nav-cn.zhuquan.xyz/m/fixture/mobile/?pair=TEST-1234"))
        assertNull(Wire.normalizePairBase("https://user:secret@nav-cn.zhuquan.xyz/m/fixture"))
    }
    @Test fun existingRelayMountCanRecoverWithoutPairingAgain() {
        assertFalse(Wire.needsLegacyRepair("https://relay.zhuquan.xyz/m/fixture"))
        assertFalse(Wire.needsLegacyRepair("https://m.zhuquan.xyz/m/fixture"))
        assertTrue(Wire.needsLegacyRepair("https://m.zhuquan.xyz"))
    }


    @Test fun newSessionCarriesSelectedWorkspaceOnlyWhenProvided() = runBlocking {
        val bodies = mutableListOf<org.json.JSONObject>()
        val api = BridgeApi(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("POST", request.method)
            assertTrue(request.url.encodedPath.endsWith("/mobile/sessions"))
            val buffer = okio.Buffer()
            request.body!!.writeTo(buffer)
            bodies.add(org.json.JSONObject(buffer.readUtf8()))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("fixture").body("""{"ok":true,"sessionId":"qa"}""".toResponseBody()).build()
        }.build()).also { it.base = "https://relay.invalid/m/test" }
        assertEquals("qa", api.createSession("test", "D:/Workspace/Alpha"))
        assertEquals("qa", api.createSession("test"))
        assertEquals("D:/Workspace/Alpha", bodies[0].getString("cwd"))
        assertFalse(bodies[1].has("cwd"))
    }
}

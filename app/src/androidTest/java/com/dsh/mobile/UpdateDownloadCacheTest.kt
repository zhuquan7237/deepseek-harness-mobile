package com.dsh.mobile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.UpdateInfo
import com.dsh.mobile.data.Updater
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Uses the emulator's own signed APK as a fixture, not a production request. */
@RunWith(AndroidJUnit4::class)
class UpdateDownloadCacheTest {
    @Test fun completedDownloadSurvivesCancellationReopenAndOfflineRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = File(context.applicationInfo.sourceDir)
        val version = BuildConfig.VERSION_NAME
        val info = UpdateInfo(version, "https://example.invalid/update.apk", "test notes",
            Updater.digest(fixture), fixture.length(), "fixture")
        val dir = File(context.filesDir, "updates")
        val target = File(dir, "dsh-mobile-${version}.apk")
        val meta = File(dir, "ready.json")
        val part = File(dir, target.name + ".part.apk")
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(fixture.readBytes().toResponseBody("application/vnd.android.package-archive".toMediaType())).build()
        }.build()
        val offline = OkHttpClient.Builder().addInterceptor {
            throw AssertionError("cached update must not access the network")
        }.build()
        assertFalse("dedicated emulator must have no prior fixture", target.exists() || meta.exists())
        try {
            assertFalse(Updater.downloaded(context, info))
            val first = Updater.download(client, context, info) {}
            assertEquals(1, calls.get())
            assertTrue(Updater.downloaded(context, info))
            assertEquals(first, Updater.download(offline, context, info) {})
            assertEquals(1, calls.get())
            val pending = Updater.pendingUpdate(context, "0.0.1")
            assertNotNull("offline cold-start metadata", pending)
            assertEquals(version, pending!!.version)
            assertEquals(first, Updater.download(offline, context, pending) {})
            assertNull("already installed version should not be offered", Updater.pendingUpdate(context, version))
            target.writeBytes(byteArrayOf(1, 2, 3))
            assertFalse("truncated file not reusable", Updater.downloaded(context, info))
            assertNull(Updater.pendingUpdate(context, "0.0.1"))
            val repaired = Updater.download(client, context, info) {}
            assertEquals(2, calls.get())
            assertEquals(info.sha256, Updater.digest(repaired))
            assertFalse(part.exists())
            val wrong = info.copy(sha256 = "0".repeat(64))
            assertFalse(Updater.downloaded(context, wrong))
            val error = runCatching { Updater.download(client, context, wrong) {} }.exceptionOrNull()
            assertNotNull("wrong digest must fail", error)
            assertFalse("partial file must be removed", part.exists())
            assertTrue("verified prior APK retained", Updater.downloaded(context, info))
        } finally {
            target.delete(); part.delete(); meta.delete()
        }
    }
}

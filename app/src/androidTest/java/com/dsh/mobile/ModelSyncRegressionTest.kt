package com.dsh.mobile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dsh.mobile.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread


/** Exercises actual repository HTTP and event handling, without touching any real desktop. */
@RunWith(AndroidJUnit4::class)
class ModelSyncRegressionTest {
    private class Server(private val respond: (String, JSONObject) -> String) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}"
        private val workers = CopyOnWriteArrayList<Thread>()
        private val acceptor = thread {
            try {
                while (!socket.isClosed) {
                    val client = socket.accept()
                    workers.add(thread {
                        try {
                            client.use { s ->
                                s.soTimeout = 15000
                                val input = s.getInputStream()
                                val header = java.io.ByteArrayOutputStream()
                                var last = ""
                                while (!last.endsWith("\r\n\r\n")) {
                                    val b = input.read()
                                    check(b >= 0)
                                    header.write(b)
                                    last = (last + b.toChar()).takeLast(4)
                                }
                                val lines = header.toString("UTF-8").split("\r\n")
                                val path = lines.first().split(" ")[1]
                                val len = lines.firstOrNull { it.startsWith("Content-Length:", true) }
                                    ?.substringAfter(':')?.trim()?.toInt() ?: 0
                                val bytes = ByteArray(len)
                                var n = 0
                                while (n < len) { val count = input.read(bytes, n, len - n); check(count > 0); n += count }
                                val json = if (len == 0) JSONObject() else JSONObject(String(bytes, Charsets.UTF_8))
                                val body = respond(path, json).toByteArray(Charsets.UTF_8)
                                s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body)
                                s.getOutputStream().flush()
                            }
                        } catch (_: Exception) { }
                    })
                }
            } catch (_: java.net.SocketException) { }
        }
        override fun close() {
            socket.close()
            acceptor.join(3000)
            workers.forEach { it.join(3000) }
        }
    }


    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun await(message: String, test: () -> Boolean) {
        val end = System.currentTimeMillis() + 12000
        while (!test() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue(message, test())
    }
    private fun doc(vararg models: String): String {
        val items = JSONArray()
        for (m in models) items.put(JSONObject().put("provider", "fixture").put("modelId", m)
            .put("name", "Display $m").put("enabled", true))
        return JSONObject().put("ok", true).put("doc", JSONObject().put("revision", models.size)
            .put("overlayRevision", 1).put("items", items).put("providers", JSONArray())).toString()
    }
    private fun names(state: MutableStateFlow<AppState>) = state.value.doc?.items?.map { it.modelId }.orEmpty()
    private fun event(repo: BridgeRepository, type: String, sid: String = "", data: JSONObject = JSONObject()) {
        repo.javaClass.getDeclaredMethod("handleFrame", JSONObject::class.java).apply { isAccessible = true }
            .invoke(repo, JSONObject().put("kind", "event").put("type", type).put("sessionId", sid).put("data", data))
    }
    private fun fixture(url: String, state: MutableStateFlow<AppState>, api: BridgeApi, token: String = "model-fixture") {
        inst.runOnMainSync {
            api.base = url
            state.value = AppState(ready = true, view = View.CHAT, conn = Conn.ONLINE, token = token,
                base = url, sessionId = "model-sync-session")
        }
    }
    private fun withRepo(test: (BridgeRepository, MutableStateFlow<AppState>, BridgeApi) -> Unit) {
        val repo = (inst.targetContext.applicationContext as DshApp).repo
        Thread.sleep(400)
        @Suppress("UNCHECKED_CAST")
        val state = repo.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<AppState>
        val api = repo.javaClass.getDeclaredField("api").apply { isAccessible = true }.get(repo) as BridgeApi
        try { test(repo, state, api) }
        finally {
            inst.runOnMainSync {
                repo.javaClass.getDeclaredMethod("resetModelSync").apply { isAccessible = true }.invoke(repo)
                state.value = AppState(ready = true)
            }
        }
    }

    @Test fun cachedCatalogRefreshesOnResumeAndDesktopInvalidation() = withRepo { repo, state, api ->
        val response = AtomicReference(doc("old"))
        Server { path, _ ->
            when {
                path == "/mobile/models" -> response.get()
                path.contains("/history") -> """{"ok":true,"items":[]}"""
                else -> """{"ok":true,"items":[]}"""
            }
        }.use { server ->
            fixture(server.url, state, api)
            inst.runOnMainSync { repo.loadModels() }
            await("first catalog") { names(state) == listOf("old") && !state.value.modelsLoading }
            response.set(doc("old", "desktop-added"))
            inst.runOnMainSync { repo.onResumed() }
            await("foreground must refresh cached catalog") { names(state).contains("desktop-added") }
            response.set(doc("replacement"))
            inst.runOnMainSync { event(repo, "models/changed") }
            await("live invalidation must remove and add models without reopening") { names(state) == listOf("replacement") }
            response.set("""{"ok":true}""")
            inst.runOnMainSync { repo.loadModels() }
            await("bad response completed") { !state.value.modelsLoading }
            assertEquals("malformed response must not erase last usable list", listOf("replacement"), names(state))
        }
    }

    @Test fun burstDuringOldRequestCoalescesOneTrailingSnapshot() = withRepo { repo, state, api ->
        val first = CountDownLatch(1); val release = CountDownLatch(1); val reads = AtomicInteger()
        try {
            Server { path, _ ->
                if (path != "/mobile/models") """{"ok":true}"""
                else if (reads.incrementAndGet() == 1) {
                    first.countDown(); release.await(10, TimeUnit.SECONDS); doc("old")
                } else doc("new")
            }.use { server ->
                fixture(server.url, state, api)
                inst.runOnMainSync { repo.loadModels() }
                assertTrue(first.await(10, TimeUnit.SECONDS))
                inst.runOnMainSync { repeat(12) { event(repo, "models/changed") } }
                assertEquals("no parallel fetches", 1, reads.get())
                release.countDown()
                await("trailing read must win") { names(state) == listOf("new") && !state.value.modelsLoading }
                assertEquals("one trailing fetch for the burst", 2, reads.get())
            }
        } finally { release.countDown() }
    }

    @Test fun staleResponseFromOldBindingCannotOverwriteNewCatalog() = withRepo { repo, state, api ->
        val first = CountDownLatch(1); val release = CountDownLatch(1)
        try {
            Server { path, _ ->
                if (path == "/mobile/models") {
                    first.countDown(); release.await(10, TimeUnit.SECONDS); doc("old-binding")
                } else """{"ok":true}"""
            }.use { old ->
                Server { path, _ -> if (path == "/mobile/models") doc("new-binding") else """{"ok":true}""" }.use { next ->
                    fixture(old.url, state, api, "old-binding")
                    inst.runOnMainSync { repo.loadModels() }
                    assertTrue(first.await(10, TimeUnit.SECONDS))
                    fixture(next.url, state, api, "new-binding")
                    inst.runOnMainSync { repo.loadModels() }
                    await("new host catalog") { names(state) == listOf("new-binding") }
                    release.countDown()
                    Thread.sleep(500)
                    assertEquals(listOf("new-binding"), names(state))
                }
            }
        } finally { release.countDown() }
    }

    @Test fun desktopSelectionUpdatesCurrentSessionAndEffortWithoutReentering() = withRepo { repo, state, api ->
        val summary = JSONObject().put("sessionId", "model-sync-session").put("projections", JSONObject().put("values",
            JSONObject().put("title", "renamed on desktop").put("modelSelection", JSONObject().put("next",
                JSONObject().put("provider", "fixture").put("model", "new").put("reasoningEffort", "high")))))
        Server { path, _ -> when {
            path == "/mobile/models" -> doc("old", "new")
            path.startsWith("/mobile/sessions?") || path == "/mobile/sessions" ->
                JSONObject().put("items", JSONArray().put(summary)).toString()
            path.contains("/history") -> """{"ok":true,"items":[]}"""
            else -> """{"ok":true,"items":[]}"""
        } }.use { server ->
            fixture(server.url, state, api)
            inst.runOnMainSync { repo.loadModels() }
            await("catalog") { names(state).contains("new") }
            inst.runOnMainSync {
                event(repo, "model/selection", "model-sync-session",
                    JSONObject().put("provider", "fixture").put("model", "new").put("reasoningEffort", "high"))
            }
            await("live selected model") { state.value.modelId == "new" && state.value.reasoningEffort == "high" }
            assertEquals("Display new", state.value.modelLabel)
            inst.runOnMainSync {
                event(repo, "model/selection", "another-session",
                    JSONObject().put("provider", "fixture").put("model", "old"))
            }
            assertEquals("other session must not change this session", "new", state.value.modelId)
        }
    }

    @Test fun readDuringMobileSaveDoesNotRevertOptimisticEditAndRefreshesAfterAck() = withRepo { repo, state, api ->
        val read = CountDownLatch(1); val releaseRead = CountDownLatch(1)
        val put = CountDownLatch(1); val releasePut = CountDownLatch(1)
        val gets = AtomicInteger()
        try {
            Server { path, body ->
                if (path != "/mobile/models") """{"ok":true}"""
                else if (body.has("items")) {
                    put.countDown(); releasePut.await(10, TimeUnit.SECONDS); doc("old", "mobile-new", "desktop-new")
                } else when (gets.incrementAndGet()) {
                    1 -> doc("old")
                    2 -> { read.countDown(); releaseRead.await(10, TimeUnit.SECONDS); doc("old") }
                    else -> doc("old", "mobile-new", "desktop-new")
                }
            }.use { server ->
                fixture(server.url, state, api)
                inst.runOnMainSync { repo.loadModels() }
                await("initial ack") { names(state) == listOf("old") }
                inst.runOnMainSync { repo.loadModels() }
                assertTrue(read.await(10, TimeUnit.SECONDS))
                inst.runOnMainSync {
                    repo.mutateModels { items -> items + items.first().copy(id = "fixture::mobile-new", modelId = "mobile-new", name = "Mobile new") }
                }
                assertTrue(put.await(10, TimeUnit.SECONDS))
                releaseRead.countDown()
                Thread.sleep(300)
                assertTrue("unacknowledged edit preserved", names(state).contains("mobile-new"))
                inst.runOnMainSync { event(repo, "models/changed") }
                releasePut.countDown()
                await("merged result includes both edits") {
                    names(state).containsAll(listOf("mobile-new", "desktop-new")) && !state.value.modelsSaving
                }
                await("post-save invalidation re-read") { gets.get() >= 3 }
            }
        } finally { releaseRead.countDown(); releasePut.countDown() }
    }

    @Test fun secondQueuedEditSendsItsRealBaseNotTheMergedAck() = withRepo { repo, state, api ->
        val first = CountDownLatch(1); val release = CountDownLatch(1)
        val writes = AtomicInteger(); val secondBase = AtomicReference<List<String>>()
        val secondItems = AtomicReference<List<String>>()
        fun ids(body: JSONObject, key: String): List<String> {
            val array = body.getJSONArray(key)
            return (0 until array.length()).map { array.getJSONObject(it).getString("modelId") }
        }
        try {
            Server { path, body ->
                if (path != "/mobile/models") """{"ok":true}"""
                else if (!body.has("items")) {
                    if (writes.get() >= 2) doc("old", "mobile-one", "mobile-two", "desktop-new") else doc("old")
                } else if (writes.incrementAndGet() == 1) {
                    first.countDown(); release.await(10, TimeUnit.SECONDS); doc("old", "mobile-one", "desktop-new")
                } else {
                    secondBase.set(ids(body, "base")); secondItems.set(ids(body, "items"))
                    doc("old", "mobile-one", "mobile-two", "desktop-new")
                }
            }.use { server ->
                fixture(server.url, state, api)
                inst.runOnMainSync { repo.loadModels() }
                await("initial catalog") { names(state) == listOf("old") }
                inst.runOnMainSync {
                    repo.mutateModels { rows -> rows + rows.first().copy(id = "fixture::mobile-one", modelId = "mobile-one") }
                }
                assertTrue(first.await(10, TimeUnit.SECONDS))
                inst.runOnMainSync {
                    repo.mutateModels { rows -> rows + rows.first().copy(id = "fixture::mobile-two", modelId = "mobile-two") }
                }
                release.countDown()
                await("second PUT completed") { writes.get() == 2 && !state.value.modelsSaving && secondBase.get() != null }
                assertEquals(listOf("old", "mobile-one"), secondBase.get())
                assertEquals(listOf("old", "mobile-one", "mobile-two"), secondItems.get())
                assertTrue("remote addition preserved", names(state).contains("desktop-new"))
            }
        } finally { release.countDown() }
    }


    @Test fun desktopSessionChangeRefreshesTitleAndSessionListWhileChatOpen() = withRepo { repo, state, api ->
        val title = AtomicReference("old title")
        val count = AtomicInteger(1)
        Server { path, _ ->
            if (path.startsWith("/mobile/sessions?") || path == "/mobile/sessions") {
                val sessions = JSONArray()
                for (i in 0 until count.get()) {
                    sessions.put(JSONObject().put("sessionId", if (i == 0) "model-sync-session" else "new-session")
                        .put("projections", JSONObject().put("values", JSONObject().put("title", title.get()))))
                }
                JSONObject().put("items", sessions).toString()
            } else """{"ok":true,"items":[]}"""
        }.use { server ->
            fixture(server.url, state, api)
            inst.runOnMainSync { repo.loadSessions() }
            await("initial session metadata") { state.value.sessionTitle == "old title" }
            title.set("new title"); count.set(2)
            inst.runOnMainSync { event(repo, "session/changed", data = JSONObject().put("sessionId", "model-sync-session").put("reason", "title")) }
            await("desktop rename and new session visible") { state.value.sessionTitle == "new title" && state.value.sessions.size == 2 }
        }
    }


}

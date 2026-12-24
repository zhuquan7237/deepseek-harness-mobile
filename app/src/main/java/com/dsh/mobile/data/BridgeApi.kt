package com.dsh.mobile.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** A failure the bridge reported, carrying its machine-readable code. */
class BridgeException(val code: String, override val message: String) : Exception(message)

/**
 * REST half of the mobile protocol. Every call goes through [call] so the
 * envelope rules ({ok:false, code, message}; 401 means the token is gone) live
 * in exactly one place.
 */
class BridgeApi(private val client: OkHttpClient) {

    /** Origin such as `https://m.zhuquan.xyz`; paths below are appended. */
    @Volatile
    var base: String = ""

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private suspend fun call(
        method: String,
        path: String,
        token: String?,
        body: JSONObject? = null,
        baseOverride: String? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val root = (baseOverride ?: base).trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val builder = Request.Builder().url(root + path)
        if (token != null) builder.header("Authorization", "Bearer $token")
        val payload = when {
            body != null -> body.toString().toRequestBody(jsonType)
            method != "GET" -> "{}".toRequestBody(jsonType)
            else -> null
        }
        builder.method(method, payload)
        client.newCall(builder.build()).execute().use { response -> readEnvelope(response) }
    }

    /** 统一的响应信封处理：401 = 令牌失灵；{ok:false} = 带 code 的业务失败。 */
    private fun readEnvelope(response: okhttp3.Response): JSONObject {
        val text = response.body?.string().orEmpty()
        val json = try {
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } catch (_: Exception) {
            // The engine or an edge gateway may return a plain-text 401. It is
            // not evidence that the bridge revoked the device token.
            throw BridgeException(if (response.isSuccessful) "E_PROTOCOL" else "E_GATEWAY", "服务器响应无法解析（HTTP ${response.code}）")
        }
        if (response.code == 401 && json.optString("code") == "E_UNAUTHORIZED" && !json.optBoolean("ok", true)) {
            throw BridgeException("E_UNAUTHORIZED", json.optString("message").ifEmpty { "令牌已失效，请重新配对" })
        }
        if (!response.isSuccessful) {
            throw BridgeException("E_GATEWAY", "中继或电脑端暂不可用（HTTP ${response.code}），原配对保留")
        }
        if (json.optBoolean("ok", true).not()) {
            throw BridgeException(
                json.optString("code").ifEmpty { "E_UNKNOWN" },
                json.optString("message").ifEmpty { "请求失败" },
            )
        }
        return json
    }

    /** Pair this phone with the desktop; returns the raw pair response. */
    suspend fun pair(
        base: String,
        code: String,
        deviceName: String,
        platform: String,
        scopes: List<String> = listOf("read", "prompt"),
    ): JSONObject =
        call(
            "POST", "/mobile/pair", token = null,
            body = JSONObject()
                .put("code", code)
                .put("deviceName", deviceName)
                .put("platform", platform)
                .put("scopes", JSONArray(scopes)),
            baseOverride = base,
        )

    suspend fun meta(token: String): JSONObject {
        val response = call("GET", "/mobile/meta", token)
        if (!response.optBoolean("ok", false) || response.optJSONObject("device") == null || response.optJSONObject("server") == null) {
            throw BridgeException("E_PROTOCOL", "电脑端身份响应不完整，原配对保留")
        }
        return response
    }

    /** 审批（K2-A 只读列表）。 */
    suspend fun approvals(token: String): JSONObject = call("GET", "/mobile/approvals", token)

    suspend fun questions(token: String): JSONObject = call("GET", "/mobile/questions", token)

    suspend fun answerQuestion(token: String, eventId: String, answers: JSONArray): JSONObject =
        call(
            "POST",
            "/mobile/questions/answer",
            token,
            JSONObject().put("eventId", eventId).put("answers", answers),
        )

    suspend fun sessions(token: String, query: String): JSONObject {
        // view=lite：桥接 0.2.23 起服务端只回手机用的字段（载荷 ~1/4.5）；
        // 老桥接忽略未知参数、还回全量，解析端兼容两种形状。
        val suffix = if (query.isBlank()) "?view=lite" else "?view=lite&query=" + URLEncoder.encode(query, "UTF-8")
        return call("GET", "/mobile/sessions$suffix", token)
    }

    suspend fun createSession(token: String, cwd: String? = null): String {
        val payload = JSONObject()
        if (!cwd.isNullOrBlank()) payload.put("cwd", cwd)
        return call("POST", "/mobile/sessions", token, payload).optString("sessionId")
    }

    suspend fun history(token: String, sessionId: String, maxMessages: Int = 100): JSONObject =
        call("GET", "/mobile/sessions/${pathEnc(sessionId)}/history?maxMessages=$maxMessages", token)

    /**
     * 带图发送。走通用 `/mobile/rpc` 直接调引擎的 `session.prompt`：
     * 引擎的 content 数组本身支持 `{type:'image', mediaType, data(base64), name}`，
     * 而桥接自带的 prompt 路由只会拼纯文本（所以之前想发图只能绕这条路）。
     */
    /**
     * 引擎只收 UTC 或 IANA `Area/Location` 形态的时区名——"GMT"、"GMT+08:00" 这类会被
     * 拒绝（真机多是 Asia/Shanghai 没问题，模拟器/部分设备是 GMT 就会静默发不出去）。
     */
    private fun safeTimeZone(): String {
        val id = java.util.TimeZone.getDefault().id
        return if (id == "UTC" || id.contains("/")) id else "UTC"
    }

    suspend fun promptRich(
        token: String,
        sessionId: String,
        content: JSONArray,
        requestId: String = java.util.UUID.randomUUID().toString(),
    ): JSONObject =
        call(
            "POST", "/mobile/rpc", token,
            JSONObject()
                .put("method", "session.prompt")
                .put(
                    "payload",
                    JSONObject()
                        .put("sessionId", sessionId)
                        .put("mode", "queue")
                        .put("content", content)
                        .put("requestId", requestId)
                        .put("clientTimeZone", safeTimeZone()),
                ),
        )

    suspend fun prompt(
        token: String,
        sessionId: String,
        text: String,
        mode: String = "queue",
        requestId: String = java.util.UUID.randomUUID().toString(),
    ): JSONObject =
        call(
            "POST", "/mobile/sessions/${pathEnc(sessionId)}/prompt", token,
            JSONObject()
                .put("text", text).put("mode", mode)
                .put("requestId", requestId)
                .put("clientTimeZone", safeTimeZone()),
        )

    suspend fun cancel(token: String, sessionId: String): JSONObject =
        call("POST", "/mobile/sessions/${pathEnc(sessionId)}/cancel", token, JSONObject())

    suspend fun selectModel(
        token: String,
        sessionId: String,
        provider: String,
        model: String,
        effort: String? = null,
    ): JSONObject {
        val selection = JSONObject().put("provider", provider).put("model", model)
        if (!effort.isNullOrBlank()) selection.put("reasoningEffort", effort)
        return call("POST", "/mobile/sessions/${pathEnc(sessionId)}/model", token, JSONObject().put("selection", selection))
    }

    suspend fun rename(token: String, sessionId: String, title: String): JSONObject =
        call("POST", "/mobile/sessions/${pathEnc(sessionId)}/rename", token, JSONObject().put("title", title))

    // ------------------------------------------------------------------ 隔空传输
    // 手机 ⇄ 电脑文件互传：记录由桥接持有，双向共用一份列表。

    /** 传输记录（两向共用）。 */
    suspend fun transferList(token: String): JSONObject = call("GET", "/mobile/transfer/list", token)

    /**
     * 手机 → 电脑：原始字节上传。
     * 上传走原始 body（query 带 name/mime）：JSON+base64 会撞上桥接 512KB 的 body 上限，
     * 且 base64 有 33% 膨胀；大文件时给足超时。
     */
    suspend fun transferSend(token: String, name: String, mime: String, bytes: ByteArray): JSONObject =
        withContext(Dispatchers.IO) {
            val root = base.trimEnd('/')
            if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
            val slow = client.newBuilder()
                .writeTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url(root + "/mobile/transfer/send?name=" + enc(name) + "&mime=" + enc(mime))
                .header("Authorization", "Bearer $token")
                .post(bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            slow.newCall(request).execute().use { response -> readEnvelope(response) }
        }

    /** 电脑 → 手机：下载文件字节。 */
    suspend fun transferDownload(token: String, id: String): ByteArray = withContext(Dispatchers.IO) {
        val root = base.trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val slow = client.newBuilder()
            .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(root + "/mobile/transfer/get/" + pathEnc(id))
            .header("Authorization", "Bearer $token")
            .build()
        slow.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw BridgeException("E_TRANSFER", "下载失败（HTTP ${response.code}）")
            response.body?.bytes() ?: throw BridgeException("E_TRANSFER", "下载失败（空响应）")
        }
    }

    /** 删除一条记录（索引 + 实体文件）。 */
    suspend fun transferDelete(token: String, id: String): JSONObject =
        call("POST", "/mobile/transfer/delete/" + pathEnc(id), token, JSONObject())

    /** Write the whole model document; the bridge turns it into engine ops. */
    suspend fun putModels(token: String, body: JSONObject): JSONObject =
        call("PUT", "/mobile/models", token, body)

    /**
     * 让电脑端立刻把模型能力（上下文窗口 / 视觉 / 思考档位）同步补全。
     * model-vision 的同步要逐条路由扫一遍，可能跑几秒到几十秒，
     * 所以这条调用单独放宽读超时，别撞上默认的 30 秒。
     */
    suspend fun syncModelCapabilities(token: String): JSONObject = withContext(Dispatchers.IO) {
        val root = base.trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val slow = client.newBuilder().readTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build()
        val request = Request.Builder()
            .url(root + "/mobile/models/sync")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonType))
            .build()
        slow.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = try {
                if (text.isBlank()) JSONObject() else JSONObject(text)
            } catch (_: Exception) {
                throw BridgeException("E_PROTOCOL", "同步响应无法解析（HTTP ${response.code}）")
            }
            if (response.code == 401) {
                throw BridgeException("E_UNAUTHORIZED", json.optString("message").ifEmpty { "令牌已失效，请重新配对" })
            }
            if (json.optBoolean("ok", true).not()) {
                throw BridgeException(
                    json.optString("code").ifEmpty { "E_UNKNOWN" },
                    json.optString("message").ifEmpty { "同步失败" },
                )
            }
            json
        }
    }

    /** 保存某提供商的网络路由（"" = 自动 / "proxy" / "direct"）；改动需重启电脑端生效。 */
    suspend fun setProviderNetwork(token: String, provider: String, route: String): JSONObject =
        call(
            "POST", "/mobile/network", token,
            JSONObject().apply {
                put("provider", provider)
                put("route", if (route.isBlank()) JSONObject.NULL else route)
            },
        )

    /** 请求电脑端重启引擎，让网络路由生效（约 10 秒后自动重连）。 */
    suspend fun requestEngineRestart(token: String): JSONObject =
        call("POST", "/mobile/network/restart", token, JSONObject())

    /**
     * 从提供商上游拉最新模型清单：桥接替手机 resolve 密钥再请求 {baseURL}/models
     * （密钥只在电脑端，手机自己拉不了）。上游慢时可能几十秒，单独放宽读超时。
     */
    suspend fun pullUpstreamModels(token: String, provider: String): JSONObject = withContext(Dispatchers.IO) {
        val root = base.trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val slow = client.newBuilder().readTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build()
        val request = Request.Builder()
            .url(root + "/mobile/models/pull")
            .header("Authorization", "Bearer $token")
            .post(JSONObject().put("provider", provider).toString().toRequestBody(jsonType))
            .build()
        slow.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = try {
                if (text.isBlank()) JSONObject() else JSONObject(text)
            } catch (_: Exception) {
                throw BridgeException("E_PROTOCOL", "拉取响应无法解析（HTTP ${response.code}）")
            }
            if (response.code == 401) {
                throw BridgeException("E_UNAUTHORIZED", json.optString("message").ifEmpty { "令牌已失效，请重新配对" })
            }
            if (response.code == 404) {
                throw BridgeException("E_UPGRADE", "电脑端版本较旧，暂不支持从上游同步；把电脑端升级到 0.5.26 及以上即可")
            }
            if (json.optBoolean("ok", true).not()) {
                throw BridgeException(
                    json.optString("code").ifEmpty { "E_UNKNOWN" },
                    json.optString("message").ifEmpty { "拉取失败" },
                )
            }
            json
        }
    }

    /** Write-only credential: the value never comes back. */
    suspend fun setCredential(token: String, ref: String, value: String): JSONObject =
        call(
            "POST", "/mobile/credentials", token,
            JSONObject().put("ref", ref).put("value", value),
        )

    suspend fun models(token: String): JSONObject = call("GET", "/mobile/models", token)

    /** 会话工作目录里最近生成的文件。 */
    suspend fun sessionFiles(token: String, sessionId: String): JSONObject =
        call("GET", "/mobile/sessions/${pathEnc(sessionId)}/files", token)

    /** 文件访问票据：WebView 的子资源请求带不了 Authorization 头，用票据 + cookie。 */
    suspend fun fileTicket(token: String, sessionId: String): JSONObject =
        call("POST", "/mobile/sessions/${pathEnc(sessionId)}/fsticket", token, JSONObject())

    /** 文件在桥接上的预览 URL（带票据）。 */
    fun fileUrl(base: String, sessionId: String, path: String, ticket: String): String {
        val encoded = path.split('/').joinToString("/") { pathEnc(it) }
        return base.trimEnd('/') + "/mobile/fs/" + pathEnc(sessionId) + "/" + encoded + "?t=" + enc(ticket)
    }

    /** 下载文件字节（走设备令牌，不依赖票据）。 */
    suspend fun download(token: String, sessionId: String, path: String): ByteArray = withContext(Dispatchers.IO) {
        val root = base.trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val encoded = path.split('/').joinToString("/") { pathEnc(it) }
        val request = Request.Builder()
            .url(root + "/mobile/fs/" + pathEnc(sessionId) + "/" + encoded)
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw BridgeException("E_FILE", "下载失败（HTTP ${response.code}）")
            response.body?.bytes() ?: throw BridgeException("E_FILE", "下载失败（空响应）")
        }
    }

    /** 聊天附件（用户发过的照片）：sha256 内容寻址，从桥接的 /mobile/attachments 取原始字节。 */
    suspend fun attachment(token: String, attachmentId: String): ByteArray = withContext(Dispatchers.IO) {
        val root = base.trimEnd('/')
        if (root.isEmpty()) throw BridgeException("E_NO_SERVER", "还没有设置服务器地址")
        val request = Request.Builder()
            .url(root + "/mobile/attachments/" + pathEnc(attachmentId))
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw BridgeException("E_ATTACHMENT", "附件读取失败（HTTP ${response.code}）")
            response.body?.bytes() ?: throw BridgeException("E_ATTACHMENT", "附件读取失败（空响应）")
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/**
 * 路径段编码。URLEncoder 是表单编码：空格变 "+"，而桌面端用 decodeURIComponent
 * 解码路径段（"+" 原样保留），文件名里的空格就变成 "+"，预览/下载一律 404。
 * 这里把 "+" 还原成 %20；查询参数仍用表单编码（服务端 searchParams 会把 "+" 当空格）。
 */
internal fun pathEnc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

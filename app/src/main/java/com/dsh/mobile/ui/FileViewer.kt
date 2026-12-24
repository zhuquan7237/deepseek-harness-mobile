package com.dsh.mobile.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dsh.mobile.data.DeliveredFile
import com.dsh.mobile.data.SessionFile
import com.dsh.mobile.data.Wire
import com.dsh.mobile.ui.theme.LocalDsh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

/**
 * 电脑端生成的文件，手机上的三个入口：
 *  - [SessionFilesCard] 挂在对话末尾（有文件才会出现）
 *  - [SessionFilesSheet] 列表（预览 / 下载）
 *  - [FileViewerOverlay] 全屏预览器（图片原生查看、网页/矢量图 WebView、文本可读、其余给下载）
 *
 * 流畅度上的三条经验（真机反馈“预览很卡”）：
 *  1. 图片不再走 WebView：原生解码 + 下采样 + LRU 缓存，捏合缩放只走合成层；
 *  2. WebView 每个预览单独生命周期，HTTP 校验缓存保留；离开不会暂停其它 WebView；
 *  3. 预览打开前先取票据（打开会话时预取），点开第一帧就开始加载。
 */

@Composable
fun SessionFilesCard(files: List<SessionFile>, loading: Boolean, onClick: () -> Unit) {
    val palette = LocalDsh.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "生成的文件",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
            )
            Text(
                if (loading) "正在读取…" else "共 ${files.size} 个 · 点开可预览或下载",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )
        }
        Text("查看", style = MaterialTheme.typography.labelLarge, color = palette.accent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionFilesSheet(
    files: List<SessionFile>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onOpen: (SessionFile) -> Unit,
    onDownload: (SessionFile) -> Unit,
) {
    val palette = LocalDsh.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .heightIn(max = 520.dp),
        ) {
            Text("生成的文件", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            Text(
                if (loading) "正在读取…" else "${files.size} 个 · 这个会话生成的文件",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textTertiary,
            )
            Spacer(Modifier.height(8.dp))
            if (files.isEmpty()) {
                Text(
                    if (loading) "正在读取…" else "这个会话还没有生成文件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(files) { file ->
                        FileListRow(
                            file = file,
                            onOpen = { onOpen(file) },
                            onDownload = { onDownload(file) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun FileListRow(file: SessionFile, onOpen: () -> Unit, onDownload: () -> Unit) {
    val palette = LocalDsh.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtChip(file.name)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = fileSubtitle(file)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        CircleButton(Icons.Outlined.Download, "下载", size = 48.dp) { onDownload() }
    }
}

/** 扩展名小方块：颜色按类型区分，比通用图标好认。 */
@Composable
private fun ExtChip(name: String) {
    val palette = LocalDsh.current
    val kind = Wire.fileKind(name)
    val tint = when (kind) {
        "image", "svg", "html" -> palette.accent
        "text" -> palette.textSecondary
        else -> palette.textTertiary
    }
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.surfaceHi),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.substringAfterLast('.', "?").uppercase().take(4).ifEmpty { "?" },
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}

// ----------------------------------------------------------------- 预览缓存与解码

/** 预览用的小缓存：图片按 28MB LRU，文本留最近 8 个。 */
internal val LocalPreviewSession = compositionLocalOf<PreviewSession?> { null }

internal object PreviewCache {
    private val images = object : LruCache<PreviewKey, Bitmap>(28 * 1024) {
        override fun sizeOf(key: PreviewKey, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val texts = object : LruCache<PreviewKey, String>(8) {}

    fun image(key: PreviewKey?): Bitmap? = key?.let { images.get(it) }
    fun putImage(key: PreviewKey?, bitmap: Bitmap) { if (key != null) images.put(key, bitmap) }
    fun text(key: PreviewKey?): String? = key?.let { texts.get(it) }
    fun putText(key: PreviewKey?, text: String) { if (key != null) texts.put(key, text) }
}

/** 大图按屏宽下采样解码（IO 线程），避免动辄几十 MB 的位图把合成拖卡。 */
suspend fun decodePreviewBitmap(bytes: ByteArray, maxDim: Int = 4096): Bitmap? = withContext(Dispatchers.IO) {
    try {
        // ImageDecoder applies EXIF orientation and chooses exact dimensions on API 28+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val target = previewSize(info.size.width, info.size.height, maxDim)
                    ?: throw IllegalArgumentException("无效的图片尺寸")
                decoder.setTargetSize(target.width, target.height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val target = previewSize(bounds.outWidth, bounds.outHeight, maxDim) ?: return@withContext null
            val options = BitmapFactory.Options().apply {
                inSampleSize = previewSample(bounds.outWidth, bounds.outHeight, target)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

/** Animated GIFs are decoded within the same pixel budget and started only on the UI thread. */
fun decodeAnimatedGif(bytes: ByteArray): Drawable? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    return try {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
            val target = previewSize(info.size.width, info.size.height)
                ?: throw IllegalArgumentException("无效的图片尺寸")
            decoder.setTargetSize(target.width, target.height)
        }
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
        drawable
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

// ------------------------------------------------------------------- 全屏预览器

/**
 * 全屏文件预览。图片走原生查看器（双击/捏合缩放、拖动），SVG/HTML 交给 WebView，
 * 文本直接排版（等宽、可滚动），其余类型给下载入口。
 */
@Composable
fun FileViewerOverlay(
    file: SessionFile,
    url: String?,
    text: String?,
    bitmap: Bitmap?,
    gif: Drawable?,
    loading: Boolean,
    onClose: () -> Unit,
    onDownload: () -> Unit,
) {
    val palette = LocalDsh.current
    val kind = Wire.fileKind(file.name)
    // WebView 的真实加载进度（0-100）。用确定值进度条，不用无限动画。
    var webProgress by remember(file.path, url) { mutableIntStateOf(0) }
    var webFailed by remember(file.path, url) { mutableStateOf(false) }
    var wrapText by remember(file.path) { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(Icons.Outlined.Close, "关闭", size = 48.dp) { onClose() }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(fileSubtitle(file), style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                }
                Spacer(Modifier.width(8.dp))
                CircleButton(Icons.Outlined.Download, "下载", size = 48.dp) { onDownload() }
            }
            if (url != null && webProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { webProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .height(2.dp),
                    color = palette.accent,
                    trackColor = palette.surface,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    loading -> Text("正在读取…", style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary)
                    kind == "text" -> {
                        if (text == null) {
                            ViewerHint("读取失败，可以下载后再看", onDownload)
                        } else {
                            Column(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(palette.surface)) {
                                Text(
                                    if (wrapText) "自动换行 · 点击关闭" else "横向滚动 · 点击换行",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .clickable { wrapText = !wrapText }.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                                Column(
                                    Modifier
                                        .fillMaxWidth().weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .then(if (wrapText) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    SelectionContainer {
                                        Text(
                                            text,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            lineHeight = 20.sp,
                                            softWrap = wrapText,
                                            color = palette.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    kind == "image" -> {
                        if (bitmap == null && gif == null) {
                            ViewerHint("图片读取失败，可以下载后再看", onDownload)
                        } else {
                            ImagePreview(bitmap = bitmap, gif = gif, description = file.name, modifier = Modifier.fillMaxSize())
                        }
                    }
                    url != null && !webFailed -> WebPreview(
                        url, kind, Modifier.fillMaxSize(),
                        onProgress = { webProgress = it },
                        onFailure = { webFailed = true; webProgress = 100 },
                    )
                    webFailed || kind == "svg" || kind == "html" -> ViewerHint("预览页面加载失败，可以下载后查看", onDownload)
                    else -> ViewerHint("这个格式没法直接预览，先下载再用其它应用打开", onDownload)
                }
            }
        }
    }
}

@Composable
private fun ViewerHint(message: String, action: () -> Unit) {
    val palette = LocalDsh.current
    Column(
        Modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        Text(
            "下载文件",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accent,
            modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = action)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/**
 * 原生图片查看器：双击缩放 / 捏合缩放 / 拖动。
 * 缩放与位移都写在 [graphicsLayer] 的 lambda 里（只重合成、不重组不重排），
 * 手势期间逐帧都跟得上——这就是“不流畅”最直接的解法。
 */
@Composable
private fun ImagePreview(bitmap: Bitmap?, gif: Drawable?, description: String, modifier: Modifier = Modifier) {
    val palette = LocalDsh.current
    var transform by remember(bitmap, gif) { mutableStateOf(PreviewTransform()) }
    var boxW by remember { mutableIntStateOf(0) }
    var boxH by remember { mutableIntStateOf(0) }
    val imageWidth = (bitmap?.width ?: gif?.intrinsicWidth ?: 0).toFloat()
    val imageHeight = (bitmap?.height ?: gif?.intrinsicHeight ?: 0).toFloat()
    fun fit() = previewFit(boxW.toFloat(), boxH.toFloat(), imageWidth, imageHeight)
    fun change(zoom: Float, panX: Float, panY: Float, cx: Float, cy: Float) {
        transform = previewGesture(transform, zoom, panX, panY, cx, cy, boxW.toFloat(), boxH.toFloat(), fit())
    }
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.previewMat)
            .onSizeChanged {
                boxW = it.width
                boxH = it.height
                transform = previewClamp(transform, boxW.toFloat(), boxH.toFloat(), fit())
            }
            .pointerInput(bitmap, gif) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    change(zoom, pan.x, pan.y, centroid.x, centroid.y)
                }
            }
            .pointerInput(bitmap, gif) {
                detectTapGestures(onDoubleTap = { at ->
                    if (transform.scale > 1.05f) transform = PreviewTransform()
                    else change(2.5f, 0f, 0f, at.x, at.y)
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        val layer = Modifier.fillMaxSize().graphicsLayer {
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.x
            translationY = transform.y
        }
        when {
            gif != null -> {
                AndroidView(
                    modifier = layer,
                    factory = { context ->
                        ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                    },
                    update = { view ->
                        view.contentDescription = description
                        if (view.drawable !== gif) view.setImageDrawable(gif)
                        if (gif is AnimatedImageDrawable) gif.start()
                    },
                )
                DisposableEffect(gif) {
                    onDispose { if (gif is AnimatedImageDrawable) gif.stop() }
                }
            }
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = description,
                modifier = layer,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
            )
        }
        Text(
            if (transform.scale > 1.02f) "双击恢复" else "双指缩放 · 双击放大",
            color = palette.textSecondary,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                .clip(RoundedCornerShape(999.dp)).background(palette.surface.copy(alpha = 0.88f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * A preview owns its WebView; HTTP validation cache still works across instances.
 * WebView.pauseTimers() is process-wide, so the old singleton could freeze KaTeX
 * rendering or other previews after closing one file, and retain an old Activity.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPreview(
    url: String,
    kind: String,
    modifier: Modifier = Modifier,
    onProgress: (Int) -> Unit,
    onFailure: () -> Unit,
) {
    val progress = rememberUpdatedState(onProgress)
    val failed = rememberUpdatedState(onFailure)
    key(url, kind) {
        AndroidView(
            modifier = modifier.clip(RoundedCornerShape(16.dp)),
            factory = { context ->
                WebView(context).apply {
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    // Interactive SVG and HTML still support their own animations.
                    settings.javaScriptEnabled = kind == "html" || kind == "svg"
                    setBackgroundColor(AndroidColor.parseColor("#101114"))
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            progress.value(100)
                        }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) failed.value()
                        }
                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                            if (request.isForMainFrame) failed.value()
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress.value(newProgress)
                        }
                    }
                    // Preserve the existing bridge ticket-cookie mechanism; no
                    // new identity or permission is introduced by rendering.
                    CookieManager.getInstance().setAcceptCookie(true)
                    val ticket = url.substringAfter("?t=", "")
                    if (ticket.isNotEmpty()) {
                        CookieManager.getInstance().setCookie(url.substringBefore("?t="), "dsht=$ticket")
                    }
                    if (kind == "html" || url.startsWith("data:")) loadUrl(url)
                    else loadDataWithBaseURL(url, filePage(url), "text/html", "utf-8", null)
                }
            },
            onReset = null,
            onRelease = { web ->
                web.stopLoading()
                web.onPause()
                // The client may be composed elsewhere; never pause process-wide timers.
                web.webChromeClient = null
                web.webViewClient = WebViewClient()
                web.destroy()
            },
            update = { },
        )
    }
}

/**
 * 图片包一层深色页并两轴居中（ghost 行内技法：不用 flex/table/vh——见 artifactPage 的雷区注释）。
 */
private fun filePage(url: String): String =
    """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>html,body{margin:0;padding:0;background:#101114;}
.center{position:fixed;top:0;left:0;right:0;bottom:0;text-align:center;white-space:nowrap;}
.center::before{content:"";display:inline-block;height:100%;width:0;vertical-align:middle;}
#dsh-preview-center>img{display:inline-block;vertical-align:middle;max-width:92vw;max-height:92%;width:auto;height:auto;}</style></head>
<body><div class="center" id="dsh-preview-center"><img src="$url"></div></body></html>"""

/**
 * 把一段完整 HTML 打成 data: URL —— 聊天里的图形/网页预览与内联 SVG 文件预览都走它。
 * 比 loadDataWithBaseURL 稳：不依赖 base URL/子资源请求，整页一次性交给 WebView。
 */
fun dataUrlPage(html: String): String {
    val b64 = android.util.Base64.encodeToString(html.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    return "data:text/html;charset=utf-8;base64,$b64"
}

/**
 * SVG 文件预览页：把 svg 直接内联进深色页（不再用 <img src=远端>）。
 * CSS 与 artifactPage 同理（ghost 行内居中；不用 flex/table/vh——WebView 的 vh 会算成 0）。
 * 0.4.7：包装规则加 !important——SVG 自带的 `svg{…}` 样式（如 display:block）会劫持
 * 这两行，把内联的 svg 塌成不可见（coastal-cycling.svg 实案）；必须夺回 display/vertical-align。
 */
fun inlineSvgPage(svg: String, background: String = "#101114"): String =
    """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>html,body{margin:0;padding:0;background:$background;}
.center{position:fixed;top:0;left:0;right:0;bottom:0;text-align:center;white-space:nowrap;}
.center::before{content:"";display:inline-block;height:100%;width:0;vertical-align:middle;}
#dsh-preview-center>svg{display:inline-block !important;vertical-align:middle !important;max-width:92vw !important;max-height:92% !important;width:auto !important;height:auto !important;}</style></head>
<body><div class="center" id="dsh-preview-center">$svg</div></body></html>"""

/** 列表行与预览顶栏共用的副标题：有尺寸给「尺寸 · 时间」，没有就给类型名——别摆「0 B」。 */
private fun fileSubtitle(file: SessionFile): String = when {
    file.size > 0 && file.mtime > 0 -> "${Wire.formatSize(file.size)} · ${Wire.timeText(file.mtime)}"
    file.size > 0 -> Wire.formatSize(file.size)
    else -> when (Wire.fileKind(file.name)) {
        "svg" -> "SVG 图形"
        "html" -> "网页"
        "image" -> "图片"
        "text" -> "文本"
        else -> "交付文件"
    }
}

// --------------------------------------------------------------- 图片生成卡片

/**
 * 交付物卡片（0.4.6）：电脑把文件「摆到台面」（deliverables/presented）时，
 * 聊天里出现这张卡——点开直接预览（SVG/图片/文本走文件预览通道，越界如实提示）。
 */
@Composable
fun DeliveredCard(file: DeliveredFile) {
    val palette = LocalDsh.current
    val linkHandler = LocalDshLinkHandler.current
    val kind = Wire.fileKind(file.name)
    val icon = when (kind) {
        "svg", "image" -> Icons.Outlined.Image
        "html" -> Icons.Outlined.Language
        else -> Icons.Outlined.Description
    }
    val kindLabel = when (kind) {
        "svg" -> "SVG 图形"
        "html" -> "网页"
        "image" -> "图片"
        "text" -> "文本"
        else -> "文件"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .clickable { linkHandler?.invoke(file.path) }
            .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                file.description.ifBlank { kindLabel } + " · 点开预览",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.surfaceHi)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("预览", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
            Icon(Icons.Outlined.OpenInFull, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(13.dp))
        }
    }
}

/**
 * 聊天里的「图片生成」卡片（引擎把产物存到电脑的 dsh-home/generated，
 * 桥接通过 @generated/ 前缀提供）：缩略图用原生解码（和全屏预览共用缓存键，
 * 点开零等待），取不到就如实提示、点一下重试 —— 不做假占位。
 */
@Composable
fun GeneratedImageBubble(
    name: String,
    fetch: suspend (String) -> ByteArray?,
    onOpen: (String, Long) -> Unit,
) {
    val palette = LocalDsh.current
    val session = LocalPreviewSession.current
    val key = previewKey(session, "@generated/$name", 0L, 0L)
    var bitmap by remember(session, name) { mutableStateOf(PreviewCache.image(key)) }
    var bytesSize by remember(session, name) { mutableLongStateOf(0L) }
    var failed by remember(session, name) { mutableStateOf(false) }
    var attempt by remember(session, name) { mutableIntStateOf(0) }
    LaunchedEffect(session, name, attempt) {
        if (bitmap != null) return@LaunchedEffect
        failed = false
        val bytes = fetch(name)
        if (bytes == null) {
            failed = true
            return@LaunchedEffect
        }
        bytesSize = bytes.size.toLong()
        val decoded = withContext(Dispatchers.Default) { decodePreviewBitmap(bytes) }
        if (decoded == null) {
            failed = true
        } else {
            PreviewCache.putImage(key, decoded)
            bitmap = decoded
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .clickable(enabled = bitmap != null || failed) {
                    val ready = bitmap
                    if (ready != null) onOpen(name, bytesSize) else attempt += 1
                }
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val ready = bitmap
            when {
                ready != null -> Image(
                    bitmap = ready.asImageBitmap(),
                    contentDescription = "生成的图片",
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit,
                )
                failed -> Text(
                    "图片暂时读不到，点一下重试",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
                else -> Text(
                    "正在读取图片…",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
        }
        Text(
            "$name · 点开可预览 / 保存",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )
    }
}

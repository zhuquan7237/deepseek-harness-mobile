package com.dsh.mobile.ui

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Pure preview sizing/gesture math, so memory and layout regressions are deterministic in JVM tests. */
internal data class PreviewSize(val width: Int, val height: Int)
internal data class PreviewFit(val width: Float, val height: Float)
internal data class PreviewTransform(val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f)

private const val MAX_PREVIEW_PIXELS = 6_000_000L

/** Keep useful detail for tall screenshots, without ever asking for a huge decoded bitmap. */
internal fun previewSize(width: Int, height: Int, maxDim: Int = 4096): PreviewSize? {
    if (width <= 0 || height <= 0 || maxDim <= 0) return null
    val ratio = min(
        1.0, min(
            maxDim.toDouble() / max(width, height),
            sqrt(MAX_PREVIEW_PIXELS.toDouble() / (width.toLong() * height)),
        ),
    )
    return PreviewSize((width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1))
}

/** Older BitmapFactory uses powers of two. Bound allocation before the bitmap is created. */
internal fun previewSample(width: Int, height: Int, target: PreviewSize): Int {
    if (width <= 0 || height <= 0 || target.width <= 0 || target.height <= 0) return 1
    var sample = 1
    // Keep at least target resolution where possible; then cap the intermediate allocation.
    while (width / (sample * 2L) >= target.width && height / (sample * 2L) >= target.height) sample *= 2
    val edgeLimit = max(target.width, target.height)
    while (
        ceil(width.toDouble() / sample) * ceil(height.toDouble() / sample) > MAX_PREVIEW_PIXELS ||
        ceil(max(width, height).toDouble() / sample) > edgeLimit
    ) sample *= 2
    return sample
}

internal fun previewFit(boxWidth: Float, boxHeight: Float, imageWidth: Float, imageHeight: Float): PreviewFit {
    if (boxWidth <= 0 || boxHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) return PreviewFit(0f, 0f)
    val fit = min(boxWidth / imageWidth, boxHeight / imageHeight)
    return PreviewFit(imageWidth * fit, imageHeight * fit)
}

/** Clamp panning to the actual fitted image, not the letterboxed container. */
internal fun previewClamp(
    transform: PreviewTransform, boxWidth: Float, boxHeight: Float, fit: PreviewFit,
): PreviewTransform {
    val scale = transform.scale.coerceIn(1f, 6f)
    if (scale <= 1.02f) return PreviewTransform()
    val maxX = max(0f, (fit.width * scale - boxWidth) / 2f)
    val maxY = max(0f, (fit.height * scale - boxHeight) / 2f)
    return PreviewTransform(scale, transform.x.coerceIn(-maxX, maxX), transform.y.coerceIn(-maxY, maxY))
}

/** Keep the pixel beneath the pinch/double-tap centroid stable while zooming. */
internal fun previewGesture(
    previous: PreviewTransform, zoom: Float, panX: Float, panY: Float,
    cx: Float, cy: Float, boxWidth: Float, boxHeight: Float, fit: PreviewFit,
): PreviewTransform {
    if (!zoom.isFinite() || zoom <= 0 || boxWidth <= 0 || boxHeight <= 0) return previous
    val next = (previous.scale * zoom).coerceIn(1f, 6f)
    if (next <= 1.02f) return PreviewTransform()
    val ratio = next / previous.scale
    return previewClamp(
        PreviewTransform(
            next,
            previous.x * ratio + (cx - boxWidth / 2f) * (1f - ratio) + panX,
            previous.y * ratio + (cy - boxHeight / 2f) * (1f - ratio) + panY,
        ), boxWidth, boxHeight, fit,
    )
}

/** Relative paths and timestamps can collide across two computers or sessions. */
internal data class PreviewSession(val base: String, val deviceId: String, val sessionId: String)
internal data class PreviewKey(val session: PreviewSession, val path: String, val mtime: Long, val size: Long)

internal fun previewKey(session: PreviewSession?, path: String, mtime: Long, size: Long): PreviewKey? {
    if (session == null || session.base.isBlank() || session.deviceId.isBlank() || session.sessionId.isBlank()) return null
    // Generated file names are immutable identifiers; linked files without metadata must be re-read.
    return if (path.startsWith("@generated/")) PreviewKey(session, path, 0, 0)
    else if (mtime > 0) PreviewKey(session, path, mtime, size)
    else null
}


/** Bound Compose text layout and keep truncation honest (characters, not kilobytes). */
internal fun boundedPreviewText(text: String, limit: Int = 160_000): String {
    if (text.length <= limit) return text
    var end = limit.coerceAtLeast(0)
    if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
    return text.substring(0, end) + "\n\n……（仅显示前 ${end} 个字符，完整内容请下载查看）"
}

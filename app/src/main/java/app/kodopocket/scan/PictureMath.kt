package app.kodopocket.scan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.kodopocket.domain.Code
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A code seen by the camera or found in a picture, with its corners in that frame's pixels. */
class FoundCode(val code: Code, val corners: List<Offset>) {
    val bounds = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
}

/** How big a picture is read for codes and how big it is kept (SPEC §7.2, §7.5). */
object PictureSize {
    /** Phone photos are read whole; a long screenshot keeps its width, so small codes stay readable. */
    const val READ_MAX_SIDE = 8192
    const val READ_MAX_PIXELS = 12_000_000L

    /**
     * ML Kit misses codes in big camera photos that it reads once they are this small: a 4000 px
     * photo of a card gave nothing whole or at 2000 px, and its code at 1280 px (Xiaomi, Android
     * 16). A big picture is read again at this size when nothing was found in it.
     */
    const val READ_AGAIN_SIDE = 1280

    /** A picture kept on a card: JPEG, the longer side at most 2000 px, quality 85. */
    const val KEEP_MAX_SIDE = 2000
    const val KEEP_QUALITY = 85

    /** The factor, at most 1, that brings a picture within [maxSide] and [maxPixels]. */
    fun scale(width: Int, height: Int, maxSide: Int, maxPixels: Long = Long.MAX_VALUE): Double {
        require(width > 0 && height > 0)
        val bySide = maxSide.toDouble() / max(width, height)
        val byPixels = sqrt(maxPixels.toDouble() / (width.toLong() * height))
        return minOf(1.0, bySide, byPixels)
    }

    /** Width and height after [scale], never 0. */
    fun fit(width: Int, height: Int, maxSide: Int, maxPixels: Long = Long.MAX_VALUE): Pair<Int, Int> {
        val factor = scale(width, height, maxSide, maxPixels)
        if (factor == 1.0) return width to height
        // Rounded down, so the limits hold; the tiny bit added keeps 899.9999… from becoming 899.
        return max(1, (width * factor + 1e-6).toInt()) to max(1, (height * factor + 1e-6).toInt())
    }

    /**
     * The smallest power-of-two sample size that brings a picture within the limits, for decoders
     * that only shrink by halves (Android 8 and 8.1).
     */
    fun sampleSize(width: Int, height: Int, maxSide: Int, maxPixels: Long = Long.MAX_VALUE): Int {
        var size = 1
        while (true) {
            val w = (width + size - 1) / size
            val h = (height + size - 1) / size
            if (max(w, h) <= maxSide && w.toLong() * h <= maxPixels) return size
            size *= 2
        }
    }
}

/** A part of a picture, in its pixels. */
data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** The box in whole pixels, inside a picture of [pictureWidth] × [pictureHeight]. */
    fun pixels(pictureWidth: Int, pictureHeight: Int): IntArray {
        val l = left.roundToInt().coerceIn(0, pictureWidth - 1)
        val t = top.roundToInt().coerceIn(0, pictureHeight - 1)
        val r = right.roundToInt().coerceIn(l + 1, pictureWidth)
        val b = bottom.roundToInt().coerceIn(t + 1, pictureHeight)
        return intArrayOf(l, t, r - l, b - t)
    }

    companion object {
        fun whole(width: Int, height: Int) = CropBox(0f, 0f, width.toFloat(), height.toFloat())
    }
}

enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

/** Moving the crop box and its corners with a finger. All sizes are in picture pixels. */
object Crop {

    /** The corner within [reach] of the touch, the nearest one first; inside the box, the whole box. */
    fun handleAt(box: CropBox, x: Float, y: Float, reach: Float): CropHandle? {
        val corners = listOf(
            CropHandle.TOP_LEFT to Offset(box.left, box.top),
            CropHandle.TOP_RIGHT to Offset(box.right, box.top),
            CropHandle.BOTTOM_LEFT to Offset(box.left, box.bottom),
            CropHandle.BOTTOM_RIGHT to Offset(box.right, box.bottom),
        )
        val nearest = corners.minBy { (_, corner) -> (corner - Offset(x, y)).getDistance() }
        if ((nearest.second - Offset(x, y)).getDistance() <= reach) return nearest.first
        val inside = x in box.left..box.right && y in box.top..box.bottom
        return if (inside) CropHandle.MOVE else null
    }

    /**
     * The box after a drag of ([dx], [dy]) from [start] on [handle]. Measured from where the drag
     * started, so the corner stays under the finger after it hits an edge and comes back. The box
     * stays inside the picture and at least [minSize] wide and high.
     */
    fun drag(
        start: CropBox,
        handle: CropHandle,
        dx: Float,
        dy: Float,
        pictureWidth: Int,
        pictureHeight: Int,
        minSize: Float,
    ): CropBox {
        val width = pictureWidth.toFloat()
        val height = pictureHeight.toFloat()
        val minW = minOf(minSize, width)
        val minH = minOf(minSize, height)
        return when (handle) {
            CropHandle.MOVE -> {
                val x = dx.coerceIn(-start.left, width - start.right)
                val y = dy.coerceIn(-start.top, height - start.bottom)
                CropBox(start.left + x, start.top + y, start.right + x, start.bottom + y)
            }
            CropHandle.TOP_LEFT -> start.copy(
                left = (start.left + dx).coerceIn(0f, start.right - minW),
                top = (start.top + dy).coerceIn(0f, start.bottom - minH),
            )
            CropHandle.TOP_RIGHT -> start.copy(
                right = (start.right + dx).coerceIn(start.left + minW, width),
                top = (start.top + dy).coerceIn(0f, start.bottom - minH),
            )
            CropHandle.BOTTOM_LEFT -> start.copy(
                left = (start.left + dx).coerceIn(0f, start.right - minW),
                bottom = (start.bottom + dy).coerceIn(start.top + minH, height),
            )
            CropHandle.BOTTOM_RIGHT -> start.copy(
                right = (start.right + dx).coerceIn(start.left + minW, width),
                bottom = (start.bottom + dy).coerceIn(start.top + minH, height),
            )
        }
    }

    /** Whether [box] is the whole picture, give or take a pixel: then nothing needs cutting. */
    fun isWhole(box: CropBox, pictureWidth: Int, pictureHeight: Int): Boolean =
        box.left < 1f && box.top < 1f && abs(box.right - pictureWidth) < 1f && abs(box.bottom - pictureHeight) < 1f
}

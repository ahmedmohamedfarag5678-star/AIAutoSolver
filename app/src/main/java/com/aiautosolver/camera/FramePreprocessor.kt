package com.aiautosolver.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

/**
 * In-memory image preprocessing for captured CameraX frames.
 * Converts YUV_420_888 to a properly oriented, resized JPEG ByteArray
 * without writing any image permanently to disk.
 */
object FramePreprocessor {

    private const val MAX_LONG_EDGE_PX = 1080
    private const val JPEG_QUALITY = 78

    fun copyYPlane(image: ImageProxy): ByteArray {
        val yPlane = image.planes[0]
        val buffer = yPlane.buffer
        buffer.rewind()
        val data = ByteArray(buffer.remaining())
        buffer.get(data)
        return data
    }

    fun imageProxyToJpegBytes(
        image: ImageProxy,
        maxLongEdge: Int = MAX_LONG_EDGE_PX,
        jpegQuality: Int = JPEG_QUALITY
    ): ByteArray {
        val nv21 = yuv420888ToNv21(image)
        val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val rawJpegOut = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 92, rawJpegOut)
        val rawBytes = rawJpegOut.toByteArray()

        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            ?: throw IllegalStateException("Failed to decode camera frame bitmap")

        val rotation = image.imageInfo.rotationDegrees
        val transformed = rotateAndScale(decoded, rotation, maxLongEdge)
        if (transformed !== decoded) {
            decoded.recycle()
        }

        val enhanced = enhanceForReadability(transformed)
        if (enhanced !== transformed) {
            transformed.recycle()
        }

        val finalOut = ByteArrayOutputStream()
        enhanced.compress(Bitmap.CompressFormat.JPEG, jpegQuality, finalOut)
        enhanced.recycle()
        return finalOut.toByteArray()
    }

    /**
     * Lightweight on-device enhancement for weak phone cameras:
     * 1) Auto-contrast stretch using sampled luminance percentiles (fixes dim/washed-out shots).
     * 2) Mild 3x3 sharpening kernel (makes blurry Arabic dots, diacritics, and digits crisper).
     */
    private fun enhanceForReadability(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8) return src

        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Build sampled luminance histogram to find 2nd and 98th percentile bounds
        val hist = IntArray(256)
        val step = 4
        var total = 0
        for (y in 0 until h step step) {
            val row = y * w
            for (x in 0 until w step step) {
                val c = pixels[row + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) ushr 8
                hist[luma]++
                total++
            }
        }

        var low = 0
        var acc = 0
        val lowTarget = (total * 0.02f).toInt()
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= lowTarget) {
                low = i
                break
            }
        }

        var high = 255
        acc = 0
        val highTarget = (total * 0.02f).toInt()
        for (i in 255 downTo 0) {
            acc += hist[i]
            if (acc >= highTarget) {
                high = i
                break
            }
        }

        val range = (high - low).coerceAtLeast(1)
        val needsStretch = low > 18 || high < 238
        val stretched = if (needsStretch) {
            val out = IntArray(pixels.size)
            val lut = IntArray(256) { v ->
                (((v - low) * 255f) / range).toInt().coerceIn(0, 255)
            }
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = c and 0xFF000000.toInt()
                val r = lut[(c ushr 16) and 0xFF]
                val g = lut[(c ushr 8) and 0xFF]
                val b = lut[c and 0xFF]
                out[i] = a or (r shl 16) or (g shl 8) or b
            }
            out
        } else {
            pixels
        }

        // Apply gentle 3x3 unsharp kernel to sharpen blurry text strokes
        val sharpened = IntArray(stretched.size)
        System.arraycopy(stretched, 0, sharpened, 0, stretched.size)
        for (y in 1 until h - 1) {
            val row = y * w
            val up = (y - 1) * w
            val down = (y + 1) * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = stretched[idx]
                val l = stretched[idx - 1]
                val rPx = stretched[idx + 1]
                val u = stretched[up + x]
                val d = stretched[down + x]

                val rc = (c ushr 16) and 0xFF
                val gc = (c ushr 8) and 0xFF
                val bc = c and 0xFF

                val rn = ((l ushr 16) and 0xFF) + ((rPx ushr 16) and 0xFF) +
                    ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)
                val gn = ((l ushr 8) and 0xFF) + ((rPx ushr 8) and 0xFF) +
                    ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)
                val bn = (l and 0xFF) + (rPx and 0xFF) + (u and 0xFF) + (d and 0xFF)

                // Mild unsharp blend: original + 0.35 * (4*center - neighbors)
                val rf = (rc + (4 * rc - rn) * 0.22f).toInt().coerceIn(0, 255)
                val gf = (gc + (4 * gc - gn) * 0.22f).toInt().coerceIn(0, 255)
                val bf = (bc + (4 * bc - bn) * 0.22f).toInt().coerceIn(0, 255)

                sharpened[idx] = (c and 0xFF000000.toInt()) or (rf shl 16) or (gf shl 8) or bf
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(sharpened, 0, w, 0, 0, w, h)
        return outBitmap
    }

    private fun rotateAndScale(src: Bitmap, rotationDegrees: Int, maxLongEdge: Int): Bitmap {
        val rotatedW = if (rotationDegrees % 180 == 0) src.width else src.height
        val rotatedH = if (rotationDegrees % 180 == 0) src.height else src.width
        val longEdge = maxOf(rotatedW, rotatedH)
        val scale = if (longEdge > maxLongEdge) {
            maxLongEdge.toFloat() / longEdge.toFloat()
        } else {
            1f
        }

        if (rotationDegrees == 0 && scale >= 0.999f) {
            return src
        }

        val matrix = Matrix().apply {
            if (rotationDegrees != 0) {
                postRotate(rotationDegrees.toFloat())
            }
            if (scale < 0.999f) {
                postScale(scale, scale)
            }
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    /**
     * Stride-safe conversion from YUV_420_888 ImageProxy to NV21 byte array.
     */
    private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = ySize / 2
        val nv21 = ByteArray(ySize + uvSize)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer.apply { rewind() }
        val uBuffer = uPlane.buffer.apply { rewind() }
        val vBuffer = vPlane.buffer.apply { rewind() }

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        var outPos = 0
        if (yPixelStride == 1 && yRowStride == width) {
            yBuffer.get(nv21, 0, ySize)
            outPos = ySize
        } else {
            for (row in 0 until height) {
                val rowStart = row * yRowStride
                for (col in 0 until width) {
                    nv21[outPos++] = yBuffer.get(rowStart + col * yPixelStride)
                }
            }
        }

        val uvHeight = height / 2
        val uvWidth = width / 2
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride

        for (row in 0 until uvHeight) {
            for (col in 0 until uvWidth) {
                val vIdx = row * vRowStride + col * vPixelStride
                val uIdx = row * uRowStride + col * uPixelStride
                nv21[outPos++] = vBuffer.get(vIdx)
                nv21[outPos++] = uBuffer.get(uIdx)
            }
        }
        return nv21
    }
}

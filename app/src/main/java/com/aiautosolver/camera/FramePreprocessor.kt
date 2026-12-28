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

    private const val MAX_LONG_EDGE_PX = 1280
    private const val JPEG_QUALITY = 82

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

        val finalOut = ByteArrayOutputStream()
        transformed.compress(Bitmap.CompressFormat.JPEG, jpegQuality, finalOut)
        transformed.recycle()
        return finalOut.toByteArray()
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

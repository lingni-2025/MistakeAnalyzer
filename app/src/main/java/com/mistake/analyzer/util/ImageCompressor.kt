package com.mistake.analyzer.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 把错题照片压成适合上传的尺寸。
 *
 * 视觉模型在推理前会把图片缩放到大致 1300×1300 再换算 token，
 * 所以超过这个量级的像素既不会提升识别率，也只会白白占用带宽。
 */
object ImageCompressor {

    /** 编码结果：base64 数据、MIME 类型与压缩后的字节数。 */
    data class Encoded(val base64: String, val mimeType: String, val byteCount: Int)

    fun encode(file: File, maxDimension: Int = 1280, quality: Int = 80): Encoded? {
        if (!file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null

            var working = scaleToFit(decoded, maxDimension)
            val needsFlatten = working.hasAlpha()
            if (needsFlatten) {
                working = flattenOntoWhite(working)
            }

            val buffer = ByteArrayOutputStream()
            val compressed = working.compress(Bitmap.CompressFormat.JPEG, quality, buffer)

            if (working !== decoded) working.recycle()
            decoded.recycle()

            val bytes = buffer.toByteArray()
            // 压缩失败或产出空数据时必须返回 null：
            // 否则会拼出 "data:image/jpeg;base64," 这种空 data URL，被服务端以 400 拒绝。
            if (!compressed || bytes.isEmpty()) return null

            Encoded(
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                mimeType = "image/jpeg",
                byteCount = bytes.size
            )
        }.getOrNull()
    }

    private fun sampleSizeFor(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= maxDimension) {
            longest /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleToFit(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / longest
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    /** JPEG 不支持透明通道，先铺一层白底，避免透明区域变成黑色。 */
    private fun flattenOntoWhite(bitmap: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        if (output !== bitmap) bitmap.recycle()
        return output
    }
}

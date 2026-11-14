package com.mistake.analyzer.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 错题图片的本地存储。
 *
 * 拍照与相册选中的图片都会被复制到应用私有目录，
 * 这样既不需要申请存储权限，也不会因为系统回收 URI 授权而失效。
 */
object ImageStore {

    private const val DIR_NAME = "images"
    private val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")

    fun imagesDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun newImageFile(context: Context): File =
        File(imagesDir(context), "IMG_${LocalDateTime.now().format(timestamp)}.jpg")

    /** 把私有目录中的文件包装成可以交给相机应用的 content URI。 */
    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** 复制相册选中的图片到私有目录，返回新路径；失败返回 null。 */
    fun importFromUri(context: Context, uri: Uri): String? {
        return try {
            val target = newImageFile(context)
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                target.outputStream().use { sink -> source.copyTo(sink) }
            }
            if (target.length() > 0L) target.absolutePath else null
        } catch (t: Throwable) {
            null
        }
    }

    fun delete(path: String) {
        runCatching {
            val file = File(path)
            if (file.isFile) file.delete()
        }
    }

    fun deleteAll(paths: List<String>) = paths.forEach(::delete)

    /** 只读取像素尺寸，不解码像素——用于算裁剪框，代价极低。 */
    fun readBounds(path: String): Pair<Int, Int>? {
        return runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth to options.outHeight
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * 按显示需要解码，必要时按 2 的幂降采样。
     *
     * 直接 decodeFile 一张 4000×3000 的照片要分配约 48MB，
     * 而它往往只是显示在一个缩略图或一屏预览里。
     */
    fun decodeForDisplay(path: String, maxDimension: Int = 1600): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            var longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / 2 >= maxDimension) {
                longest /= 2
                sample *= 2
            }

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, options)
        }.getOrNull()
    }

    /** 把位图写成新的图片文件，返回路径；写入失败或产出空文件时返回 null。 */
    fun saveBitmap(context: Context, bitmap: Bitmap, quality: Int = 92): String? {
        return runCatching {
            val target = newImageFile(context)
            target.outputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) return null
            }
            if (target.length() > 0L) {
                target.absolutePath
            } else {
                target.delete()
                null
            }
        }.getOrNull()
    }

    /**
     * 把位图按顺时针旋转 [degrees] 度，返回新位图。
     *
     * 手机拍试卷时经常把卷子拍横了，而本地 OCR 的行框会跟着变竖长条，
     * 后续「按行框遮文字再找插图」就会失准。旋转回正之后整条链路才成立。
     */
    fun rotate(source: Bitmap, degrees: Int): Bitmap? {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return null
        return runCatching {
            val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }.getOrNull()
    }

    /**
     * 把一个已保存的图片文件旋转后另存为新文件，返回新路径。
     *
     * 抽出的插图偶尔会上下颠倒：横躺的页面转正时，0° 与 180° 两个方向
     * 都能让行框变横，机器分不出来，这一步是留给用户手动纠正的。
     */
    fun rotateFile(context: Context, path: String, degrees: Int = 90): String? {
        return runCatching {
            val source = BitmapFactory.decodeFile(path) ?: return null
            val rotated = rotate(source, degrees)
            if (rotated == null) {
                source.recycle()
                return null
            }
            val saved = saveBitmap(context, rotated)
            rotated.recycle()
            source.recycle()
            saved
        }.getOrNull()
    }

    /**
     * 按原图坐标裁剪并另存为新文件。
     *
     * 这里必须完整解码原图：裁剪要的是原始像素，若先用 inSampleSize 缩小，
     * 裁剪坐标就得跟着重新换算，反而更容易错。调用方应放在 IO 线程。
     *
     * @param rotationDegrees 若识别时把页面旋正过，这里要用同一个角度，
     *        否则裁出来的插图会是歪的、甚至偏出画面。
     */
    fun cropToFile(
        context: Context,
        path: String,
        rect: ImageCropper.CropRect,
        rotationDegrees: Int = 0
    ): String? {
        return runCatching {
            val source = BitmapFactory.decodeFile(path) ?: return null
            val oriented = rotate(source, rotationDegrees) ?: source

            val safe = ImageCropper.sanitize(rect, oriented.width, oriented.height)
            if (safe == null) {
                if (oriented !== source) oriented.recycle()
                source.recycle()
                return null
            }

            val cropped = Bitmap.createBitmap(oriented, safe.left, safe.top, safe.width, safe.height)
            val saved = saveBitmap(context, cropped)

            if (cropped !== oriented) cropped.recycle()
            if (oriented !== source) oriented.recycle()
            source.recycle()
            saved
        }.getOrNull()
    }
}

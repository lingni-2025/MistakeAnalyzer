package com.mistake.analyzer.util

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 完整的 PaddleOCR v4 离线流水线：**检测 + 识别**。
 *
 * 为什么必须连检测一起换：只把识别模型换成 Paddle、却用 ML Kit 的紧贴行框去喂它，
 * 实测反而更差（裁剪太紧、没有倾斜矫正）。PP-OCR 的准确率依赖它自己的
 * 「检测概率图 → 二值化 → 连通域 → unclip 外扩 → 按框裁剪」这一整套。
 *
 * 全部在设备上完成，不联网、不上传任何数据。
 *
 * 输入规格（沿用 Paddle 官方配置）：
 * - 检测：长边缩到 960、宽高补齐到 32 的倍数；RGB，ImageNet 均值方差归一化；
 *   输出 [1,1,H,W] 概率图，阈值 0.3。
 * - 识别：高度 48、宽度按比例；`(x/255 - 0.5)/0.5` 归一化；输出 [1,T,C]，CTC 解码。
 */
object PaddleOcrEngine {

    private const val TAG = "PaddleOcr"

    private const val DET_ASSET = "ocr/ch_PP-OCRv4_det_infer.onnx"
    private const val REC_ASSET = "ocr/ch_PP-OCRv4_rec_infer.onnx"
    private const val DICT_ASSET = "ocr/ppocr_keys_v1.txt"

    /** 检测阶段的长边上限。1280 比官方默认 960 更能保住小字号，代价是慢一些。 */
    private const val DET_LIMIT_SIDE = 1280

    /** 概率图二值化阈值。偏低一点能保住细小字号的行，噪声由后面的框内均值过滤兜住。 */
    private const val DET_BINARY_THRESHOLD = 0.20f

    /**
     * 框内平均概率低于该值的框丢掉。
     *
     * 实测 0.35：32 个框里 31 个能认出字；提到 0.42 后只剩 8 个能认字
     * （识别大量返回空，反而回退到 ML Kit 的错字）。所以这里保持 0.35。
     */
    private const val DET_BOX_THRESHOLD = 0.35f

    /** unclip 外扩比例：DB 的框比真实文字略小，需要按面积/周长外扩。 */
    private const val UNCLIP_RATIO = 1.6f

    /** 识别阶段固定高度。 */
    private const val REC_HEIGHT = 48

    /** 识别宽度上限。 */
    private const val REC_MAX_WIDTH = 480

    data class TextBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        /** 检测阶段的框内平均概率，可当作该行的可信度。 */
        val score: Float
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val centerY: Int get() = (top + bottom) / 2
        val centerX: Int get() = (left + right) / 2
    }

    private var env: OrtEnvironment? = null
    private var detSession: OrtSession? = null
    private var recSession: OrtSession? = null
    private var detInput: String = ""
    private var recInput: String = ""
    private var detFixedSide: Int = 0
    private var recFixedWidth: Int = 0
    private var dict: List<String> = emptyList()
    private var loadFailed = false

    /** 引擎是否可用。模型缺失或加载失败时调用方应回退到 ML Kit。 */
    @Synchronized
    fun isReady(context: Context): Boolean {
        if (detSession != null && recSession != null) return true
        if (loadFailed) return false
        return runCatching {
            val environment = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            val det = environment.createSession(
                context.assets.open(DET_ASSET).use { it.readBytes() }, options
            )
            val rec = environment.createSession(
                context.assets.open(REC_ASSET).use { it.readBytes() }, options
            )

            dict = context.assets.open(DICT_ASSET)
                .bufferedReader()
                .use { reader -> reader.readLines().filter { it.isNotEmpty() } }

            env = environment
            detSession = det
            recSession = rec
            detInput = det.inputNames.first()
            recInput = rec.inputNames.first()
            detFixedSide = (det.inputInfo[detInput]?.info as? TensorInfo)
                ?.shape?.getOrNull(2)?.takeIf { it > 0 }?.toInt() ?: 0
            recFixedWidth = (rec.inputInfo[recInput]?.info as? TensorInfo)
                ?.shape?.lastOrNull()?.takeIf { it > 0 }?.toInt() ?: 0

            Log.d(TAG, "模型就绪 det=$detInput rec=$recInput dict=${dict.size}")
            true
        }.getOrElse { error ->
            loadFailed = true
            Log.w(TAG, "模型加载失败，回退 ML Kit：${error.message}")
            false
        }
    }

    /**
     * 检测文字框（不做识别，代价小）。
     *
     * 方向探测只需要框，不需要认字，所以单独暴露出来，
     * 避免为了判断方向把整页文字识别 3 遍。
     */
    @Synchronized
    fun detectBoxes(context: Context, bitmap: Bitmap): List<TextBox> {
        if (!isReady(context)) return emptyList()
        val environment = env ?: return emptyList()
        val session = detSession ?: return emptyList()

        return runCatching {
            val scale = min(
                1f,
                DET_LIMIT_SIDE.toFloat() / max(bitmap.width, bitmap.height)
            )
            val targetW = ((bitmap.width * scale).roundToInt() / 32) * 32
            val targetH = ((bitmap.height * scale).roundToInt() / 32) * 32
            val width = if (targetW <= 0) 32 else targetW
            val height = if (detFixedSide > 0) detFixedSide else if (targetH <= 0) 32 else targetH

            val resized = Bitmap.createScaledBitmap(bitmap, width, height, true)
            val buffer = FloatBuffer.allocate(3 * height * width)
            fillDetInput(resized, width, height, buffer)
            resized.recycle()

            val boxes = OnnxTensor.createTensor(
                environment,
                buffer,
                longArrayOf(1, 3, height.toLong(), width.toLong())
            ).use { tensor ->
                session.run(mapOf(detInput to tensor)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val probMap = result[0].value as Array<Array<Array<FloatArray>>>
                    toBoxes(probMap[0][0], width, height, bitmap.width, bitmap.height)
                }
            }
            boxes
        }.getOrElse { error ->
            Log.w(TAG, "检测失败：${error.message}")
            emptyList()
        }
    }

    /** 按检测框逐行识别，返回与 [boxes] 等长的文字（识别失败给空串）。 */
    @Synchronized
    fun recognizeAll(context: Context, bitmap: Bitmap, boxes: List<TextBox>): List<String> {
        if (!isReady(context) || boxes.isEmpty()) return boxes.map { "" }
        return boxes.map { box -> recognizeBox(context, bitmap, box) }
    }

    private fun recognizeBox(context: Context, bitmap: Bitmap, box: TextBox): String {
        val environment = env ?: return ""
        val session = recSession ?: return ""

        // 检测框比文字略小，外扩一点再把边缘保住
        val padX = max(2, (box.height * 0.15f).toInt())
        val padY = max(2, (box.height * 0.10f).toInt())
        val left = max(0, box.left - padX)
        val top = max(0, box.top - padY)
        val right = min(bitmap.width, box.right + padX)
        val bottom = min(bitmap.height, box.bottom + padY)
        if (right - left < 4 || bottom - top < 4) return ""

        val crop = runCatching {
            Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        }.getOrNull() ?: return ""

        var scaled: Bitmap? = null
        return runCatching {
            val targetWidth = ((crop.width.toFloat() / crop.height) * REC_HEIGHT)
                .roundToInt()
                .coerceIn(8, if (recFixedWidth > 0) recFixedWidth else REC_MAX_WIDTH)
            val rasterWidth = if (recFixedWidth > 0) recFixedWidth else targetWidth

            scaled = Bitmap.createScaledBitmap(crop, targetWidth, REC_HEIGHT, true)
            val buffer = FloatBuffer.allocate(3 * REC_HEIGHT * rasterWidth)
            fillRecInput(scaled!!, targetWidth, rasterWidth, buffer)

            OnnxTensor.createTensor(
                environment,
                buffer,
                longArrayOf(1, 3, REC_HEIGHT.toLong(), rasterWidth.toLong())
            ).use { tensor ->
                session.run(mapOf(recInput to tensor)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val logits = result[0].value as Array<Array<FloatArray>>
                    decodeCtc(logits[0])
                }
            }
        }.getOrElse { error ->
            Log.w(TAG, "识别失败：${error.message}")
            ""
        }.also {
            scaled?.recycle()
            crop.recycle()
        }
    }

    /** 检测输入：RGB、ImageNet 均值方差、NCHW。 */
    private fun fillDetInput(bitmap: Bitmap, width: Int, height: Int, buffer: FloatBuffer) {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val plane = width * height
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (channel in 0..2) {
            val base = channel * plane
            for (index in 0 until plane) {
                val pixel = pixels[index]
                val value = when (channel) {
                    0 -> (pixel shr 16) and 0xFF
                    1 -> (pixel shr 8) and 0xFF
                    else -> pixel and 0xFF
                }
                buffer.put(base + index, (value / 255f - mean[channel]) / std[channel])
            }
        }
    }

    /** 识别输入：RGB、`(x/255-0.5)/0.5`、NCHW，右侧补 0。 */
    private fun fillRecInput(
        bitmap: Bitmap,
        contentWidth: Int,
        rasterWidth: Int,
        buffer: FloatBuffer
    ) {
        val pixels = IntArray(contentWidth * REC_HEIGHT)
        bitmap.getPixels(pixels, 0, contentWidth, 0, 0, contentWidth, REC_HEIGHT)
        val plane = REC_HEIGHT * rasterWidth
        for (channel in 0..2) {
            val base = channel * plane
            for (y in 0 until REC_HEIGHT) {
                val rowOffset = base + y * rasterWidth
                val pixelOffset = y * contentWidth
                for (x in 0 until rasterWidth) {
                    val value = if (x < contentWidth) {
                        val pixel = pixels[pixelOffset + x]
                        val channelValue = when (channel) {
                            0 -> (pixel shr 16) and 0xFF
                            1 -> (pixel shr 8) and 0xFF
                            else -> pixel and 0xFF
                        }
                        (channelValue / 255f - 0.5f) / 0.5f
                    } else {
                        0f
                    }
                    buffer.put(rowOffset + x, value)
                }
            }
        }
    }

    /**
     * 概率图 → 文字框。
     *
     * 步骤对应 Paddle 的 DB 后处理：二值化 → 连通域 → 框内平均概率过滤 →
     * 按面积/周长外扩（unclip）→ 换算回原图坐标 → 按阅读顺序排序。
     */
    private fun toBoxes(
        probMap: Array<FloatArray>,
        mapWidth: Int,
        mapHeight: Int,
        imageWidth: Int,
        imageHeight: Int
    ): List<TextBox> {
        val binary = BooleanArray(mapWidth * mapHeight)
        for (y in 0 until mapHeight) {
            val row = probMap[y]
            for (x in 0 until mapWidth) {
                if (row[x] >= DET_BINARY_THRESHOLD) binary[y * mapWidth + x] = true
            }
        }

        val visited = BooleanArray(mapWidth * mapHeight)
        val stack = IntArray(mapWidth * mapHeight)
        val boxes = mutableListOf<TextBox>()
        val scaleX = imageWidth.toFloat() / mapWidth
        val scaleY = imageHeight.toFloat() / mapHeight

        for (start in binary.indices) {
            if (!binary[start] || visited[start]) continue

            var top = 0
            stack[top++] = start
            visited[start] = true
            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE

            while (top > 0) {
                val index = stack[--top]
                val x = index % mapWidth
                val y = index / mapWidth
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                if (x > 0) {
                    val n = index - 1
                    if (binary[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (x < mapWidth - 1) {
                    val n = index + 1
                    if (binary[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y > 0) {
                    val n = index - mapWidth
                    if (binary[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
                if (y < mapHeight - 1) {
                    val n = index + mapWidth
                    if (binary[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                }
            }

            val boxW = maxX - minX + 1
            val boxH = maxY - minY + 1
            if (boxW < 3 || boxH < 3) continue

            // 框内平均概率：Paddle 用 box_score_fast，这里取整框均值即可
            var sum = 0f
            var count = 0
            for (y in minY..maxY) {
                val row = probMap[y]
                for (x in minX..maxX) {
                    sum += row[x]
                    count++
                }
            }
            val score = if (count == 0) 0f else sum / count
            if (score < DET_BOX_THRESHOLD) continue

            // unclip：按面积/周长外扩，DB 的框比真实文字窄一圈
            val distance = (boxW * boxH * UNCLIP_RATIO) / (2f * (boxW + boxH))
            val left = ((minX - distance) * scaleX).roundToInt().coerceAtLeast(0)
            val topY = ((minY - distance) * scaleY).roundToInt().coerceAtLeast(0)
            val right = ((maxX + distance) * scaleX).roundToInt().coerceAtMost(imageWidth)
            val bottomY = ((maxY + distance) * scaleY).roundToInt().coerceAtMost(imageHeight)
            if (right - left < 4 || bottomY - topY < 4) continue

            boxes += TextBox(left, topY, right, bottomY, score)
        }

        // 阅读顺序：先按行（中心 y 分桶），再按列
        val tolerance = max(8, (boxes.map { it.height }.average().takeIf { !it.isNaN() } ?: 16.0).toInt())
        return boxes.sortedWith(
            compareBy<TextBox> { it.centerY / tolerance }.thenBy { it.centerX }
        )
    }

    /** CTC 贪心解码：0 为 blank，其余索引对应字典第 i-1 项。 */
    private fun decodeCtc(logits: Array<FloatArray>): String {
        val builder = StringBuilder()
        var previous = -1
        for (step in logits) {
            var bestIndex = 0
            var bestScore = Float.NEGATIVE_INFINITY
            for (index in step.indices) {
                if (step[index] > bestScore) {
                    bestScore = step[index]
                    bestIndex = index
                }
            }
            if (bestIndex != 0 && bestIndex != previous) {
                val dictIndex = bestIndex - 1
                when {
                    dictIndex in dict.indices -> builder.append(dict[dictIndex])
                    dictIndex >= dict.size -> builder.append(' ')
                }
            }
            previous = bestIndex
        }
        return builder.toString()
    }
}

package com.mistake.analyzer.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.mistake.analyzer.domain.LineMerger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OCR 失败。message 直接用于界面提示。 */
class OcrException(message: String) : Exception(message)

/**
 * 本地文字识别的结果。
 *
 * @param inkNote 请求了「去手写笔迹」时的处理说明；null 表示本次没有做分离。
 * @param figures 从照片里抠出来的插图文件路径（已落盘）。
 * @param figureNote 插图提取的说明；null 表示本次没有请求提取插图。
 * @param orientNote 页面被自动转正时的说明。
 * @param lineConfidences 逐行置信度，用来判断这次识别是否可信。
 * @param engine 实际使用的识别引擎，便于排查（"paddle+mlkit" / "mlkit"）。
 */
data class OcrResult(
    val text: String,
    val lineCount: Int,
    val inkNote: String? = null,
    val figures: List<String> = emptyList(),
    val figureNote: String? = null,
    val orientNote: String? = null,
    val lineConfidences: List<Float> = emptyList(),
    val engine: String? = null
) {
    val isEmpty: Boolean get() = text.isBlank()
}

/**
 * 设备端文字识别。两套离线引擎：
 *
 * 1. **PaddleOCR v4**：自带检测与识别，中文准确率明显更高，但偶尔整行漏检。
 * 2. **ML Kit 中文**：召回更全，但错字偏多（`碱基对` 会读成 `破基对`）。
 *
 * Paddle 可用时两者取并集：同一行以 Paddle 的文字为准，只被 ML Kit 检出的行补进来。
 * 两者共用同一条下游流程：图注过滤、插图提取、置信度上报。
 */
object OcrService {

    /** 识别时的最大边长。手机照片动辄 4000×3000，降采样对识别率没有损失。 */
    private const val MAX_DIMENSION = 2048

    /**
     * 从 ML Kit 补进来的行最少要有这么多字。
     *
     * 按单字补没有意义（图注、碎片噪声），真正漏掉的是一整行提问。
     * 实测 3 个字符仍会漏进 `口A正` 这类碎片，所以取 4。
     */
    private const val MIN_FALLBACK_CHARS = 4

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /** 一行文字：内容 + 包围盒 + 可信度。两套引擎都归一化成它。 */
    private data class OcrLine(val text: String, val box: Rect, val confidence: Float)

    /**
     * 只识别文字。
     *
     * @param removeHandwriting 识别前先按颜色去掉彩色笔迹（蓝笔、红笔）。
     */
    suspend fun recognize(
        path: String,
        removeHandwriting: Boolean = false,
        context: Context? = null
    ): OcrResult = scan(context = context, path = path, removeHandwriting = removeHandwriting)

    /** 识别文字，并把题目里的插图抠出来单独存成文件。 */
    suspend fun recognizeAndExtractFigures(
        context: Context,
        path: String,
        removeHandwriting: Boolean = false,
        maxFigures: Int = 4
    ): OcrResult = scan(
        context = context,
        path = path,
        removeHandwriting = removeHandwriting,
        maxFigures = maxFigures
    )

    private suspend fun scan(
        context: Context?,
        path: String,
        removeHandwriting: Boolean,
        maxFigures: Int = 0
    ): OcrResult = withContext(Dispatchers.IO) {
        val decoded = ImageStore.decodeForDisplay(path, maxDimension = MAX_DIMENSION)
            ?: throw OcrException("图片读取失败，请重新拍照或重新选择")

        // 这里会产生若干中间位图（去笔迹副本、转正副本），统一登记后回收
        val extras = mutableListOf<Bitmap>()

        try {
            val working = if (removeHandwriting) {
                (decoded.copy(Bitmap.Config.ARGB_8888, true) ?: decoded).also {
                    if (it !== decoded) extras += it
                }
            } else {
                decoded
            }

            var inkNote: String? = null
            if (removeHandwriting && working.isMutable) {
                inkNote = separateInkInPlace(working)
            }

            val paddleReady = context != null && PaddleOcrEngine.isReady(context)

            // 方向探测：只判断"行框是横是竖"，不需要认字。
            // Paddle 用检测（便宜），ML Kit 只能整页识别一次。
            val probeFor: suspend (Bitmap) -> Probe = { bitmap ->
                if (paddleReady && context != null) {
                    val boxes = PaddleOcrEngine.detectBoxes(context, bitmap)
                    Probe(boxes.map { it.width.toFloat() / it.height.coerceAtLeast(1) }, boxes.size)
                } else {
                    val text = bitmap.ocr()
                    Probe(lineAspects(text), charCount(text))
                }
            }

            var oriented = working
            var rotation = 0
            val baseProbe = probeFor(working)

            if (PageOrientation.looksRotated(baseProbe.aspects)) {
                // 把 0/90/270 都探一遍，选"行框横排"最优的方向。
                // 注意不能只比字数：实测横躺页面字数反而更多，但行框是竖的。
                val candidates = mutableListOf(
                    PageOrientation.Candidate(0, PageOrientation.median(baseProbe.aspects), baseProbe.weight)
                )
                val bitmaps = mutableMapOf<Int, Bitmap>()
                for (degrees in intArrayOf(90, 270)) {
                    val rotated = ImageStore.rotate(working, degrees) ?: continue
                    extras += rotated
                    bitmaps[degrees] = rotated
                    val probe = probeFor(rotated)
                    candidates += PageOrientation.Candidate(
                        degrees = degrees,
                        medianAspect = PageOrientation.median(probe.aspects),
                        charCount = probe.weight
                    )
                }
                val best = PageOrientation.pickBest(candidates)
                if (best != null && best.degrees != 0) {
                    bitmaps[best.degrees]?.let {
                        oriented = it
                        rotation = best.degrees
                    }
                }
            }

            // 认字：Paddle 先检测再逐框识别；ML Kit 一次整页识别。
            // Paddle 可用时把两者取并集——Paddle 认得准但有漏检，
            // ML Kit 召回全但错字多，正好互补。
            val lines: List<OcrLine> = if (paddleReady && context != null) {
                val boxes = PaddleOcrEngine.detectBoxes(context, oriented)
                val texts = PaddleOcrEngine.recognizeAll(context, oriented, boxes)
                val paddleLines = boxes.mapIndexed { index, box ->
                    var text = texts.getOrElse(index) { "" }
                    // Paddle 偶尔对某个框返回空——直接丢掉会导致整行题干消失，
                    // 这比认错字严重得多。这里用 ML Kit 在同一块裁剪上补一次。
                    if (text.isBlank()) {
                        text = mlKitFallback(oriented, box)
                    }
                    OcrLine(
                        text = text,
                        box = Rect(box.left, box.top, box.right, box.bottom),
                        confidence = box.score
                    )
                }.filter { it.text.isNotBlank() }

                val mlkitLines = oriented.ocr().textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(line.text, Rect(box), line.confidence)
                }

                LineMerger.merge(
                    paddle = paddleLines.map { it.toMergedLine() },
                    mlkit = mlkitLines.map { it.toMergedLine() },
                    minFallbackChars = MIN_FALLBACK_CHARS
                ).map { it.toOcrLine() }
            } else {
                val recognized = oriented.ocr()
                recognized.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(line.text, Rect(box), line.confidence)
                }
            }

            var figures: List<String> = emptyList()
            var figureNote: String? = null
            var kept = lines

            if (context != null && maxFigures > 0) {
                val extracted = extractFigures(
                    context = context,
                    bitmap = oriented,
                    path = path,
                    textRects = lines.map {
                        FigureExtractor.Rect(it.box.left, it.box.top, it.box.right, it.box.bottom)
                    },
                    maxFigures = maxFigures,
                    rotationDegrees = rotation
                )
                figures = extracted.paths

                // 图上的标注同样是印刷体，会被读成文字。既然已知插图在哪，
                // 就把落进图里的行从题干中剔掉。
                val (keptLines, dropped) = lines.partition { line ->
                    !isFigureLabel(line, extracted.rects)
                }
                kept = keptLines
                figureNote = buildString {
                    append(extracted.note)
                    if (dropped.isNotEmpty()) {
                        append("，并把 ${dropped.size} 行图内文字排除在题干外")
                    }
                }
            }

            OcrResult(
                text = OcrTextCleaner.clean(kept.joinToString("\n") { it.text }),
                lineCount = kept.size,
                inkNote = inkNote,
                figures = figures,
                figureNote = figureNote,
                orientNote = if (rotation == 0) null else "照片已自动转正（${rotation}°）",
                lineConfidences = kept.map { it.confidence },
                engine = if (paddleReady) "paddle+mlkit" else "mlkit"
            )
        } finally {
            extras.forEach { if (!it.isRecycled) it.recycle() }
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    /** 方向探测的结果：行框宽高比 + 一个用来比较"这次认得多少"的权重。 */
    private data class Probe(val aspects: List<Float>, val weight: Int)

    private fun OcrLine.toMergedLine() = LineMerger.Line(
        text = text,
        left = box.left,
        top = box.top,
        right = box.right,
        bottom = box.bottom,
        confidence = confidence
    )

    private fun LineMerger.Line.toOcrLine() = OcrLine(
        text = text,
        box = Rect(left, top, right, bottom),
        confidence = confidence
    )

    /**
     * Paddle 认空时的补位：用 ML Kit 在同一块裁剪上再试一次。
     *
     * 不这么做的话，那一行会整行消失——用户看到的是"题目少了一行"，
     * 比认错一个字更难发现、也更糟。
     */
    private suspend fun mlKitFallback(bitmap: Bitmap, box: PaddleOcrEngine.TextBox): String {
        val padX = maxOf(2, (box.height * 0.15f).toInt())
        val padY = maxOf(2, (box.height * 0.10f).toInt())
        val safe = Rect(
            maxOf(0, box.left - padX),
            maxOf(0, box.top - padY),
            minOf(bitmap.width, box.right + padX),
            minOf(bitmap.height, box.bottom + padY)
        )
        if (safe.width() < 4 || safe.height() < 4) return ""

        val crop = runCatching {
            Bitmap.createBitmap(bitmap, safe.left, safe.top, safe.width(), safe.height())
        }.getOrNull() ?: return ""

        return try {
            val recognized = recognizer.process(InputImage.fromBitmap(crop, 0)).awaitResult()
            recognized.textBlocks.flatMap { it.lines }.joinToString("") { it.text }
        } catch (_: Throwable) {
            ""
        } finally {
            crop.recycle()
        }
    }

    private suspend fun Bitmap.ocr(): Text =
        recognizer.process(InputImage.fromBitmap(this, 0)).awaitResult()

    /** 每一行的宽高比。竖排页面上这些值会小于 1。 */
    private fun lineAspects(result: Text): List<Float> =
        result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val box = line.boundingBox ?: return@mapNotNull null
            if (box.height() <= 0) null else box.width().toFloat() / box.height().toFloat()
        }

    /** 识别出的非空白字符数，用来在几个候选方向里挑最好的一个。 */
    private fun charCount(result: Text): Int =
        result.textBlocks.sumOf { block ->
            block.lines.sumOf { line -> line.text.count { !it.isWhitespace() } }
        }

    /** 插图提取的产物：落盘路径、说明，以及位图坐标系下的插图画框。 */
    private data class FigureOutcome(
        val paths: List<String>,
        val note: String,
        val rects: List<FigureExtractor.Rect>
    )

    /** 用文字框遮掉文字，剩下的墨迹团块当作插图裁出来。 */
    private fun extractFigures(
        context: Context,
        bitmap: Bitmap,
        path: String,
        textRects: List<FigureExtractor.Rect>,
        maxFigures: Int,
        rotationDegrees: Int
    ): FigureOutcome {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val result = FigureExtractor.extract(pixels, width, height, textRects, maxFigures)
        if (result.figures.isEmpty()) {
            return FigureOutcome(emptyList(), result.note, emptyList())
        }

        // 抽到的坐标属于"降采样后的位图"，而裁剪用的是原图坐标，必须换算。
        val original = ImageStore.readBounds(path)
        if (original == null) {
            return FigureOutcome(emptyList(), "读取原图尺寸失败，无法裁出插图", result.figures)
        }
        val scaleX = original.first.toFloat() / width
        val scaleY = original.second.toFloat() / height

        val saved = result.figures.mapNotNull { rect ->
            val cropped = ImageCropper.CropRect(
                left = (rect.left * scaleX).toInt(),
                top = (rect.top * scaleY).toInt(),
                right = (rect.right * scaleX).toInt(),
                bottom = (rect.bottom * scaleY).toInt()
            )
            ImageStore.cropToFile(context, path, cropped, rotationDegrees)
        }

        val note = if (saved.isEmpty()) {
            "定位到了插图，但裁剪失败"
        } else {
            "已从照片里提取 ${saved.size} 处插图"
        }
        return FigureOutcome(saved, note, result.figures)
    }

    /** 这一行文字是不是落在插图里（顶点标注、图内数值）。 */
    private fun isFigureLabel(line: OcrLine, rects: List<FigureExtractor.Rect>): Boolean {
        if (rects.isEmpty()) return false
        val rect = FigureExtractor.Rect(
            line.box.left,
            line.box.top,
            line.box.right,
            line.box.bottom
        )
        return FigureExtractor.isFigureLabel(line.text, rect, rects)
    }

    private fun separateInkInPlace(bitmap: Bitmap): String {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val result = InkSeparator.separate(pixels, width, height)
        if (result.applied) {
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        return result.note
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}

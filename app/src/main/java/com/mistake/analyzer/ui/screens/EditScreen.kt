package com.mistake.analyzer.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.ErrorType
import com.mistake.analyzer.data.MistakeRecord
import com.mistake.analyzer.data.Subject
import com.mistake.analyzer.domain.AdviceEngine
import com.mistake.analyzer.domain.OcrRiskDetector
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.LocalImage
import com.mistake.analyzer.ui.components.IosFilterChip
import com.mistake.analyzer.ui.components.SectionCard
import com.mistake.analyzer.ui.components.iosFieldColors
import com.mistake.analyzer.util.ImageCropper
import com.mistake.analyzer.util.ImageStore
import com.mistake.analyzer.util.OcrService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 比对文字时先去掉空白：换行与缩进的差异不该让「已经有了」被误判成「还没有」。
 */
private val WHITESPACE = Regex("\\s+")

/** 错题录入 / 编辑页，支持让 AI 识别照片并回填分析结果。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    viewModel: MistakeViewModel,
    recordId: Long,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val isNew = recordId == 0L

    val aiRunning by viewModel.aiRunning.collectAsStateWithLifecycle()
    val aiStatus by viewModel.aiStatus.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()

    var loaded by remember { mutableStateOf(isNew) }
    var subject by remember { mutableStateOf(Subject.MATH) }
    var knowledgePoint by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var myAnswer by remember { mutableStateOf("") }
    var correctAnswer by remember { mutableStateOf("") }
    var errorType by remember { mutableStateOf(ErrorType.UNKNOWN) }
    var note by remember { mutableStateOf("") }
    var tagText by remember { mutableStateOf("") }
    var imagePaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var originalPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var aiAnalysis by remember { mutableStateOf("") }
    var aiSuggestion by remember { mutableStateOf("") }
    val createdAt = remember { System.currentTimeMillis() }

    val scope = rememberCoroutineScope()
    var croppingPath by remember { mutableStateOf<String?>(null) }
    var cropRunning by remember { mutableStateOf(false) }
    var cropError by remember { mutableStateOf<String?>(null) }
    var ocrRunning by remember { mutableStateOf(false) }

    /**
     * 识别前是否先按颜色去掉手写笔迹。
     *
     * 默认开启：试卷印刷体是黑色，学生作答多为蓝笔/红笔，这条线索可靠且免费。
     * 但它只对彩色笔迹有效，黑笔与铅笔在当前页面上无法与印刷体区分，
     * 所以开关摆在识别按钮旁边，随时可以关掉重来。
     */
    var removeHandwriting by remember { mutableStateOf(true) }

    /**
     * 识别时是否顺带把题目里的插图抠出来。
     *
     * 默认开启：题目里的几何图、函数图像正是最容易抄错的部分，
     * 单独存一份比让用户自己二次截图靠谱。关掉它就只识别文字。
     */
    var extractFigures by remember { mutableStateOf(true) }

    /** 正在被旋转的插图路径，用来防止连点导致文件错乱。 */
    var rotatingFigure by remember { mutableStateOf<String?>(null) }

    /** 从照片里抠出来的插图路径。 */
    var figurePaths by remember { mutableStateOf<List<String>>(emptyList()) }

    /** 打开已有记录时本来的插图，用来判断哪些是这次新抽的（放弃编辑时要删掉）。 */
    var originalFigures by remember { mutableStateOf<List<String>>(emptyList()) }

    /**
     * 待弹出的「建议云端转写」事件：序号 + 文案。
     *
     * 带序号是为了让同样的文案也能再次触发；而且**不能在 effect 里把它置空**——
     * 那样键会立刻变化，Compose 会取消正在显示的 Snackbar（这里踩过这个坑）。
     */
    var suggestionEvent by remember { mutableStateOf<Pair<Int, String>?>(null) }

    /**
     * 这次 OCR 之前的题目内容。
     *
     * 用户从「建议云端转写」点过去时，要的是**替换掉刚才那段可疑的识别结果**，
     * 而不是把两份文字叠在一起；但用户之前手打的内容一个字都不能动，
     * 所以先把它存下来，替换时以它为基准。
     */
    var questionBeforeOcr by remember { mutableStateOf("") }

    /**
     * 刚拍下/刚选中、还没识别的那张图。
     *
     * 它决定了一件事：本次裁剪是一次「新图入库」流程，裁剪完要接着做 OCR；
     * 而用户事后手动点缩略图裁剪时这个值为 null，不应该触发识别。
     */
    var pendingCropForOcr by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    /**
     * 识别图片文字并追加进题目框。
     *
     * 只追加、不覆盖：用户可能已经手打了一半题干，覆盖会直接丢掉他的输入。
     * 声明顺序也必须在相机回调之前——Kotlin 的局部函数不能提前引用。
     */
    fun runOcr(paths: List<String>) {
        if (ocrRunning || paths.isEmpty()) return
        ocrRunning = true
        // 在进入协程前取一次，避免识别途中用户又动了开关导致同批图片口径不一致
        val stripHandwriting = removeHandwriting
        val wantFigures = extractFigures

        scope.launch {
            val collected = mutableListOf<String>()
            var recognizedLines = 0
            var failure: String? = null
            val inkNotes = mutableListOf<String>()
            val figureNotes = mutableListOf<String>()
            val foundFigures = mutableListOf<String>()
            val confidences = mutableListOf<Float>()

            for (path in paths) {
                runCatching {
                    if (wantFigures) {
                        // 同一次解码与识别顺带抽图，比再跑一遍 OCR 省一半开销
                        OcrService.recognizeAndExtractFigures(
                            context = context,
                            path = path,
                            removeHandwriting = stripHandwriting
                        )
                    } else {
                        OcrService.recognize(
                            path = path,
                            removeHandwriting = stripHandwriting,
                            context = context
                        )
                    }
                }
                    .onSuccess { result ->
                        result.inkNote?.takeIf { it.isNotBlank() }?.let { inkNotes += it }
                        result.figureNote?.takeIf { it.isNotBlank() }?.let { figureNotes += it }
                        result.orientNote?.takeIf { it.isNotBlank() }?.let { inkNotes += it }
                        foundFigures += result.figures
                        confidences += result.lineConfidences
                        if (!result.isEmpty) {
                            collected += result.text
                            recognizedLines += result.lineCount
                        }
                    }
                    .onFailure { failure = it.message ?: "未知错误" }
            }

            ocrRunning = false

            if (foundFigures.isNotEmpty()) {
                figurePaths = (figurePaths + foundFigures).distinct()
            }

            // 把「笔迹有没有被去掉」「插图有没有抽到」都如实说出来，
            // 用户才知道还要不要手动补
            val hints = (inkNotes.distinct() + figureNotes.distinct()).joinToString("；")
            val hint = if (hints.isBlank()) "" else "（$hints）"

            val message = when {
                collected.isNotEmpty() -> {
                    val merged = collected.joinToString("\n")
                    // 先记下 OCR 之前的内容，供「改用云端转写」时精确替换
                    questionBeforeOcr = question
                    question = if (question.isBlank()) {
                        merged
                    } else {
                        question.trimEnd() + "\n" + merged
                    }
                    "已识别 $recognizedLines 行文字，请核对公式与符号$hint"
                }
                failure != null -> "文字识别失败：$failure"
                else -> "没有识别到文字，可裁剪后重试或手动输入$hint"
            }
            // 本地 OCR 在公式与符号上会读错（x² → 双、∠C → 2C）。
            // 如果这段文字看起来含公式、而用户又配好了云端模型，
            // 就把提示条换成带「云端转写」按钮的版本，一键就能改用更准的路线。
            val assessment = OcrRiskDetector.assess(
                text = collected.joinToString("\n"),
                lineConfidences = confidences
            )
            val cloudReady = viewModel.aiSettings.let {
                it.apiKey.isNotBlank() && it.visionEnabled
            }
            val suggestCloud = collected.isNotEmpty() && assessment.suspicious && cloudReady

            if (suggestCloud) {
                // 建议类提示要短：此时用户只需要知道「为什么」和「能点一下换掉」，
                // 笔迹/插图/排除图注那些细节留到不带操作按钮的普通提示里说
                val next = (suggestionEvent?.first ?: 0) + 1
                suggestionEvent = next to
                    "已识别 $recognizedLines 行文字，检测到公式/符号，本地识别容易读错"
            } else {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    LaunchedEffect(recordId) {
        if (!isNew) {
            viewModel.findRecord(recordId)?.let { record ->
                subject = record.subject
                knowledgePoint = record.knowledgePoint
                title = record.title
                question = record.question
                myAnswer = record.myAnswer
                correctAnswer = record.correctAnswer
                errorType = record.errorType
                note = record.note
                tagText = record.tags.joinToString("，")
                imagePaths = record.imagePaths
                originalPaths = record.imagePaths
                figurePaths = record.figurePaths
                originalFigures = record.figurePaths
                aiAnalysis = record.aiAnalysis
                aiSuggestion = record.aiSuggestion
            }
            loaded = true
        }
    }

    var pendingCameraPath by remember { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val path = pendingCameraPath
        pendingCameraPath = null
        when {
            path == null -> Unit
            success -> {
                imagePaths = imagePaths + path
                // 先裁剪再识别：整张照片里的页码、姓名栏也会被 OCR 一起读进来，
                // 先认一遍再裁等于白认。所以这里只打开裁剪，识别留到裁剪确定之后。
                pendingCropForOcr = path
                croppingPath = path
            }
            else -> ImageStore.delete(path)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val path = ImageStore.importFromUri(context, uri)
            if (path == null) {
                // 相册里可能残留着已删除文件的条目，读不到时必须告诉用户，
                // 否则点了没反应，看起来像应用坏了
                scope.launch {
                    snackbarHostState.showSnackbar("这张图片读取失败，可能已被移动或删除")
                }
            } else {
                imagePaths = imagePaths + path
                // 同拍照：先裁剪，裁剪后再识别
                pendingCropForOcr = path
                croppingPath = path
            }
        }
    }

    fun takePhoto() {
        val file = ImageStore.newImageFile(context)
        pendingCameraPath = file.absolutePath
        cameraLauncher.launch(ImageStore.uriFor(context, file))
    }

    fun pickFromGallery() {
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun cancel() {
        // 放弃编辑时清掉这次新拍/新选的图片，避免留下无主文件
        ImageStore.deleteAll(imagePaths.filterNot { it in originalPaths })
        // 这次新抽出来的插图同样是本应用私有目录里的文件，一并清掉
        ImageStore.deleteAll(figurePaths.filterNot { it in originalFigures })
        onDone()
    }

    /**
     * 云端转写：只用多模态模型把题目抄下来，并把印刷体与手写分开。
     *
     * 与本地 OCR 的分工：OCR 靠颜色分离笔迹，黑笔场景无能为力；
     * 这里靠字形与语序判断，黑笔也能用，代价是需要 Key、网络与费用。
     */
    /**
     * @param replaceOcrText 从「建议云端转写」点进来时为 true：把刚才那次可疑的
     *        识别结果换掉，而不是再叠一份上去。用户之前手打的内容仍保留。
     */
    fun runAiTranscribe(replaceOcrText: Boolean = false) {
        viewModel.transcribeQuestion(imagePaths) { transcript ->
            // 追加时以当前题干为基准；替换时以「OCR 之前」的内容为基准，
            // 这样只换掉刚插入的那段，不会动用户手打的字。
            val base = if (replaceOcrText) questionBeforeOcr else question

            // 常见操作顺序是「先分析、再转写」，而分析已经把题干填过一次了，
            // 直接追加会出现两行一样的题目。归一化后比对，已经有了就不重复写。
            val normalized = transcript.question.replace(WHITESPACE, "")
            val existing = base.replace(WHITESPACE, "")
            val alreadyPresent = normalized.isNotEmpty() && existing.contains(normalized)

            if (transcript.question.isNotBlank() && !alreadyPresent) {
                question = if (base.isBlank()) {
                    transcript.question
                } else {
                    base.trimEnd() + "\n" + transcript.question
                }
            }
            // 手写内容不丢，落到「我的答案」；用户自己已经填了就不覆盖
            if (transcript.handwriting.isNotBlank() && myAnswer.isBlank()) {
                myAnswer = transcript.handwriting
            }
            scope.launch {
                snackbarHostState.showSnackbar(
                    when {
                        replaceOcrText && transcript.handwriting.isNotBlank() ->
                            "已用云端转写替换刚才的识别结果，手写内容已放进「我的答案」"
                        replaceOcrText -> "已用云端转写替换刚才的识别结果"
                        alreadyPresent && transcript.handwriting.isNotBlank() ->
                            "题目里已有这段文字，未重复写入；手写内容已放进「我的答案」"
                        alreadyPresent -> "题目里已有这段文字，未重复写入"
                        transcript.handwriting.isNotBlank() ->
                            "已转写题目，手写内容已放进「我的答案」"
                        else -> "已转写题目，未发现手写内容"
                    }
                )
            }
        }
    }

    fun runAiAnalysis() {
        viewModel.analyzeMistake(
            imagePaths = imagePaths,
            question = question,
            myAnswer = myAnswer,
            correctAnswer = correctAnswer
        ) { analysis ->
            if (analysis.question.isNotBlank()) question = analysis.question
            if (analysis.myAnswer.isNotBlank()) myAnswer = analysis.myAnswer
            if (analysis.correctAnswer.isNotBlank()) correctAnswer = analysis.correctAnswer
            if (analysis.knowledgePoint.isNotBlank()) knowledgePoint = analysis.knowledgePoint
            errorType = analysis.errorType
            aiAnalysis = analysis.analysis
            aiSuggestion = analysis.suggestion
            if (analysis.analysis.isNotBlank() && note.isBlank()) {
                note = analysis.analysis
            }
        }
    }

    LaunchedEffect(suggestionEvent) {
        val event = suggestionEvent ?: return@LaunchedEffect
        // 刻意不在这里清空事件：清空会让 key 变化，把正在显示的提示条一起取消掉
        val result = snackbarHostState.showSnackbar(
            message = event.second,
            actionLabel = "云端转写",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            runAiTranscribe(replaceOcrText = true)
        }
    }

    val canSave = question.isNotBlank() || title.isNotBlank()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = if (isNew) "录入错题" else "编辑错题",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { cancel() }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "取消")
                    }
                },
                actions = {
                    TextButton(
                        enabled = canSave,
                        onClick = {
                            viewModel.saveRecord(
                                MistakeRecord(
                                    id = recordId,
                                    subject = subject,
                                    knowledgePoint = knowledgePoint.trim(),
                                    title = title.trim(),
                                    question = question.trim(),
                                    myAnswer = myAnswer.trim(),
                                    correctAnswer = correctAnswer.trim(),
                                    errorType = errorType,
                                    note = note.trim(),
                                    imagePaths = imagePaths,
                                    figurePaths = figurePaths,
                                    tags = tagText
                                        .split('，', ',', '、', ' ', ';', '；')
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .distinct(),
                                    createdAt = createdAt,
                                    aiAnalysis = aiAnalysis,
                                    aiSuggestion = aiSuggestion,
                                    aiGeneratedAt = if (aiAnalysis.isNotBlank()) {
                                        System.currentTimeMillis()
                                    } else {
                                        0L
                                    }
                                )
                            ) { onDone() }
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("保存")
                    }
                }
            )
        }
    ) { padding ->
        if (!loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SectionCard(title = "AI 识别与分析", iconRes = R.drawable.ic_ai) {
                    Text(
                        text = "把拍好的题目交给 AI，它会识别题干、判断错因，并把结果回填到下面的表单。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { runAiAnalysis() },
                        enabled = !aiRunning && (imagePaths.isNotEmpty() || question.isNotBlank()),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (aiRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(aiStatus.ifBlank { "处理中…" })
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (imagePaths.isEmpty()) "AI 分析这道错题" else "AI 识别并分析")
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { runAiTranscribe() },
                        enabled = !aiRunning && imagePaths.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_camera),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("AI 转写题目（区分手写）")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "云端模型按字形与语序区分印刷体和手写，黑笔也能用；" +
                            "需要 API Key，会产生调用费用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (aiAnalysis.isNotBlank() || aiSuggestion.isNotBlank()) {                        Spacer(Modifier.height(12.dp))
                        if (aiAnalysis.isNotBlank()) {
                            AiResultBlock(title = "错因分析", body = aiAnalysis)
                        }
                        if (aiSuggestion.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            AiResultBlock(title = "改进建议", body = aiSuggestion)
                        }
                    }
                }

                SectionCard(title = "题目图片", iconRes = R.drawable.ic_camera) {
                    if (imagePaths.isNotEmpty()) {
                        Text(
                            text = "点击图片可裁剪，裁掉无关内容能让识别更准",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(imagePaths, key = { it }) { path ->
                                Box {
                                    LocalImage(
                                        path = path,
                                        modifier = Modifier
                                            .size(104.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { croppingPath = path }
                                    )
                                    IconButton(
                                        onClick = {
                                            imagePaths = imagePaths - path
                                            ImageStore.delete(path)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(28.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "移除图片",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    if (figurePaths.isNotEmpty()) {
                        Text(
                            text = "从照片里提取的插图",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            figurePaths.forEach { path ->
                                Box {
                                    LocalImage(
                                        path = path,
                                        modifier = Modifier
                                            .size(104.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    IconButton(
                                        onClick = {
                                            figurePaths = figurePaths - path
                                            if (path !in originalFigures) ImageStore.delete(path)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(28.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "移除插图",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    // 横躺的卷子转正时，0° 与 180° 都能让行框变横，
                                    // 机器分不出正反，所以留一个手动旋转的出口
                                    IconButton(
                                        onClick = {
                                            if (rotatingFigure != null) return@IconButton
                                            rotatingFigure = path
                                            scope.launch {
                                                val rotated = withContext(Dispatchers.IO) {
                                                    ImageStore.rotateFile(context, path)
                                                }
                                                rotatingFigure = null
                                                if (rotated != null) {
                                                    figurePaths = figurePaths.map {
                                                        if (it == path) rotated else it
                                                    }
                                                    if (path !in originalFigures) {
                                                        ImageStore.delete(path)
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(28.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_refresh),
                                            contentDescription = "旋转插图",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "方向不对？点缩略图右下角的旋转按钮",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { takePhoto() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("拍照")
                        }
                        OutlinedButton(
                            onClick = { pickFromGallery() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_gallery),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("从相册选择")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { runOcr(imagePaths) },
                        enabled = imagePaths.isNotEmpty() && !ocrRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (ocrRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("识别中…")
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("识别图片文字（离线，不消耗 API）")
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "去手写笔迹",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "识别前按颜色去掉蓝笔、红笔笔迹；黑笔与铅笔和印刷体同色，无法这样区分",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = removeHandwriting,
                            onCheckedChange = { removeHandwriting = it }
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "自动提取题目中的插图",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "识别时把几何图、函数图像等从照片里抠出来，单独保存到错题本",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = extractFigures,
                            onCheckedChange = { extractFigures = it }
                        )
                    }
                }

                SectionCard(title = "分类信息", iconRes = R.drawable.ic_book) {
                    FieldLabel("学科")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Subject.entries.forEach { item ->
                            IosFilterChip(
                                label = item.label,
                                selected = subject == item,
                                onClick = { subject = item }
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = knowledgePoint,
                        onValueChange = { knowledgePoint = it },
                        label = { Text("知识点") },
                        placeholder = { Text("例如：一元二次方程求根") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(12.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("标题 / 来源（可选）") },
                        placeholder = { Text("例如：期中卷第 18 题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(12.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = tagText,
                        onValueChange = { tagText = it },
                        label = { Text("标签（可选）") },
                        placeholder = { Text("多个标签用逗号分隔") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                SectionCard(title = "题目与答案", iconRes = R.drawable.ic_edit) {
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = question,
                        onValueChange = { question = it },
                        label = { Text("题目内容") },
                        placeholder = { Text("抄录题干，或用 AI 从照片识别") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = myAnswer,
                        onValueChange = { myAnswer = it },
                        label = { Text("我的答案") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = correctAnswer,
                        onValueChange = { correctAnswer = it },
                        label = { Text("正确答案") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                SectionCard(title = "错因分析", iconRes = R.drawable.ic_lightbulb) {
                    FieldLabel("错因类型")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ErrorType.entries.forEach { item ->
                            IosFilterChip(
                                label = item.label,
                                selected = errorType == item,
                                onClick = { errorType = item }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = errorType.definition,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        shape = MaterialTheme.shapes.small,
                        colors = iosFieldColors(),
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("错因说明（可选）") },
                        placeholder = { Text("当时是怎么想的、卡在哪一步") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "规则建议：${AdviceEngine.adviceFor(errorType)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }

    val error = aiError
    if (error != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAiError() },
            title = { Text("AI 调用失败") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAiError() }) { Text("知道了") }
            }
        )
    }

    // 裁剪用全屏 Dialog 覆盖，而不是新开一个导航目的地：
    // 这样裁剪结果能直接落回本页的 imagePaths，不必把文件路径编进路由。
    val cropTarget = croppingPath
    if (cropTarget != null) {
        val isNewImageCrop = pendingCropForOcr == cropTarget
        CropScreen(
            imagePath = cropTarget,
            cancelLabel = if (isNewImageCrop) "用原图继续" else "取消",
            onCancel = {
                croppingPath = null
                pendingCropForOcr = null
                // 自动弹出来又被取消，语义是「不裁剪」，那就直接识别原图，
                // 不能让用户白白丢掉这次拍照。
                if (isNewImageCrop) runOcr(listOf(cropTarget))
            },
            onConfirm = { rect ->
                croppingPath = null
                pendingCropForOcr = null
                cropRunning = true
                scope.launch {
                    val newPath = withContext(Dispatchers.IO) {
                        ImageStore.cropToFile(context, cropTarget, rect)
                    }
                    cropRunning = false
                    if (newPath != null) {
                        imagePaths = imagePaths.map { if (it == cropTarget) newPath else it }
                        ImageStore.delete(cropTarget)
                        // 裁剪完成后再识别，这样识别的是裁好的图
                        if (isNewImageCrop) runOcr(listOf(newPath))
                    } else {
                        cropError = "图片裁剪失败，请重试或换一张图片"
                    }
                }
            }
        )
    }

    if (cropRunning) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在裁剪") },
            text = { Text("处理中，请稍候…") },
            confirmButton = {}
        )
    }

    val cropFailure = cropError
    if (cropFailure != null) {
        AlertDialog(
            onDismissRequest = { cropError = null },
            title = { Text("裁剪失败") },
            text = { Text(cropFailure) },
            confirmButton = {
                TextButton(onClick = { cropError = null }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun AiResultBlock(title: String, body: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(text = body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

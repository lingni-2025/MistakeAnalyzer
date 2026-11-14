package com.mistake.analyzer.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mistake.analyzer.util.ImageCropper
import com.mistake.analyzer.util.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 图片裁剪。
 *
 * 裁剪框用显示坐标表示，只有在点「确定」时才换算成原图坐标交给调用方——
 * 换算逻辑在 [ImageCropper] 里，那部分有单元测试覆盖。
 */
@Composable
fun CropScreen(
    imagePath: String,
    onCancel: () -> Unit,
    onConfirm: (ImageCropper.CropRect) -> Unit,
    cancelLabel: String = "取消"
) {
    val density = LocalDensity.current

    var imageBitmap by remember(imagePath) { mutableStateOf<ImageBitmap?>(null) }
    var imageSize by remember(imagePath) { mutableStateOf(IntSize.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember(imagePath) { mutableStateOf<ImageCropper.CropFrame?>(null) }
    var activeHandle by remember { mutableStateOf(ImageCropper.Handle.NONE) }

    val minSizePx = with(density) { 72.dp.toPx() }
    val touchRadiusPx = with(density) { 28.dp.toPx() }

    val viewWidth = viewSize.width.toFloat()
    val viewHeight = viewSize.height.toFloat()
    val bounds = remember(viewWidth, viewHeight, imageSize) {
        ImageCropper.displayBounds(viewWidth, viewHeight, imageSize.width, imageSize.height)
    }

    LaunchedEffect(imagePath) {
        val loaded = withContext(Dispatchers.IO) {
            val bitmap = ImageStore.decodeForDisplay(imagePath, maxDimension = 2048)
            val size = ImageStore.readBounds(imagePath)
            bitmap to size
        }
        imageBitmap = loaded.first?.asImageBitmap()
        imageSize = loaded.second?.let { IntSize(it.first, it.second) } ?: IntSize.Zero
    }

    // 容器和图片尺寸都就绪后给一个默认框：稍微内缩，让用户看得见边框位置
    LaunchedEffect(bounds, minSizePx) {
        if (bounds.width > 0f && bounds.height > 0f) {
            frame = ImageCropper.clampFrame(
                ImageCropper.CropFrame(
                    left = bounds.left + bounds.width * 0.04f,
                    top = bounds.top + bounds.height * 0.04f,
                    right = bounds.right - bounds.width * 0.04f,
                    bottom = bounds.bottom - bounds.height * 0.04f
                ),
                bounds,
                minSizePx
            )
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    text = "拖动四角或边框调整范围，框内拖动可整体移动",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(16.dp)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { viewSize = it }
                ) {
                    val current = imageBitmap
                    val currentFrame = frame
                    if (current == null || currentFrame == null) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = Color.White
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // key 里刻意不放 frame：拖动过程中 frame 每帧都变，
                                // 放进去会让手势检测不断重启，拖动直接断掉。
                                .pointerInput(viewWidth, viewHeight, imageSize) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            activeHandle = ImageCropper.hitTest(
                                                x = offset.x,
                                                y = offset.y,
                                                frame = frame ?: ImageCropper.CropFrame(0f, 0f, 0f, 0f),
                                                radius = touchRadiusPx
                                            )
                                        },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            val handle = activeHandle
                                            val base = frame
                                            if (handle != ImageCropper.Handle.NONE && base != null) {
                                                frame = ImageCropper.applyDrag(
                                                    frame = base,
                                                    handle = handle,
                                                    dragX = drag.x,
                                                    dragY = drag.y,
                                                    bounds = bounds,
                                                    minSize = minSizePx
                                                )
                                            }
                                        },
                                        onDragEnd = { activeHandle = ImageCropper.Handle.NONE },
                                        onDragCancel = { activeHandle = ImageCropper.Handle.NONE }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = current,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                            Canvas(Modifier.fillMaxSize()) {
                                val box = frame ?: return@Canvas
                                val shade = Color.Black.copy(alpha = 0.6f)

                                // 框外压暗：四个矩形拼出中间那块亮区
                                drawRect(shade, Offset(0f, 0f), Size(size.width, box.top))
                                drawRect(
                                    shade,
                                    Offset(0f, box.bottom),
                                    Size(size.width, size.height - box.bottom)
                                )
                                drawRect(shade, Offset(0f, box.top), Size(box.left, box.height))
                                drawRect(
                                    shade,
                                    Offset(box.right, box.top),
                                    Size(size.width - box.right, box.height)
                                )

                                drawRect(
                                    color = Color.White,
                                    topLeft = Offset(box.left, box.top),
                                    size = Size(box.width, box.height),
                                    style = Stroke(width = 2.dp.toPx())
                                )

                                // 四角角标，让把手位置一眼可见
                                val arm = 20.dp.toPx()
                                val stroke = 4.dp.toPx()
                                val corners = listOf(
                                    Triple(Offset(box.left, box.top), 1f, 1f),
                                    Triple(Offset(box.right, box.top), -1f, 1f),
                                    Triple(Offset(box.left, box.bottom), 1f, -1f),
                                    Triple(Offset(box.right, box.bottom), -1f, -1f)
                                )
                                corners.forEach { (origin, sx, sy) ->
                                    drawLine(
                                        color = Color.White,
                                        start = origin,
                                        end = Offset(origin.x + arm * sx, origin.y),
                                        strokeWidth = stroke
                                    )
                                    drawLine(
                                        color = Color.White,
                                        start = origin,
                                        end = Offset(origin.x, origin.y + arm * sy),
                                        strokeWidth = stroke
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCancel) {
                        Text(cancelLabel, color = Color.White)
                    }

                    TextButton(
                        onClick = {
                            if (bounds.width > 0f && bounds.height > 0f) {
                                frame = ImageCropper.clampFrame(bounds, bounds, minSizePx)
                            }
                        }
                    ) {
                        Text("全选", color = Color.White)
                    }

                    Button(
                        onClick = {
                            val box = frame ?: return@Button
                            val rect = ImageCropper.toImageRect(
                                frame = box,
                                viewWidth = viewWidth,
                                viewHeight = viewHeight,
                                imageWidth = imageSize.width,
                                imageHeight = imageSize.height
                            )
                            if (rect != null) onConfirm(rect)
                        },
                        enabled = frame != null && imageSize.width > 0
                    ) {
                        Text("确定")
                    }
                }
            }
        }
    }
}

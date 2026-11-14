package com.mistake.analyzer.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地图片展示。
 *
 * 错题图片都存在应用私有目录、数量有限，因此直接按路径解码即可，
 * 不引入额外的图片加载库；解码结果按路径缓存，避免重复读取磁盘。
 *
 * 解码时按 2 的幂降采样：全尺寸解码一张 4000×3000 的照片要约 48MB，
 * 而这里通常只是个 100dp 见方的缩略图。
 */
@Composable
fun LocalImage(
    path: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(path) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeFile(path, sampledOptions(path))?.asImageBitmap()
            }.getOrNull()
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

/** 让解码结果不超过 1024 像素长边，缩略图完全够用。 */
private fun sampledOptions(path: String): BitmapFactory.Options {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)

    var sample = 1
    var longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / 2 >= 1024) {
        longest /= 2
        sample *= 2
    }
    return BitmapFactory.Options().apply { inSampleSize = sample }
}

package com.easynbt.editor.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.easynbt.editor.data.ItemIconRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 显示一个物品的原版像素图标。
 *
 * 用最近邻插值（FilterQuality.None）放大，保留 Minecraft 像素风，避免糊成一团。
 * 加载在 IO 线程进行，结果缓存于 [ItemIconRegistry]。
 */
@Composable
fun ItemIcon(
    itemId: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val name = itemId?.let { ItemIconRegistry.fileName(it) } ?: "unknown.png"
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null, key1 = name
    ) {
        value = withContext(Dispatchers.IO) {
            ItemIconRegistry.load(context, name)?.asImageBitmap()
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.None
        )
    } else {
        Box(modifier)
    }
}

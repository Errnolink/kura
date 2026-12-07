package com.kura.sorter.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File

@Composable
fun BlurredThumb(path: String, modifier: Modifier = Modifier, radius: Dp = 18.dp) {
    val ctx = LocalContext.current
    Box(modifier) {
        AsyncImage(
            model = ImageRequest.Builder(ctx)
                .data(File(path))
                .size(48)
                .memoryCacheKey("blur48:$path")
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().blur(radius)
        )
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.22f)))
    }
}

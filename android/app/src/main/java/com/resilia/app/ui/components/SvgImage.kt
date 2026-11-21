package com.resilia.app.ui.components

import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest

private val svgDecoderFactory = SvgDecoder.Factory()

@Composable
internal fun SvgImage(@RawRes resourceId: Int, modifier: Modifier, colorFilter: ColorFilter? = null) {
    val context = LocalContext.current
    val request = remember(context, resourceId) {
        ImageRequest.Builder(context)
            .data(resourceId)
            .decoderFactory(svgDecoderFactory)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.FillBounds,
        colorFilter = colorFilter,
    )
}

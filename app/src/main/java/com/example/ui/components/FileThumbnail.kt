package com.example.ui.components

import android.content.Context
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.example.R
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.ui.theme.LocalSenseiPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight shared ImageLoader with capped memory cache (8%), disk cache (24 MB), and VideoFrameDecoder.
 */
object SenseiImageLoader {
    private const val MAX_DISK_CACHE_BYTES = 24L * 1024L * 1024L

    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        val appContext = context.applicationContext
        return instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(appContext)
                .components {
                    add(VideoFrameDecoder.Factory())
                }
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.08)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("coil_cache"))
                        .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                        .build()
                }
                .crossfade(false)
                .build()
                .also { instance = it }
        }
    }
}

private object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(120)

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun put(packageName: String, bitmap: ImageBitmap) {
        cache.put(packageName, bitmap)
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
) {
    val palette = LocalSenseiPalette.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -200f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_shift",
    )
    val base = palette.subtleFill
    val highlight = if (palette.isDark) base.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.72f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(shift, 0f),
                    end = Offset(shift + 220f, 120f),
                )
            ),
    )
}

@Composable
fun FileThumbnail(
    file: FileEntry,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val catColor = palette.colorFor(file.category)
    val supportsPreview = file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(catColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        if (supportsPreview) {
            val context = LocalContext.current
            val imageLoader = remember(context) { SenseiImageLoader.get(context) }
            val request = remember(file.uriString, file.category) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(file.uriString))
                    .size(112, 112)
                    .apply {
                        if (file.category == FileCategory.VIDEOS) {
                            videoFrameMillis(1000L)
                        }
                    }
                    .build()
            }
            val painter = rememberAsyncImagePainter(
                model = request,
                imageLoader = imageLoader,
            )
            when (painter.state) {
                is AsyncImagePainter.State.Success -> {
                    Image(
                        painter = painter,
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (file.category == FileCategory.VIDEOS) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xAA000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
                is AsyncImagePainter.State.Loading -> {
                    ShimmerBox(modifier = Modifier.fillMaxSize(), cornerRadius = 11.dp)
                }
                else -> {
                    Icon(
                        imageVector = categoryIcon(file.category),
                        contentDescription = stringResource(R.string.cd_file_category_icon),
                        tint = catColor,
                        modifier = Modifier.size(size * 0.5f),
                    )
                }
            }
        } else {
            Icon(
                imageVector = categoryIcon(file.category),
                contentDescription = stringResource(R.string.cd_file_category_icon),
                tint = catColor,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

@Composable
fun AppIconThumbnail(
    packageName: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalSenseiPalette.current
    var bitmap by remember(packageName) { mutableStateOf(AppIconCache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val d: Drawable = context.packageManager.getApplicationIcon(packageName)
                    d.toBitmap(width = 96, height = 96).asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconCache.put(packageName, loaded)
                bitmap = loaded
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.subtleFill),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = packageName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = SenseiIcons.Android,
                contentDescription = packageName,
                tint = palette.apps,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

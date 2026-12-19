package com.photosweep.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Уменьшенные копии снимков: в памяти держим последние, грузим в несколько потоков. */
object Thumbs {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(6)

    fun cached(key: String): Bitmap? = cache.get(key)

    suspend fun load(resolver: ContentResolver, m: Media, side: Int): Bitmap? {
        val key = "${m.id}:$side"
        cache.get(key)?.let { return it }
        return withContext(io) {
            val b = if (side <= 512 || m.video) Gallery.thumbnail(resolver, m, side) else decode(resolver, m, side)
            b?.also { cache.put(key, it) }
        }
    }

    /** Крупный снимок целиком, с учётом поворота из EXIF. */
    private fun decode(resolver: ContentResolver, m: Media, side: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, m.uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val k = minOf(1.0, side.toDouble() / maxOf(w, h))
            decoder.setTargetSize(maxOf(1, (w * k).toInt()), maxOf(1, (h * k).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull() ?: Gallery.thumbnail(resolver, m, side)
}

@Composable
fun MediaImage(m: Media, modifier: Modifier = Modifier, side: Int = 300, crop: Boolean = true) {
    val resolver = LocalContext.current.contentResolver
    // Крупный снимок: сразу показываем маленькую копию, затем подменяем чёткой.
    // Пока грузится нужный размер, показываем любую уже готовую копию: сначала самую крупную.
    val image by produceState(
        listOf(side, 3072, 2048, 1600, 300).firstNotNullOfOrNull { Thumbs.cached("${m.id}:$it") }?.asImageBitmap(), m.id, side,
    ) {
        if (Thumbs.cached("${m.id}:$side") != null) return@produceState
        if (side > 300 && value == null) value = Thumbs.load(resolver, m, 300)?.asImageBitmap()
        Thumbs.load(resolver, m, side)?.asImageBitmap()?.let { value = it }
    }
    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        if (crop) Box(Modifier.fillMaxSize().background(P.secondary.copy(alpha = 0.15f)))
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap, null, Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
        } else if (!crop) {
            CircularProgressIndicator(color = P.clay)
        }
    }
}

/** Квадратик в сетке. */
@Composable
fun Tile(m: Media, modifier: Modifier = Modifier, marked: Boolean = false, best: Boolean = false) {
    Box(
        modifier.aspectRatio(1f).semantics {
            contentDescription = if (m.video) t("Видео") else t("Фото")
            stateDescription = if (marked) t("Отмечено на удаление") else ""
        },
    ) {
        MediaImage(m, Modifier.fillMaxSize())
        if (marked) {
            Box(Modifier.fillMaxSize().background(Color.Red.copy(alpha = 0.35f)))
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).background(Color.Red, CircleShape).padding(4.dp),
            ) { Icon(Icons.Filled.Delete, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
        if (best) {
            Box(
                Modifier.align(Alignment.TopStart).padding(5.dp)
                    .background(Color(0xFFFFD60A), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, null, tint = Color.Black, modifier = Modifier.padding(end = 2.dp).size(13.dp))
                    Text(t("Лучший"), color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else if (m.favorite) {
            Icon(
                Icons.Filled.Favorite, null, tint = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp),
            )
        }
        if (m.video) {
            Text(
                durationText(m.duration), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
            )
        }
    }
}

/** Снимок на весь экран: двумя пальцами или двойным касанием можно приблизить. */
@Composable
fun ZoomImage(m: Media, modifier: Modifier = Modifier) {
    var scale by remember { mutableFloatStateOf(1f) }
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    MediaImage(
        m, side = if (scale > 1.3f) 3072 else 2048, crop = false,
        modifier = modifier
            .pointerInput(m.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    val mx = (scale - 1f) * size.width / 2f
                    val my = (scale - 1f) * size.height / 2f
                    if (scale > 1f) { dx = (dx + pan.x).coerceIn(-mx, mx); dy = (dy + pan.y).coerceIn(-my, my) } else { dx = 0f; dy = 0f }
                }
            }
            .pointerInput(m.id) {
                detectTapGestures(onDoubleTap = { p ->
                    if (scale > 1.01f) { scale = 1f; dx = 0f; dy = 0f }
                    else {
                        scale = 2.5f
                        val mx = 1.5f * size.width / 2f
                        val my = 1.5f * size.height / 2f
                        dx = ((p.x - size.width / 2f) * -1.5f).coerceIn(-mx, mx)
                        dy = ((p.y - size.height / 2f) * -1.5f).coerceIn(-my, my)
                    }
                })
            }
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = dx; translationY = dy },
    )
}

@Composable
fun VideoPlayer(m: Media, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            VideoView(context).apply {
                val controls = MediaController(context)
                controls.setAnchorView(this)
                setMediaController(controls)
                setVideoURI(m.uri)
                setOnPreparedListener { start() }
            }
        },
        onRelease = { it.stopPlayback() },
    )
}

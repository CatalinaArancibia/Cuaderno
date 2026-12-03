package cl.catalina.cuaderno.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.Cover
import cl.catalina.cuaderno.data.CoverPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Portada de un cuaderno: color con patrón dibujado en código, o imagen propia.
 * Siempre lleva un "lomo" más oscuro a la izquierda para que parezca un cuaderno.
 */
@Composable
fun NotebookCover(cover: Cover, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp)
    Box(modifier.shadow(4.dp, shape).clip(shape)) {
        val image = cover.imageFile?.let { rememberCoverBitmap(it) }
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Canvas(Modifier.fillMaxSize()) {
            if (image == null) {
                drawRect(Color(cover.color))
                drawPattern(cover.pattern)
            }
            // Lomo
            val spine = size.width * 0.08f
            drawRect(Color.Black.copy(alpha = 0.22f), size = Size(spine, size.height))
            drawRect(Color.White.copy(alpha = 0.18f), topLeft = Offset(spine, 0f), size = Size(1.dp.toPx(), size.height))
        }
    }
}

private fun DrawScope.drawPattern(pattern: CoverPattern) {
    val ink = Color.White.copy(alpha = 0.22f)
    val step = size.width / 9f
    clipRect {
        when (pattern) {
            CoverPattern.NONE -> {}
            CoverPattern.STRIPES -> {
                var x = -size.height
                while (x < size.width) {
                    drawLine(ink, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = step * 0.35f)
                    x += step
                }
            }
            CoverPattern.DOTS -> {
                var y = step / 2
                var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) step / 2 else step
                    while (x < size.width) {
                        drawCircle(ink, step * 0.14f, Offset(x, y))
                        x += step
                    }
                    y += step * 0.85f
                    row++
                }
            }
            CoverPattern.GRID -> {
                var x = 0f
                while (x < size.width) { drawLine(ink, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()); x += step }
                var y = 0f
                while (y < size.height) { drawLine(ink, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()); y += step }
            }
            CoverPattern.WAVES -> {
                var y = step
                while (y < size.height + step) {
                    val path = Path()
                    var x = 0f
                    path.moveTo(0f, y)
                    while (x <= size.width) {
                        path.lineTo(x, y + sin(x / size.width * 4 * PI).toFloat() * step * 0.3f)
                        x += 4f
                    }
                    drawPath(path, ink, style = Stroke(1.5.dp.toPx()))
                    y += step * 1.2f
                }
            }
        }
    }
}

/** Caché pequeña en memoria de portadas ya decodificadas (para que la grilla se desplace fluida). */
private object CoverBitmapCache {
    val cache = LruCache<String, ImageBitmap>(40)
}

@Composable
private fun rememberCoverBitmap(fileName: String): ImageBitmap? {
    val app = LocalContext.current.applicationContext as CuadernoApplication
    val bitmap by produceState(CoverBitmapCache.cache.get(fileName), fileName) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val file = app.repository.files.coverFile(fileName)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            var sample = 1
            while (max(opts.outWidth, opts.outHeight) / (sample * 2) >= 500) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
                ?.also { CoverBitmapCache.cache.put(fileName, it) }
        }
    }
    return bitmap
}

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
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import cl.catalina.cuaderno.ui.theme.GlassShadow
import cl.catalina.cuaderno.ui.theme.Palette
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.glassShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Shadows
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.Cover
import cl.catalina.cuaderno.data.CoverPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Portada de un cuaderno (.notebook-card del diseño): degradado a 145° del color (o la imagen
 * propia llenando la tapa), adorno según el diseño, lomo de 14 dp con relieve encima,
 * esquinas izquierdas de 4 dp y derechas de 16 dp, y la sombra triple cálida ([shadow]).
 * Los adornos se miden en proporción al ancho (el diseño usa tarjetas de ~208 dp).
 */
@Composable
fun NotebookCover(cover: Cover, modifier: Modifier = Modifier, shadow: GlassShadow = Shadows.notebook) {
    val shape = RoundedCornerShape(
        topStart = Radii.coverSpine, bottomStart = Radii.coverSpine,
        topEnd = Radii.coverEdge, bottomEnd = Radii.coverEdge,
    )
    Box(modifier.glassShadow(shape, shadow).clip(shape)) {
        val image = cover.imageFile?.let { rememberCoverBitmap(it) }
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Canvas(Modifier.fillMaxSize()) {
            if (cover.imageFile == null) {
                drawCoverBase(Color(cover.color), cover.pattern)
                drawPattern(cover.pattern)
            } else if (image == null) {
                drawRect(Palette.surfaceContainerLowest)
            }
            drawSpine()
        }
    }
}

/** Fondo: degradado de 145° del color a una versión más oscura (como .cover-purple/-navy). */
private fun DrawScope.drawCoverBase(color: Color, pattern: CoverPattern) {
    if (pattern == CoverPattern.LINEN) {
        // .linen-texture: color liso con hilos claros horizontales y oscuros verticales cada 4 dp.
        drawRect(color)
        val step = 4.dp.toPx()
        val w = 1.dp.toPx()
        var y = 0f
        while (y < size.height) { drawRect(Color.White.copy(alpha = 0.04f), Offset(0f, y), Size(size.width, w)); y += step }
        var x = 0f
        while (x < size.width) { drawRect(Color.Black.copy(alpha = 0.04f), Offset(x, 0f), Size(w, size.height)); x += step }
        return
    }
    val dark = lerp(color, Color.Black, 0.27f)
    // 145° en CSS: desde arriba a la izquierda hacia abajo a la derecha (algo más vertical que 135°).
    val rad = Math.toRadians(145.0 - 90.0)
    val len = size.width * kotlin.math.abs(cos(rad)).toFloat() + size.height * kotlin.math.abs(sin(rad)).toFloat()
    val cx = size.width / 2f
    val cy = size.height / 2f
    val dx = (cos(rad) * len / 2).toFloat()
    val dy = (sin(rad) * len / 2).toFloat()
    drawRect(Brush.linearGradient(listOf(color, dark), start = Offset(cx - dx, cy - dy), end = Offset(cx + dx, cy + dy)))
}

/** .notebook-spine: degradado de 4 paradas y sombra interior en su borde derecho. */
private fun DrawScope.drawSpine() {
    val w = Sizes.coverSpine.toPx()
    drawRect(
        Brush.horizontalGradient(
            0f to Color.White.copy(alpha = 0.18f),
            0.55f to Color.Black.copy(alpha = 0.14f),
            0.75f to Color.White.copy(alpha = 0.20f),
            1f to Color.Black.copy(alpha = 0.20f),
            endX = w,
        ),
        size = Size(w, size.height),
    )
    // box-shadow: inset -1px 0 3px rgba(0,0,0,.18)
    val inset = 3.dp.toPx()
    drawRect(
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startX = w - inset, endX = w - 1.dp.toPx()),
        topLeft = Offset(w - inset, 0f), size = Size(inset, size.height),
    )
    drawRect(Color.Black.copy(alpha = 0.18f), topLeft = Offset(w - 1.dp.toPx(), 0f), size = Size(1.dp.toPx(), size.height))
}

/** Estrella del sticker (viewBox 24 × 24 del diseño). */
private val starPoints = floatArrayOf(
    12f, 2.5f, 14.4f, 8.6f, 20.9f, 9.1f, 15.9f, 13.3f, 17.5f, 19.7f,
    12f, 16.2f, 6.5f, 19.7f, 8.1f, 13.3f, 3.1f, 9.1f, 9.6f, 8.6f,
)

/** Adornos de los diseños de Stitch, en proporción al ancho de la tarjeta del diseño (208). */
private fun DrawScope.drawDesign(pattern: CoverPattern) {
    val u = size.width / 208f
    when (pattern) {
        CoverPattern.LABEL -> {
            // inset-x-7 top-12 h-14, rounded-sm, borde blanco 15 %, relleno blanco 5 %.
            val tl = Offset(28f * u, 48f * u)
            val sz = Size(size.width - 56f * u, 56f * u)
            val r = CornerRadius(4f * u)
            drawRoundRect(Color.White.copy(alpha = 0.05f), tl, sz, r)
            drawRoundRect(Color.White.copy(alpha = 0.15f), tl, sz, r, style = Stroke(1.dp.toPx()))
        }
        CoverPattern.LINEN -> {
            // Faja crema: inset-x-0 bottom-8 h-9, light-surface al 85 %, bordes blancos al 40 %.
            val h = 36f * u
            val top = size.height - 32f * u - h
            drawRect(Palette.surface.copy(alpha = 0.85f), Offset(0f, top), Size(size.width, h))
            drawRect(Color.White.copy(alpha = 0.40f), Offset(0f, top), Size(size.width, 1.dp.toPx()))
            drawRect(Color.White.copy(alpha = 0.40f), Offset(0f, top + h - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }
        CoverPattern.LINE -> {
            // inset-x-8 top-10 h-0.5, blanco 20 %, redondeada.
            drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(32f * u, 40f * u), Size(size.width - 64f * u, 2f * u), CornerRadius(1f * u))
        }
        CoverPattern.STAR -> {
            // Sticker: círculo de 40 en bottom-5 right-5, girado -6°, papel al 95 %, borde blanco 80 %.
            val d = 40f * u
            val center = Offset(size.width - 20f * u - d / 2, size.height - 20f * u - d / 2)
            drawCircle(Color.Black.copy(alpha = 0.10f), d / 2 + 0.5f * u, center + Offset(0f, 1f * u))
            drawCircle(Palette.warmPaper.copy(alpha = 0.95f), d / 2, center)
            drawCircle(Color.White.copy(alpha = 0.80f), d / 2 - 0.5f, center, style = Stroke(1.dp.toPx()))
            rotate(-6f, center) {
                val s = 20f * u / 24f
                val path = Path()
                for (i in 0 until starPoints.size / 2) {
                    val x = center.x + (starPoints[2 * i] - 12f) * s
                    val y = center.y + (starPoints[2 * i + 1] - 12f) * s
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, Palette.inkYellow)
                drawPath(path, Palette.bookmarkTerracotta, style = Stroke(1.2f * s, join = StrokeJoin.Round))
            }
        }
        else -> {}
    }
}

private fun DrawScope.drawPattern(pattern: CoverPattern) {
    if (!pattern.classic) { drawDesign(pattern); return }
    val ink = Color.White.copy(alpha = 0.22f)
    val step = size.width / 9f
    clipRect {
        when (pattern) {
            CoverPattern.NONE -> {}
            CoverPattern.LABEL, CoverPattern.LINEN, CoverPattern.LINE, CoverPattern.STAR -> {}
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
    // key(fileName): produceState recuerda su valor SIN clave, así que al cambiar de portada se
    // quedaba con la imagen anterior (y el "ya está cargada" impedía leer la nueva).
    val bitmap by key(fileName) { produceState(CoverBitmapCache.cache.get(fileName), fileName) {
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
    } }
    return bitmap
}

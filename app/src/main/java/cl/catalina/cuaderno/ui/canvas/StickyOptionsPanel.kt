package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.StickyRenderer
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.StickyNoteElement
import cl.catalina.cuaderno.ink.model.StickyShape
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.GlassSlider
import cl.catalina.cuaderno.ui.theme.Palette
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import kotlin.math.roundToInt

/**
 * Panel del post-it (se abre al elegir la herramienta): forma, tamaño con que se crea, colores
 * (pasteles y arcoíris) y favoritos. Tocar la página deja el post-it; para moverlo o cambiar su
 * tamaño después, se toca con el lazo (se selecciona junto con lo escrito encima).
 */
@Composable
fun StickyOptionsPanel(
    tools: ToolState,
    onShape: (StickyShape) -> Unit,
    onSizeChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    onAddFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Cuaderno.colors
    val style = tools.sticky
    GlassPanel("panel-postit", modifier.width(288.dp).semantics { contentDescription = "Opciones: Post-it" }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.m)) {
            Text("Post-it", style = MaterialTheme.typography.titleMedium, color = c.ink)
            Spacer(Modifier.height(Spacing.s))
            Text("Forma", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            Spacer(Modifier.height(Spacing.xs))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (shape in StickyShape.entries) {
                    val selected = shape == tools.stickyShape
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable(role = Role.Button, onClickLabel = shape.label) { onShape(shape) }
                            .padding(Spacing.xs),
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .background(
                                    if (selected) Palette.surfaceContainerLowest.copy(alpha = 0.75f) else Color.Transparent,
                                    RoundedCornerShape(Radii.small),
                                )
                                .border(
                                    if (selected) 2.dp else Sizes.border,
                                    if (selected) c.ink else Palette.inkLine(0.12f),
                                    RoundedCornerShape(Radii.small),
                                ),
                            contentAlignment = Alignment.Center,
                        ) { StickyPreview(shape, style.color, Modifier.size(36.dp)) }
                        Spacer(Modifier.height(Spacing.xs))
                        Text(shape.label, style = MaterialTheme.typography.labelSmall, color = if (selected) c.ink else c.inkMuted)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.m))

            ValueRow("Tamaño", "${style.width.roundToInt()} pt")
            GlassSlider(style.width, onSizeChange, ToolDefaults.stickySizeRange, contentDescription = "Tamaño del post-it")
            Spacer(Modifier.height(Spacing.s))

            Text("Colores", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            ColorChoices(emptyList(), style.color, onColorChange)
            Spacer(Modifier.height(Spacing.s))

            Box(Modifier.fillMaxWidth().height(Sizes.border).background(c.divider))
            Spacer(Modifier.height(Spacing.s))
            Text("Favoritos", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                tools.favorites.forEachIndexed { slot, col ->
                    FavoriteDot(
                        color = Color(col),
                        selected = (col and 0xFFFFFF) == (style.color and 0xFFFFFF),
                        description = "Favorito ${slot + 1} (mantén presionado para guardar aquí el color actual)",
                        onClick = { onColorChange(col) },
                        onLongClick = { onPinFavorite(slot) },
                    )
                }
                Box(
                    Modifier.size(Sizes.touch).clickable(role = Role.Button, onClickLabel = "Añadir favorito", onClick = onAddFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(ShelfDims.swatch).border(Sizes.border, Palette.inkLine(0.20f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { SymbolIcon(Sym.add, "Añadir el color actual a favoritos", size = 15.dp, tint = c.inkMuted) }
                }
            }
            Spacer(Modifier.height(Spacing.s))
            Text(
                "Toca la página para dejar un post-it y escribe encima con el lápiz. Para moverlo, agrandarlo o achicarlo, tócalo con el lazo: se selecciona junto con lo que escribiste encima.",
                style = MaterialTheme.typography.bodySmall,
                color = c.inkMuted,
            )
        }
    }
}

/** Dibuja la forma del post-it con el mismo renderizador de la página. */
@Composable
private fun StickyPreview(shape: StickyShape, color: Int, modifier: Modifier) {
    val paint = androidx.compose.runtime.remember { android.graphics.Paint() }
    Canvas(modifier) {
        val w = size.width
        val h = if (shape == StickyShape.RECTANGLE) w / shape.aspect else size.height
        val note = StickyNoteElement(shape, 0f, (size.height - h) / 2f, w, h, color)
        StickyRenderer.draw(drawContext.canvas.nativeCanvas, note, paint)
    }
}

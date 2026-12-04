package cl.catalina.cuaderno.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Interruptor del diseño (reemplaza al Switch de Material): pastilla fina de 36 × 22 dp, gris
 * translúcida apagada y del color de acento encendida, con un botón blanco de 18 dp que se
 * desliza en 140 ms. El área táctil es de 44 dp.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = Cuaderno.colors
    val off = if (c.isDark) Color.White.copy(alpha = 0.16f) else Palette.inkLine(0.12f)
    val track by animateColorAsState(if (checked) c.accent else off, Motion.stateChange(), label = "pista")
    val knobX by animateDpAsState(if (checked) TRACK_W - KNOB - PAD * 2 else 0.dp, Motion.stateChange(), label = "botón")
    Box(
        modifier
            .size(width = TRACK_W + 8.dp, height = Sizes.touch)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(TRACK_W, TRACK_H)
                .background(if (enabled) track else track.copy(alpha = track.alpha * 0.5f), RoundedCornerShape(TRACK_H / 2))
                .border(Sizes.border, Color.White.copy(alpha = if (c.isDark) 0.10f else 0.45f), RoundedCornerShape(TRACK_H / 2))
                .padding(PAD),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = knobX)
                    .size(KNOB)
                    .shadow(2.dp, CircleShape, ambientColor = Palette.warmShadow(0.3f), spotColor = Palette.warmShadow(0.3f))
                    .background(Color.White, CircleShape),
            )
        }
    }
}

private val TRACK_W = 36.dp
private val TRACK_H = 22.dp
private val KNOB = 18.dp
private val PAD = 2.dp

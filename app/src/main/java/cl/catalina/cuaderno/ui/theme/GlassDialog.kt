package cl.catalina.cuaderno.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** En qué parte del diálogo está un [DialogButton]: define su estilo. */
enum class DialogSlot { NONE, CONFIRM, DISMISS }

val LocalDialogSlot = compositionLocalOf { DialogSlot.NONE }

/**
 * Diálogo de vidrio con los mismos parámetros que el AlertDialog de Material 3 (para reemplazarlo
 * sin reescribir cada diálogo). En Android 12+ desenfoca la ventana de atrás con el desenfoque
 * nativo del sistema (si el equipo lo permite); si no, el vidrio es más opaco.
 * Los botones de [confirmButton] se ven como botón principal oscuro y los de [dismissButton]
 * como píldora de vidrio (usar [DialogButton]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val c = Cuaderno.colors
        val blur = rememberWindowBlur()
        Column(
            modifier
                .widthIn(min = 280.dp, max = 560.dp)
                .glass(RoundedCornerShape(Radii.dialog), strong = !blur, elevation = Shadows.popover)
                .padding(Spacing.l),
        ) {
            CompositionLocalProvider(LocalContentColor provides c.ink) {
                if (icon != null) {
                    Box(Modifier.align(Alignment.CenterHorizontally)) { icon() }
                    Spacer(Modifier.height(Spacing.m))
                }
                if (title != null) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                    Spacer(Modifier.height(Spacing.m))
                }
                if (text != null) {
                    Box(Modifier.weight(1f, fill = false)) {
                        CompositionLocalProvider(LocalContentColor provides c.inkMuted) {
                            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                        }
                    }
                    Spacer(Modifier.height(Spacing.l))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (dismissButton != null) CompositionLocalProvider(LocalDialogSlot provides DialogSlot.DISMISS) { dismissButton() }
                    CompositionLocalProvider(LocalDialogSlot provides DialogSlot.CONFIRM) { confirmButton() }
                }
            }
        }
    }
}

/**
 * Activa el desenfoque nativo detrás de la ventana del diálogo (Android 12+). Devuelve true si
 * quedó activo. Hay que llamarlo dentro del contenido de un Dialog.
 */
@Composable
fun rememberWindowBlur(): Boolean {
    val view = LocalView.current
    val radius = with(LocalDensity.current) { Sizes.blur.roundToPx() }
    val window = (view.parent as? DialogWindowProvider)?.window
    val enabled = remember(view) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            view.context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }
    DisposableEffect(window, enabled) {
        if (window != null) {
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = radius }
                window.setDimAmount(0.12f)
            } else {
                window.setDimAmount(0.32f)
            }
        }
        onDispose { }
    }
    return enabled
}

/**
 * Botón de diálogo: principal oscuro en confirmButton, píldora de vidrio en dismissButton y botón
 * de texto en cualquier otro lugar. Reemplaza a TextButton dentro de los diálogos.
 */
@Composable
fun DialogButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Cuaderno.colors
    when (LocalDialogSlot.current) {
        DialogSlot.NONE -> TextButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
        DialogSlot.CONFIRM -> PillRow(
            modifier.clip(CircleShape).background(if (enabled) c.primarySolid else c.inkFaint),
            if (enabled) c.onPrimarySolid else c.onPrimarySolid.copy(alpha = 0.7f), enabled, onClick, content,
        )
        DialogSlot.DISMISS -> PillRow(
            modifier.glass(CircleShape, elevation = Shadows.none),
            if (enabled) c.ink else c.inkFaint, enabled, onClick, content,
        )
    }
}

@Composable
private fun PillRow(
    modifier: Modifier,
    color: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = Sizes.touch)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l - Spacing.xs),
    ) {
        CompositionLocalProvider(LocalContentColor provides color, LocalDialogSlot provides DialogSlot.NONE) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
        }
    }
}

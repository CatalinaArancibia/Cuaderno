package cl.catalina.cuaderno.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.DialogButton
import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon

/**
 * Aviso tras reiniciar la tablet: el controlador táctil de la TCL TAB A1 Plus solo entra en su
 * modo rápido (lápiz sin demora tras la palma o el dedo) cuando se toca con el lápiz dentro de
 * una nota de TCL Notas, y el modo dura hasta el siguiente reinicio. La app no puede activarlo
 * por su cuenta (es código cerrado del fabricante), así que lo recuerda una vez por arranque.
 *
 * El arranque se identifica con Settings.Global.BOOT_COUNT (sube en cada encendido).
 */
object StylusModeReminder {
    const val TCL_NOTES = "com.tcl.ai.note.hd"
    private const val PREFS = "interfaz"
    private const val KEY_ENABLED = "avisoLapiz"
    private const val KEY_BOOT = "avisoLapizArranque"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** Intent para abrir TCL Notas, o null si no está instalada (o no es visible). */
    fun launchIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(TCL_NOTES)

    /**
     * ¿Es un equipo TCL? El truco solo tiene sentido con el controlador táctil de TCL. En la
     * TCL TAB A1 Plus, fabricante y marca son "TCL" (getprop ro.product.manufacturer / brand).
     */
    fun isTclDevice(): Boolean =
        listOf(android.os.Build.MANUFACTURER, android.os.Build.BRAND)
            .any { it.orEmpty().contains("tcl", ignoreCase = true) }

    fun shouldShow(context: Context): Boolean {
        if (!isEnabled(context) || !isTclDevice() || launchIntent(context) == null) return false
        val boot = bootCount(context)
        return boot >= 0 && prefs(context).getInt(KEY_BOOT, -1) != boot
    }

    /** No vuelve a avisar hasta el próximo reinicio. */
    fun markShown(context: Context) {
        prefs(context).edit().putInt(KEY_BOOT, bootCount(context)).apply()
    }
}

/** Muestra el aviso una vez por arranque, si corresponde. Va en la raíz de la app. */
@Composable
fun StylusModeReminderDialog() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(StylusModeReminder.shouldShow(context)) }
    // Espera a que termine la bienvenida (el diálogo es otra ventana y quedaría encima del gato).
    val splashShowing by SplashOverlay.showing.collectAsState()
    if (!visible || splashShowing) return
    fun close() {
        StylusModeReminder.markShown(context)
        visible = false
    }
    GlassDialog(
        onDismissRequest = { close() },
        icon = { SymbolIcon(Sym.stylus, null, tint = Cuaderno.colors.accent) },
        title = { Text("¿Reiniciaste la tablet?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(
                    "Para que el lápiz responda al instante con la palma apoyada, abre una nota en " +
                        "TCL Notas, toca cualquier botón con el lápiz (no hace falta rayar) y vuelve a Cuaderno. " +
                        "Dura hasta el próximo reinicio.",
                )
                DialogButton(onClick = {
                    StylusModeReminder.setEnabled(context, false)
                    close()
                }) { Text("No volver a mostrar") }
            }
        },
        dismissButton = { DialogButton(onClick = { close() }) { Text("Ahora no") } },
        confirmButton = {
            DialogButton(onClick = {
                StylusModeReminder.launchIntent(context)?.let { context.startActivity(it) }
                close()
            }) { Text("Abrir TCL Notas") }
        },
    )
}

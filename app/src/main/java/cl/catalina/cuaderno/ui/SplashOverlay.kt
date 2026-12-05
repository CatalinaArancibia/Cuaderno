package cl.catalina.cuaderno.ui

import android.app.Activity
import android.graphics.drawable.Animatable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import cl.catalina.cuaderno.R
import kotlin.math.min

/**
 * Pantalla de bienvenida propia: fondo blanco y la cabeza del gato asomando desde el borde
 * inferior de la pantalla (res/drawable/splash_animado.xml, generado desde el Lottie de
 * docs/splash). El splash del sistema (Android 12+) solo puede poner un ícono chico en el centro,
 * así que ese queda en blanco y sin ícono, y esta capa toma el relevo sin que se note.
 *
 * Solo en un arranque en frío. Tocar la pantalla la cierra antes.
 */
object SplashOverlay {
    /** Lo que dura la animación (DURACION_MS en docs/splash/lottie2avd.py). */
    private const val PLAY_MS = 1500L
    private const val FADE_MS = 250L
    /** Ancho del dibujo respecto del lado corto de la pantalla (en el Lottie, la cabeza ocupa ~2/3). */
    private const val WIDTH_FRACTION = 0.68f

    fun attach(activity: Activity, parent: FrameLayout) {
        val drawable = ContextCompat.getDrawable(activity, R.drawable.splash_animado) ?: return
        val layer = FrameLayout(activity).apply {
            setBackgroundColor(ContextCompat.getColor(activity, R.color.splash_fondo))
            isClickable = true
        }
        val metrics = activity.resources.displayMetrics
        val width = (min(metrics.widthPixels, metrics.heightPixels) * WIDTH_FRACTION).toInt()
        val image = ImageView(activity).apply {
            setImageDrawable(drawable)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_END
        }
        layer.addView(image, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        parent.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        var closing = false
        fun close() {
            if (closing) return
            closing = true
            layer.animate().alpha(0f).setDuration(FADE_MS).withEndAction { parent.removeView(layer) }.start()
        }
        layer.setOnClickListener { close() }
        // La animación parte cuando la capa ya se ve (al abrir, el splash del sistema la tapa
        // hasta el primer cuadro; si partiera antes, la subida del gato no se vería).
        layer.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                layer.viewTreeObserver.removeOnPreDrawListener(this)
                layer.post {
                    (drawable as? Animatable)?.start()
                    layer.postDelayed({ close() }, PLAY_MS)
                }
                return true
            }
        })
    }
}

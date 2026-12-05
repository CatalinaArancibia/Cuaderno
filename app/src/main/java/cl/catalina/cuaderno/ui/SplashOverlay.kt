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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    /**
     * Lo que dura la animación completa, a la velocidad original del Lottie (frames 11–77 a
     * 25 fps = 2640 ms; lo imprime docs/splash/lottie2avd.py al convertir).
     */
    private const val PLAY_MS = 2640L
    private const val FADE_MS = 250L
    /** Ancho del dibujo respecto del lado corto de la pantalla (en el Lottie, la cabeza ocupa ~2/3). */
    private const val WIDTH_FRACTION = 0.68f
    /** Ancho del lápiz (res/drawable/splash_lapiz.xml) respecto del lado corto de la pantalla. */
    private const val PENCIL_FRACTION = 0.4f

    private val _showing = MutableStateFlow(false)
    /** true mientras la bienvenida está en pantalla (los avisos esperan a que termine). */
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    fun attach(activity: Activity, parent: FrameLayout) {
        // Si la actividad se destruye con la bienvenida a medias, que no deje los avisos esperando.
        parent.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {}
            override fun onViewDetachedFromWindow(v: android.view.View) { _showing.value = false }
        })
        val drawable = ContextCompat.getDrawable(activity, R.drawable.splash_animado) ?: return
        val pencil = ContextCompat.getDrawable(activity, R.drawable.splash_lapiz)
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
        // Arriba, centrado en el espacio libre sobre el gato: el lápiz que escribe (el gato lo
        // sigue con los ojos; la sincronía está en INICIO_MS de docs/splash/pencil2avd.py).
        if (pencil != null) {
            val side = (min(metrics.widthPixels, metrics.heightPixels) * PENCIL_FRACTION).toInt()
            val catHeight = width * drawable.intrinsicHeight / drawable.intrinsicWidth.coerceAtLeast(1)
            val top = ((metrics.heightPixels - catHeight - side) / 2).coerceAtLeast(0)
            val pencilView = ImageView(activity).apply { setImageDrawable(pencil) }
            layer.addView(pencilView, FrameLayout.LayoutParams(side, side, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = top })
        }
        parent.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        _showing.value = true
        var closing = false
        fun close() {
            if (closing) return
            closing = true
            layer.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                parent.removeView(layer)
                _showing.value = false
            }.start()
        }
        layer.setOnClickListener { close() }
        // La animación parte cuando la capa ya se ve (al abrir, el splash del sistema la tapa
        // hasta el primer cuadro; si partiera antes, la subida del gato no se vería).
        layer.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                layer.viewTreeObserver.removeOnPreDrawListener(this)
                layer.post {
                    (drawable as? Animatable)?.start()
                    (pencil as? Animatable)?.start()
                    layer.postDelayed({ close() }, PLAY_MS)
                }
                return true
            }
        })
    }
}

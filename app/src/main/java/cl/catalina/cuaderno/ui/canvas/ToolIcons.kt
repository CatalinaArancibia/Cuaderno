package cl.catalina.cuaderno.ui.canvas

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.model.InkTool

/**
 * Íconos dibujados en código (vectores de 24×24), para no agregar la librería grande
 * material-icons-extended. Las herramientas se dibujan verticales y se giran 45°.
 */
object ToolIcons {

    private fun icon(name: String, rotate: Float, vararg paths: String, evenOdd: Boolean = false): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        b.addGroup(rotate = rotate, pivotX = 12f, pivotY = 12f)
        for (p in paths) {
            b.addPath(
                pathData = addPathNodes(p),
                fill = SolidColor(Color.Black),
                pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            )
        }
        b.clearGroup()
        return b.build()
    }

    val Ballpoint = icon(
        "Ballpoint", 45f,
        "M10.6,2h2.8v13.5l-1.4,6l-1.4,-6z",
        "M13.4,4h1.1v6h-1.1z",
    )

    val Fountain = icon(
        "Fountain", 45f,
        "M10,1.5h4v4h-4z",
        "M12,22.5L8,14.5V9.5l2,-2.5h4l2,2.5v5zM11.7,13.2h0.6v7.5h-0.6zM11,11.5a1,1 0 1,0 2,0a1,1 0 1,0 -2,0z",
        evenOdd = true,
    )

    val Pencil = icon(
        "Pencil", 45f,
        "M9.5,1.5h5v2h-5z",
        "M9.5,4.2h5v11.3h-5z",
        "M9.5,16.2h5l-2.5,6z",
    )

    val Highlighter = icon(
        "Highlighter", 45f,
        "M8,1.5h8v10.5h-8z",
        "M9,12.7h6v3h-6z",
        "M10,16.4h4v3l-4,2.2z",
    )

    val Line = icon(
        "Line", 45f,
        "M11.1,4h1.8v16h-1.8z",
        "M12,1.5a2.2,2.2 0 1,0 0.01,0z",
        "M12,18.1a2.2,2.2 0 1,0 0.01,0z",
    )

    /** Letra "T": herramienta de texto con teclado. */
    val Text = icon("Text", 0f, "M5,4h14v3.2h-5.4V20h-3.2V7.2H5z")

    /** Marco con montaña y sol: insertar imagen. */
    val Image = icon(
        "Image", 0f,
        "M3,5h18v14H3zM5,7v10h14V7z",
        "M6,16l4,-5l3,3.6l2,-2.2l3,3.6z",
        "M14.5,9.5a1.5,1.5 0 1,0 3,0a1.5,1.5 0 1,0 -3,0z",
        evenOdd = true,
    )

    val Lasso = icon(
        "Lasso", -15f,
        "M12,3c5,0 9,2.7 9,6s-4,6 -9,6s-9,-2.7 -9,-6s4,-6 9,-6zM12,5c-3.9,0 -7,1.8 -7,4s3.1,4 7,4s7,-1.8 7,-4s-3.1,-4 -7,-4z",
        "M6.4,13.3l1.7,0.9l-1.4,2.8l2.2,3.5l-1.7,1l-2.9,-4.5z",
        evenOdd = true,
    )

    val Eraser = icon(
        "Eraser", 45f,
        "M8,2.5h8v11h-8z",
        "M8,14.5h8v5.5a1.5,1.5 0 0,1 -1.5,1.5h-5a1.5,1.5 0 0,1 -1.5,-1.5z",
    )

    /** Cinta adhesiva: una tira con rayas. */
    val Tape = icon(
        "Tape", -20f,
        "M2.5,8h19v8h-19z M7,9.5h1.2l-2.6,5H4.4z M12.2,9.5h1.2l-2.6,5H9.6z M17.4,9.5h1.2l-2.6,5h-1.2z",
        evenOdd = true,
    )

    /** Puntero láser: un lápiz con un punto brillante. */
    val Laser = icon(
        "Laser", 45f,
        "M10.8,10h2.4v12.5h-2.4z",
        "M12,3.2a2.6,2.6 0 1,0 0.01,0z",
        "M11.4,0h1.2v1.6h-1.2z M16.2,5.2h1.6v1.2h-1.6z M6.2,5.2h1.6v1.2H6.2z",
    )

    /** Regla con marcas. */
    val Ruler = icon(
        "Ruler", 45f,
        "M8.5,1h7v22h-7z M8.5,4h3.5v1h-3.5z M8.5,7h2.2v1h-2.2z M8.5,10h3.5v1h-3.5z M8.5,13h2.2v1h-2.2z M8.5,16h3.5v1h-3.5z M8.5,19h2.2v1h-2.2z",
        evenOdd = true,
    )

    /** Lupa. */
    val Magnifier = icon(
        "Magnifier", 0f,
        "M10,3a7,7 0 1,0 0.01,0z M10,5.2a4.8,4.8 0 1,1 -0.01,0z",
        "M14.6,16.2l1.6,-1.6l5.6,5.6l-1.6,1.6z",
        evenOdd = true,
    )

    val Undo = icon(
        "Undo", 0f,
        "M12.5,8c-2.65,0 -5.05,0.99 -6.9,2.6L2,7v9h9l-3.62,-3.62c1.39,-1.16 3.16,-1.88 5.12,-1.88 3.54,0 6.55,2.31 7.6,5.5l2.37,-0.78C21.08,11.03 17.15,8 12.5,8z",
    )

    val Redo = icon(
        "Redo", 0f,
        "M18.4,10.6C16.55,8.99 14.15,8 11.5,8c-4.65,0 -8.58,3.03 -9.96,7.22L3.9,16c1.05,-3.19 4.05,-5.5 7.6,-5.5 1.95,0 3.73,0.72 5.12,1.88L13,16h9V7l-3.6,3.6z",
    )

    fun forTool(tool: InkTool): ImageVector = when (tool) {
        InkTool.BALLPOINT -> Ballpoint
        InkTool.FOUNTAIN -> Fountain
        InkTool.PENCIL -> Pencil
        InkTool.HIGHLIGHTER -> Highlighter
    }
}

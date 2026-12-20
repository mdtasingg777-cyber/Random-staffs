package io.nexora.optix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
fun Glyph(name: String, ink: Color = LocalContentColor.current) {
    Canvas(Modifier.size(22.dp)) {
        val k = size.width / 24
        val stroke = Stroke(1.7f * k)
        fun p(x: Int, y: Int) = Offset(x * k, y * k)
        fun line(x: Int, y: Int, u: Int, v: Int) =
            drawLine(ink, p(x, y), p(u, v), stroke.width, StrokeCap.Round)
        fun circle(x: Int, y: Int, r: Int) = drawCircle(ink, r * k, p(x, y), style = stroke)
        fun rect(x: Int, y: Int, w: Int, h: Int) =
            drawRoundRect(ink, p(x, y), Size(w * k, h * k), CornerRadius(k * 2), stroke)
        when (name) {
            "Camera" -> {
                rect(2, 6, 20, 15)
                circle(12, 13, 4)
                line(8, 3, 16, 3)
            }
            "Auto Frame" -> {
                for (i in listOf(2, 22)) for (j in listOf(2, 22)) {
                    line(i, j, if (i == 2) 8 else 16, j)
                    line(i, j, i, if (j == 2) 8 else 16)
                }
                line(4, 12, 20, 12)
            }
            "Pose Coach" -> {
                circle(12, 4, 2)
                line(12, 8, 12, 14)
                line(5, 8, 19, 8)
                line(12, 14, 8, 22)
                line(12, 14, 16, 22)
            }
            "Film Lab" -> {
                rect(3, 3, 18, 18)
                line(7, 3, 7, 21)
                line(17, 3, 17, 21)
                for (y in listOf(8, 13, 18)) {
                    line(3, y, 7, y)
                    line(17, y, 21, y)
                }
            }
            "Library" -> {
                rect(5, 3, 17, 16)
                line(2, 7, 2, 22)
                line(2, 22, 18, 22)
                circle(10, 8, 1)
                line(6, 17, 14, 10)
                line(14, 10, 21, 16)
            }
            "Grid" -> {
                rect(2, 2, 20, 20)
                for (i in listOf(9, 15)) {
                    line(2, i, 22, i)
                    line(i, 2, i, 22)
                }
            }
            "Timer" -> {
                circle(12, 14, 8)
                line(10, 2, 14, 2)
                line(12, 14, 15, 10)
            }
            "Flash" -> {
                line(14, 2, 4, 14)
                line(4, 14, 11, 14)
                line(11, 14, 10, 22)
                line(10, 22, 20, 10)
                line(20, 10, 13, 10)
                line(13, 10, 14, 2)
            }
            "Controls" -> {
                for ((y, x) in listOf(6 to 8, 12 to 16, 18 to 10)) {
                    line(2, y, x - 2, y)
                    line(x + 2, y, 22, y)
                    circle(x, y, 2)
                }
            }
            "Flip" -> {
                drawArc(ink, 190f, 155f, false, p(2, 2), Size(20 * k, 20 * k), style = stroke)
                drawArc(ink, 10f, 155f, false, p(2, 2), Size(20 * k, 20 * k), style = stroke)
                line(22, 9, 22, 4)
                line(22, 9, 17, 9)
                line(2, 15, 2, 20)
                line(2, 15, 7, 15)
            }
        }
    }
}

@Composable
fun Tool(name: String, selected: Boolean = false, enabled: Boolean = true, action: () -> Unit) {
    IconButton(
        action,
        Modifier.semantics {
            contentDescription = name
            stateDescription = if (selected) "Active" else ""
        },
        enabled = enabled,
    ) {
        Glyph(name, if (selected) cyan else LocalContentColor.current)
    }
}

data class Boundary(val x: Float = .5f, val y: Float = .5f, val scale: Float = .8f)

@Composable
fun CustomFrame(b: Boundary) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            cyan,
            Offset(size.width * (1 - b.scale) * b.x, size.height * (1 - b.scale) * b.y),
            size * b.scale,
            style = Stroke(4f),
        )
    }
    Text("Custom reference · full photo retained", color = cyan)
}

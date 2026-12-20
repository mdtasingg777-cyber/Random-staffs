package io.nexora.optix

import kotlin.math.*

data class Guide(
    val x: Float,
    val y: Float,
    val size: Float,
    val score: Int,
    val strength: Float,
    val advice: String,
)

fun interface SceneAnalysisEngine {
    fun evaluate(luma: IntArray): Guide?
}

class Framing : SceneAnalysisEngine {
    private var previous: Guide? = null

    override fun evaluate(luma: IntArray): Guide? {
        require(luma.size == 4096)
        var total = 0.0
        var sx = 0.0
        var sy = 0.0
        var second = 0.0
        for (y in 1..62) for (x in 1..62) {
            val i = y * 64 + x
            val edge = abs(luma[i - 1] - luma[i + 1]) + abs(luma[i - 64] - luma[i + 64])
            val w = max(0, edge - 24).toDouble().pow(2)
            val u = x / 63.0
            val v = y / 63.0
            total += w
            sx += w * u
            sy += w * v
            second += w * (u * u + v * v)
        }
        if (total < 50000) {
            previous = null
            return null
        }
        val x = (sx / total).toFloat()
        val y = (sy / total).toFloat()
        val spread = sqrt(max(0f, (second / total).toFloat() - x * x - y * y))
        val strength = (1 - spread * 2.25f).coerceIn(0f, 1f)
        if (strength < .12f) {
            previous = null
            return null
        }
        val size = (spread * 3 + .38f).coerceIn(.55f, .94f)
        fun anchor(v: Float) = if (v < .42f) 1 / 3f else if (v > .58f) 2 / 3f else .5f
        fun start(v: Float) = (v - size * anchor(v)).coerceIn(0f, 1f - size)
        val dx = x - anchor(x)
        val dy = y - anchor(y)
        val penalty =
            abs(dx) + abs(dy) + abs(spread - .20f) + max(0f, .13f - minOf(x, y, 1 - x, 1 - y))
        val tip =
            when {
                abs(dx) > .07 && abs(dx) > abs(dy) -> if (dx > 0) "Pan right" else "Pan left"
                abs(dy) > .07 -> if (dy > 0) "Tilt down" else "Tilt up"
                spread < .12 -> "Try moving closer"
                spread > .32 -> "Try stepping back"
                else -> "Hold steady"
            }
        val old = previous
        fun smooth(a: Float?, b: Float) = if (a == null) b else a * .72f + b * .28f
        return Guide(
                smooth(old?.x, start(x)),
                smooth(old?.y, start(y)),
                smooth(old?.size, size),
                (100 - penalty * 140).roundToInt().coerceIn(0, 100),
                strength,
                tip,
            )
            .also { previous = it }
    }
}

data class PoseGuide(val id: Int) {
    init {
        require(id in 0..215)
    }

    val stance = id / 36
    val left = (id / 6) % 6
    val right = id % 6
    val name = listOf("Standing", "Stride", "Casual", "Formal", "Wide stance", "Cross step")[stance]
    val feet = listOf(.12f, .28f, .18f, .06f, .36f, -.06f)[stance]

    fun hand(index: Int) = listOf(.59f, .47f, .34f, .24f, .14f, .04f)[index]

    fun cue(index: Int) =
        listOf("by hip", "at waist", "at chest", "at shoulder", "by head", "overhead")[index]
}

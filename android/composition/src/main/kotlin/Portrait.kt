package io.nexora.optix

import kotlin.math.*

data class Subject(
    val id: Int?,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val timestamp: Long,
) {
    init {
        require(left >= 0 && top >= 0 && left < right && top < bottom && right <= 1 && bottom <= 1)
    }

    fun fresh(now: Long) = now - timestamp in 0..900
}

class Portrait {
    private var last: Guide? = null

    fun suggest(subjects: List<Subject>, now: Long): Guide? {
        val faces = subjects.filter { it.fresh(now) }
        if (faces.isEmpty()) {
            last = null
            return null
        }
        val l = faces.minOf { it.left }
        val r = faces.maxOf { it.right }
        val t = faces.minOf { it.top }
        val b = faces.maxOf { it.bottom }
        val x = (l + r) / 2
        val y = (t + b) / 2
        val height = b - t
        val width = r - l
        val anchor =
            if (faces.size > 1) .5f
            else
                when {
                    x < .42f -> 1 / 3f
                    x > .58f -> 2 / 3f
                    else -> .5f
                }
        val dx = x - anchor
        val dy = y - .36f
        val clearance = minOf(l, t, 1 - r, 1 - b)
        val side = maxOf(.54f, width + .16f, height / .32f).coerceAtMost(1f)
        fun position(raw: Float, start: Float, end: Float) =
            raw.coerceIn(
                max(0f, end - side),
                min(start, 1 - side).coerceAtLeast(max(0f, end - side)),
            )
        val ax = position(x - anchor * side, l, r)
        val ay = position(y - .36f * side, t, b)
        val old = last
        fun smooth(a: Float?, v: Float) = if (a == null) v else a * .68f + v * .32f
        val s = maxOf(smooth(old?.size, side), width, height)
        val tx = smooth(old?.x, ax).coerceIn(max(0f, r - s), max(max(0f, r - s), min(l, 1 - s)))
        val ty = smooth(old?.y, ay).coerceIn(max(0f, b - s), max(max(0f, b - s), min(t, 1 - s)))
        val tip =
            when {
                clearance < .025f || height > .56f -> "Step back for edge clearance"
                abs(dy) > .085f -> if (dy < 0) "Tilt up" else "Tilt down"
                abs(dx) > .07f -> if (dx < 0) "Pan left" else "Pan right"
                height < .14f && width < .55f -> "Move closer"
                else -> "Hold steady"
            }
        val penalty = abs(dx) + abs(dy) + abs(height - .32f) * .65f + max(0f, .07f - clearance) * 3
        return Guide(tx, ty, s, (100 - penalty * 135).roundToInt().coerceIn(0, 100), 1f, tip).also {
            last = it
        }
    }
}

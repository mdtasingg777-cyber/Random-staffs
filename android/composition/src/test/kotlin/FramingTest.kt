package io.nexora.optix

import kotlin.test.*

class FramingTest {
    fun square(x: Int) = IntArray(4096) { if (it % 64 in x..x + 8 && it / 64 in 22..38) 220 else 5 }

    @Test
    fun empty() {
        assertNull(Framing().evaluate(IntArray(4096)))
    }

    @Test
    fun follows() {
        val f = Framing()
        val a = f.evaluate(square(4))!!
        val b = f.evaluate(square(46))!!
        assertTrue(b.x > a.x && b.x < Framing().evaluate(square(46))!!.x)
    }

    @Test
    fun limits() {
        val f = Framing()
        for (x in 0..55) {
            val g = f.evaluate(square(x))!!
            assertTrue(
                g.x >= 0 &&
                    g.y >= 0 &&
                    g.x + g.size <= 1.001 &&
                    g.y + g.size <= 1.001 &&
                    g.strength in 0f..1f &&
                    g.score in 0..100
            )
        }
    }

    @Test
    fun guides() {
        assertEquals(
            216,
            (0..215).map { PoseGuide(it).run { Triple(feet, left, right) } }.distinct().size,
        )
    }
}

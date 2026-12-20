package io.nexora.optix

import kotlin.test.*

class PortraitTest {
    val a = Subject(5, .02f, .1f, .17f, .3f, 500)

    @Test
    fun stale() {
        assertNull(Portrait().suggest(listOf(a), 1401))
    }

    @Test
    fun edges() {
        assertTrue(Portrait().suggest(listOf(a), 600)!!.advice.contains("clearance"))
    }

    @Test
    fun invalid() {
        assertFailsWith<IllegalArgumentException> { a.copy(left = -1f) }
    }

    @Test
    fun group() {
        val p = Portrait()
        p.suggest(listOf(a), 600)
        for (i in 0..75) {
            val b = a.copy(left = .08f + i * .01f, right = .23f + i * .01f)
            val g = p.suggest(listOf(a, b), 700)!!
            assertTrue(
                g.x <= a.left + .0001 &&
                    g.x + g.size >= b.right - .0001 &&
                    g.x + g.size <= 1.0001 &&
                    g.y + g.size <= 1.0001
            )
        }
    }
}

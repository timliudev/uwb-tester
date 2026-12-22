package com.example.uwbtest.presentation.screen.ranging

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.hypot

class RangeScaleTest {

    @Test
    fun `nextRangeM - grows to the smallest step that fits`() {
        assertThat(nextRangeM(5f, 5f)).isEqualTo(5f)
        assertThat(nextRangeM(5f, 5.01f)).isEqualTo(10f)
        assertThat(nextRangeM(5f, 8f)).isEqualTo(10f)
        assertThat(nextRangeM(5f, 30f)).isEqualTo(50f)
    }

    @Test
    fun `nextRangeM - holds the range while the distance hovers around a threshold`() {
        var range = 5f
        val seen = listOf(4.9f, 5.1f, 4.9f, 5.1f, 4.5f).map { d -> nextRangeM(range, d).also { range = it } }
        assertThat(seen).containsExactly(5f, 10f, 10f, 10f, 10f).inOrder()
    }

    @Test
    fun `nextRangeM - zooms back in once clearly inside the smaller range`() {
        assertThat(nextRangeM(10f, 4f)).isEqualTo(5f)
        assertThat(nextRangeM(50f, 9f)).isEqualTo(20f)
        assertThat(nextRangeM(50f, 0f)).isEqualTo(5f)
    }

    @Test
    fun `nextRangeM - is stable when reapplied to the same distance`() {
        for (current in listOf(5f, 10f, 20f, 50f, 100f)) {
            for (tenths in 0..1200) {
                val once = nextRangeM(current, tenths / 10f)
                assertThat(nextRangeM(once, tenths / 10f)).isEqualTo(once)
            }
        }
    }

    @Test
    fun `nextRangeM - clamps to the largest step`() {
        assertThat(nextRangeM(5f, 500f)).isEqualTo(100f)
    }

    @Test
    fun `ringRadiiM - outer ring equals the range`() {
        for (range in listOf(5f, 10f, 20f, 50f, 100f)) {
            assertThat(ringRadiiM(range).last()).isEqualTo(range)
        }
    }

    @Test
    fun `pixelsPerMetre - any point within range stays on the canvas`() {
        val half = 500f
        val scale = pixelsPerMetre(half, rangeM = 10f)
        for (az in -180..180 step 5) {
            for (el in -90..90 step 5) {
                val sp = toWorldPosition(10f, az.toFloat(), el.toFloat()).toScreenPoint(scale = scale)
                assertThat(hypot(sp.x, sp.y)).isAtMost(half)
            }
        }
    }
}

package com.example.uwbtest.presentation.screen.ranging

import kotlin.math.sqrt

/** Canvas ranges in metres; distances beyond the last step stay at the last step. */
private val RANGE_STEPS_M = floatArrayOf(5f, 10f, 20f, 50f, 100f)

/** Zoom back in only once the distance is this far inside the smaller range (anti-flicker). */
private const val SHRINK_MARGIN = 0.85f

/** Longest screen vector a unit world vector can project to: sqrt(3/2) for this isometric view. */
private val MAX_PROJECTION_STRETCH = sqrt(1.5f)

/** Leaves room for the peer dot and labels at the edge. */
private const val EDGE_FILL = 0.92f

val MIN_RANGE_M = RANGE_STEPS_M.first()

/** Range to draw given the range on screen now and the farthest distance to plot. */
fun nextRangeM(currentM: Float, distanceM: Float): Float {
    val fitting = stepFor(distanceM)
    if (fitting >= currentM) return fitting
    return minOf(stepFor(distanceM / SHRINK_MARGIN), currentM)
}

private fun stepFor(distanceM: Float): Float =
    RANGE_STEPS_M.firstOrNull { distanceM <= it } ?: RANGE_STEPS_M.last()

fun ringRadiiM(rangeM: Float): List<Float> = when (rangeM) {
    5f -> listOf(0.5f, 1f, 2f, 5f)
    10f -> listOf(1f, 2f, 5f, 10f)
    20f -> listOf(2f, 5f, 10f, 20f)
    50f -> listOf(5f, 10f, 20f, 50f)
    else -> listOf(0.1f, 0.2f, 0.5f, 1f).map { it * rangeM }
}

/** Scale at which every point within [rangeM] of the origin lands on a canvas of this half size. */
fun pixelsPerMetre(halfSizePx: Float, rangeM: Float): Float =
    halfSizePx * EDGE_FILL / (rangeM * MAX_PROJECTION_STRETCH)

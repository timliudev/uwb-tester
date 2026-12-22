package com.example.uwbtest.presentation.screen.ranging

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class WorldPosition(val x: Float, val y: Float, val z: Float)
data class ScreenPoint(val x: Float, val y: Float)

private val ISO_COS = cos(30.0 * PI / 180.0).toFloat()
private val ISO_SIN = sin(30.0 * PI / 180.0).toFloat()

fun toWorldPosition(
    distanceM: Float,
    azimuthDeg: Float,
    elevationDeg: Float? = null,
): WorldPosition {
    val az = azimuthDeg * PI.toFloat() / 180f
    val el = (elevationDeg ?: 0f) * PI.toFloat() / 180f
    return WorldPosition(
        x = distanceM * cos(el) * sin(az),
        y = distanceM * sin(el),
        z = distanceM * cos(el) * cos(az),
    )
}

/**
 * Isometric view from behind and above the local device: forward (+Z, out of the back of the
 * phone) goes up-right and right (+X, positive azimuth) goes down-right.
 *
 * World axes (X right, Y up, Z forward) are left-handed; the signs below keep right clockwise
 * from forward when seen from above, so the picture is not mirrored. A positive [rotationRad]
 * turns the scene clockwise, matching the sense of a screen rotation gesture.
 *
 * Screen Y grows downwards.
 */
fun WorldPosition.toScreenPoint(
    rotationRad: Float = 0f,
    scale: Float = 1f,
): ScreenPoint {
    val cosR = cos(rotationRad)
    val sinR = sin(rotationRad)
    val rx = (x * cosR + z * sinR)
    val rz = (z * cosR - x * sinR)
    return ScreenPoint(
        x = (rx + rz) * ISO_COS * scale,
        y = (rx - rz) * ISO_SIN * scale - y * scale,
    )
}

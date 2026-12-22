package com.example.uwbtest.presentation.screen.ranging

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import com.example.uwbtest.domain.model.RangingState
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val COLOR_X_AXIS = Color(0xFFEF5350)
private val COLOR_Y_AXIS = Color(0xFF66BB6A)
private val COLOR_Z_AXIS = Color(0xFF42A5F5)
private val COLOR_GRID = Color(0x33AAAAAA)
private val COLOR_DEVICE = Color(0xFF90CAF9)
private val COLOR_PEER = Color(0xFFFFD54F)
private const val TRAIL_SIZE = 15
private const val GRID_STEPS = 36

/**
 * Pre-computed ring segments in unit-space (scale=1, centred at origin).
 * Stored as flat [start, end, start, end, …] pairs for use with drawPoints(PointMode.Lines).
 */
private data class RingCache(
    val radiiM: List<Float>,
    val segmentsByRing: List<List<Offset>>,   // unit-space; apply *scale + (cx,cy) before drawing
    val labelPosByRing: List<Offset>,          // unit-space label positions
)

private fun buildRingCache(rotationRad: Float, radiiM: List<Float>): RingCache {
    val segments = radiiM.map { r ->
        buildList {
            repeat(GRID_STEPS) { i ->
                val a0 = i * 2 * Math.PI / GRID_STEPS
                val a1 = (i + 1) * 2 * Math.PI / GRID_STEPS
                val p0 = WorldPosition(r * sin(a0).toFloat(), 0f, r * cos(a0).toFloat())
                    .toScreenPoint(rotationRad, 1f)
                val p1 = WorldPosition(r * sin(a1).toFloat(), 0f, r * cos(a1).toFloat())
                    .toScreenPoint(rotationRad, 1f)
                add(Offset(p0.x, p0.y))
                add(Offset(p1.x, p1.y))
            }
        }
    }
    val labelPositions = radiiM.map { r ->
        val sp = WorldPosition(r * sin(Math.PI / 2).toFloat(), 0f, r * cos(Math.PI / 2).toFloat())
            .toScreenPoint(rotationRad, 1f)
        Offset(sp.x, sp.y)
    }
    return RingCache(radiiM, segments, labelPositions)
}

@Composable
fun UwbPositionCanvas(
    currentActive: RangingState.Active?,
    trail: List<RangingState.Active>,
    modifier: Modifier = Modifier,
) {
    var rotationRad by remember { mutableFloatStateOf(0f) }
    val labelPaint = remember {
        android.graphics.Paint().apply { textSize = 28f; isAntiAlias = true }
    }

    // Quantise to 2° buckets — cache only invalidates when rotation changes noticeably.
    val quantizedRot = remember(rotationRad) {
        ((rotationRad * 180f / Math.PI.toFloat()).roundToInt() / 2 * 2) *
            Math.PI.toFloat() / 180f
    }
    // Range follows the farthest point drawn (peer or trail), in hysteretic steps.
    val farthestM = (trail.takeLast(TRAIL_SIZE) + listOfNotNull(currentActive))
        .filter { it.azimuthDegrees != null }
        .maxOfOrNull { it.distanceMeters ?: 0f } ?: 0f
    var rangeM by remember { mutableFloatStateOf(MIN_RANGE_M) }
    LaunchedEffect(farthestM) { rangeM = nextRangeM(rangeM, farthestM) }

    val ringCache = remember(quantizedRot, rangeM) {
        buildRingCache(quantizedRot, ringRadiiM(rangeM))
    }

    Canvas(
        modifier = modifier
            // No fillMaxWidth(): aspectRatio alone takes the width when it fits and the
            // height otherwise (landscape).
            .aspectRatio(1f)
            .pointerInput(Unit) {
                // Two fingers only, so one-finger drags still scroll the parent panel.
                detectTwoFingerRotation { rotation ->
                    rotationRad = (rotationRad + (rotation * Math.PI / 180f).toFloat())
                        .mod(2f * Math.PI.toFloat())
                }
            },
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val scale = pixelsPerMetre(min(size.width, size.height) / 2f, rangeM)

        fun WorldPosition.toOffset(): Offset {
            val sp = toScreenPoint(rotationRad, scale)
            return Offset(cx + sp.x, cy + sp.y)
        }

        drawFloorGrid(ringCache, scale, cx, cy, labelPaint)
        drawAxes(rotationRad, rangeM, scale, cx, cy, labelPaint)

        // Trail
        trail.takeLast(TRAIL_SIZE).forEachIndexed { idx, entry ->
            val pos = toWorldPosition(
                entry.distanceMeters ?: return@forEachIndexed,
                entry.azimuthDegrees ?: return@forEachIndexed,
                entry.elevationDegrees,
            )
            val alpha = (idx + 1) / TRAIL_SIZE.toFloat() * 0.5f
            drawCircle(COLOR_PEER.copy(alpha = alpha), radius = 6f, center = pos.toOffset())
        }

        // Peer dot + label
        if (currentActive?.distanceMeters != null && currentActive.azimuthDegrees != null) {
            val pos = toWorldPosition(
                currentActive.distanceMeters,
                currentActive.azimuthDegrees,
                currentActive.elevationDegrees,
            )
            val peerOffset = pos.toOffset()
            drawCircle(COLOR_PEER, radius = 10f, center = peerOffset)
            drawCircle(COLOR_PEER.copy(alpha = 0.3f), radius = 20f, center = peerOffset, style = Stroke(2f))

            drawIntoCanvas { canvas ->
                labelPaint.color = android.graphics.Color.argb(204, 255, 213, 79)
                canvas.nativeCanvas.drawText(
                    "%.2fm".format(currentActive.distanceMeters),
                    peerOffset.x + 14f,
                    peerOffset.y - 14f,
                    labelPaint,
                )
            }
        }

        // Device at origin
        drawCircle(COLOR_DEVICE, radius = 10f, center = Offset(cx, cy))
        drawCircle(COLOR_DEVICE.copy(alpha = 0.3f), radius = 18f, center = Offset(cx, cy), style = Stroke(2f))
    }
}

/** Reports rotation in degrees; consumes pointer changes only while two or more fingers are down. */
private suspend fun PointerInputScope.detectTwoFingerRotation(onRotate: (Float) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } >= 2) {
                onRotate(event.calculateRotation())
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

private fun DrawScope.drawFloorGrid(
    cache: RingCache,
    scale: Float,
    cx: Float,
    cy: Float,
    paint: android.graphics.Paint,
) {
    drawIntoCanvas { canvas ->
        paint.color = android.graphics.Color.argb(128, 170, 170, 170)

        cache.segmentsByRing.forEachIndexed { i, segments ->
            // Scale and translate unit-space points to screen-space
            val screenPoints = segments.map { Offset(it.x * scale + cx, it.y * scale + cy) }
            drawPoints(screenPoints, PointMode.Lines, COLOR_GRID, strokeWidth = 1f)

            // Label
            val lp = cache.labelPosByRing[i]
            canvas.nativeCanvas.drawText(
                "${cache.radiiM[i]}m",
                lp.x * scale + cx + 4f,
                lp.y * scale + cy - 4f,
                paint,
            )
        }
    }
}

private fun DrawScope.drawAxes(
    rotationRad: Float,
    rangeM: Float,
    scale: Float,
    cx: Float,
    cy: Float,
    paint: android.graphics.Paint,
) {
    data class AxisDef(val end: WorldPosition, val color: Color, val label: String)

    val axes = listOf(
        AxisDef(WorldPosition(rangeM, 0f, 0f), COLOR_X_AXIS, "X"),
        AxisDef(WorldPosition(0f, rangeM, 0f), COLOR_Y_AXIS, "Y"),
        AxisDef(WorldPosition(0f, 0f, rangeM), COLOR_Z_AXIS, "Z"),
    )

    drawIntoCanvas { canvas ->
        axes.forEach { (end, color, label) ->
            val sp = end.toScreenPoint(rotationRad, scale)
            val endOffset = Offset(cx + sp.x, cy + sp.y)
            drawLine(color, Offset(cx, cy), endOffset, strokeWidth = 2f)
            drawCircle(color, radius = 4f, center = endOffset)
            paint.color = android.graphics.Color.argb(
                204,
                (color.red * 255).toInt(),
                (color.green * 255).toInt(),
                (color.blue * 255).toInt(),
            )
            canvas.nativeCanvas.drawText(label, endOffset.x + 6f, endOffset.y - 6f, paint)
        }
    }
}

package com.chmouel.liseur.reader.chrome

import com.chmouel.liseur.data.settings.CornerPosition

/** Axis-aligned rectangle in outer reader-box pixel coordinates. */
data class CornerRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
}

/** Computed four physical corner hitboxes plus any excluded badge rectangles. */
data class CornerLayout(
    val rects: Map<CornerPosition, CornerRect>,
    val exclusions: List<CornerRect> = emptyList(),
) {
    fun cornerAt(x: Float, y: Float): CornerPosition? {
        if (exclusions.any { it.contains(x, y) }) return null
        return CornerPosition.entries.firstOrNull { pos ->
            rects[pos]?.contains(x, y) == true
        }
    }
}

/**
 * Pure pixel-space geometry for the 4 physical viewport corner shortcut zones.
 *
 * All dimensions are expressed in pixels inside the reader viewport outer `Box`
 * (layout direction invariant: `TOP_LEFT` is always top-left, matching
 * `ReadingFooter` ADR-0037).
 */
object CornerZones {
    const val CORNER_FRACTION = 0.22f
    const val MAX_SIDE_DP = 84f
    const val MIN_SIDE_DP = 56f

    fun compute(
        widthPx: Float,
        heightPx: Float,
        density: Float,
        insetLeftPx: Float = 0f,
        insetTopPx: Float = 0f,
        insetRightPx: Float = 0f,
        bottomReservePx: Float = 0f,
        exclusions: List<CornerRect> = emptyList(),
    ): CornerLayout {
        if (widthPx <= 0f || heightPx <= 0f || density <= 0f) {
            return CornerLayout(emptyMap(), exclusions)
        }
        val safeLeft = insetLeftPx.coerceAtLeast(0f)
        val safeTop = insetTopPx.coerceAtLeast(0f)
        val safeRight = (widthPx - insetRightPx.coerceAtLeast(0f)).coerceAtLeast(safeLeft)
        val safeBottom = (heightPx - bottomReservePx.coerceAtLeast(0f)).coerceAtLeast(safeTop)
        val safeWidth = (safeRight - safeLeft).coerceAtLeast(0f)
        val safeHeight = (safeBottom - safeTop).coerceAtLeast(0f)
        if (safeWidth <= 0f || safeHeight <= 0f) {
            return CornerLayout(emptyMap(), exclusions)
        }

        val maxSidePx = MAX_SIDE_DP * density
        val minSidePx = MIN_SIDE_DP * density
        val desired = minOf(CORNER_FRACTION * minOf(safeWidth, safeHeight), maxSidePx)
            .coerceAtLeast(minSidePx)
        val sideY = minOf(desired, safeHeight * CORNER_FRACTION)
        val sideX = minOf(desired, safeWidth * 0.45f)

        val rects = mapOf(
            CornerPosition.TOP_LEFT to CornerRect(
                left = safeLeft,
                top = safeTop,
                right = safeLeft + sideX,
                bottom = safeTop + sideY,
            ),
            CornerPosition.TOP_RIGHT to CornerRect(
                left = safeRight - sideX,
                top = safeTop,
                right = safeRight,
                bottom = safeTop + sideY,
            ),
            CornerPosition.BOTTOM_LEFT to CornerRect(
                left = safeLeft,
                top = safeBottom - sideY,
                right = safeLeft + sideX,
                bottom = safeBottom,
            ),
            CornerPosition.BOTTOM_RIGHT to CornerRect(
                left = safeRight - sideX,
                top = safeBottom - sideY,
                right = safeRight,
                bottom = safeBottom,
            ),
        )
        return CornerLayout(rects, exclusions)
    }

    /**
     * Converts coordinates from `navigator.publicationView` local pixels into the
     * outer `Box` coordinate frame using each view's window coordinates.
     */
    fun pointInOuterBox(
        viewX: Float,
        viewY: Float,
        viewWindowX: Float,
        viewWindowY: Float,
        boxWindowX: Float,
        boxWindowY: Float,
    ): Pair<Float, Float> = (viewX + (viewWindowX - boxWindowX)) to (viewY + (viewWindowY - boxWindowY))
}

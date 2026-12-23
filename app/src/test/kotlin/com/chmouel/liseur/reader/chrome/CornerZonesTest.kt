package com.chmouel.liseur.reader.chrome

import com.chmouel.liseur.data.settings.CornerPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerZonesTest {

    @Test
    fun `computes physical corners bounded by 22 percent and 84dp with footer reserve and insets`() {
        val density = 2f // 1dp = 2px
        val layout = CornerZones.compute(
            widthPx = 1080f, // 540dp -> 22% = 118.8dp -> capped at 84dp (168px)
            heightPx = 2200f,
            density = density,
            insetLeftPx = 20f,
            insetTopPx = 40f,
            insetRightPx = 30f,
            bottomReservePx = 120f,
        )
        val tl = layout.rects.getValue(CornerPosition.TOP_LEFT)
        val tr = layout.rects.getValue(CornerPosition.TOP_RIGHT)
        val bl = layout.rects.getValue(CornerPosition.BOTTOM_LEFT)
        val br = layout.rects.getValue(CornerPosition.BOTTOM_RIGHT)

        assertEquals(CornerRect(20f, 40f, 188f, 208f), tl)
        assertEquals(CornerRect(882f, 40f, 1050f, 208f), tr)
        assertEquals(CornerRect(20f, 1912f, 188f, 2080f), bl)
        assertEquals(CornerRect(882f, 1912f, 1050f, 2080f), br)

        // Bottom corners terminate strictly above footer/player reserve.
        assertEquals(CornerPosition.BOTTOM_LEFT, layout.cornerAt(50f, 2000f))
        assertNull(layout.cornerAt(50f, 2100f))
    }

    @Test
    fun `compact split pane below 255dp caps corners to 44 percent of vertical height`() {
        val density = 1f
        val layout = CornerZones.compute(
            widthPx = 400f,
            heightPx = 200f, // 200dp < 255dp; 22% = 44dp (< 56dp floor!)
            density = density,
        )
        val tl = layout.rects.getValue(CornerPosition.TOP_LEFT)
        val bl = layout.rects.getValue(CornerPosition.BOTTOM_LEFT)
        assertEquals(44f, tl.bottom - tl.top, 0.01f)
        assertEquals(44f, bl.bottom - bl.top, 0.01f)
        assertTrue((tl.bottom - tl.top) + (bl.bottom - bl.top) <= 200f * 0.44f + 0.1f)
        assertTrue(tl.bottom < bl.top)
    }

    @Test
    fun `excludes Row(TranslatedPageMark, PageCredit) bounds in Top-Left while preserving rest of corner`() {
        val badge = CornerRect(0f, 0f, 96f, 44f)
        val layout = CornerZones.compute(
            widthPx = 800f,
            heightPx = 1200f,
            density = 1f,
            exclusions = listOf(badge),
        )
        assertNull(layout.cornerAt(40f, 20f))
        assertEquals(CornerPosition.TOP_LEFT, layout.cornerAt(100f, 60f))
    }

    @Test
    fun `pointInOuterBox maps publicationView point accurately into outer box frame`() {
        val (outerX, outerY) = CornerZones.pointInOuterBox(
            viewX = 12f,
            viewY = 18f,
            viewWindowX = 30f,
            viewWindowY = 60f,
            boxWindowX = 0f,
            boxWindowY = 20f,
        )
        assertEquals(42f, outerX, 0.01f)
        assertEquals(58f, outerY, 0.01f)
    }
}

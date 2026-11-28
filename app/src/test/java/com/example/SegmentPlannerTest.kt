package com.example

import com.example.model.AspectRatioPreset
import com.example.model.CropRect
import com.example.model.ResolutionPreset
import com.example.model.SegmentPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentPlannerTest {

    @Test
    fun fixed60sSplit_coversEdgeDurationsWithoutGapsOrOverlap() {
        val s5 = SegmentPlanner.planFixed60s(5_000L)
        assertEquals(1, s5.size)
        assertEquals(0L, s5[0].startMs)
        assertEquals(5_000L, s5[0].endMs)

        val s599 = SegmentPlanner.planFixed60s(59_900L)
        assertEquals(1, s599.size)
        assertEquals(59_900L, s599[0].endMs)

        val s60 = SegmentPlanner.planFixed60s(60_000L)
        assertEquals(1, s60.size)
        assertEquals(60_000L, s60[0].endMs)

        val s601 = SegmentPlanner.planFixed60s(60_100L)
        assertEquals(2, s601.size)
        assertEquals(60_000L, s601[0].endMs)
        assertEquals(60_000L, s601[1].startMs)
        assertEquals(60_100L, s601[1].endMs)

        val s10m = SegmentPlanner.planFixed60s(600_000L)
        assertEquals(10, s10m.size)
        for (i in 0 until s10m.lastIndex) {
            assertEquals(s10m[i].endMs, s10m[i + 1].startMs)
        }

        val s2h = SegmentPlanner.planFixed60s(7_200_000L)
        assertEquals(120, s2h.size)
        assertEquals(7_200_000L, s2h.last().endMs)
    }

    @Test
    fun manualMarkers_enforceMinimumGapAndSegmentRetention() {
        val duration = 30_000L
        assertFalse(SegmentPlanner.canInsertMarker(200L, duration, emptyList()))
        assertFalse(SegmentPlanner.canInsertMarker(29_700L, duration, emptyList()))
        assertTrue(SegmentPlanner.canInsertMarker(10_000L, duration, emptyList()))
        assertFalse(SegmentPlanner.canInsertMarker(10_300L, duration, listOf(10_000L)))

        val segments = SegmentPlanner.buildManualSegments(
            durationMs = duration,
            sortedMarkers = listOf(10_000L, 20_000L),
            removedIndices = setOf(1)
        )
        assertEquals(3, segments.size)
        assertTrue(segments[0].isRetained)
        assertFalse(segments[1].isRetained)
        assertTrue(segments[2].isRetained)
    }

    @Test
    fun outputDimensions_areAlwaysEvenAcrossAllAspectsAndResolutions() {
        AspectRatioPreset.entries.forEach { aspect ->
            ResolutionPreset.entries.forEach { res ->
                val dims = SegmentPlanner.computeOutputDimensions(
                    displayWidth = 1080,
                    displayHeight = 1920,
                    cropRect = CropRect(left = 0.05f, top = 0.1f, right = 0.05f, bottom = 0.1f),
                    aspectRatio = aspect,
                    resolution = res
                )
                assertEquals("Width must be even", 0, dims.width % 2)
                assertEquals("Height must be even", 0, dims.height % 2)
                assertTrue(dims.width >= 64)
                assertTrue(dims.height >= 64)
            }
        }
    }

    @Test
    fun fileSizeSplit_plansMultiplePartsAndValidBitrate() {
        val plan = SegmentPlanner.planFileSizeSplit(
            durationMs = 180_000L,
            sourceFileSizeBytes = 50L * 1024L * 1024L,
            sourceBitrateBps = 2_400_000L,
            maxMb = 16
        )
        assertTrue(plan.segments.size >= 4)
        assertEquals(0L, plan.segments.first().startMs)
        assertEquals(180_000L, plan.segments.last().endMs)
        assertTrue(plan.targetVideoBitrateBps >= SegmentPlanner.MIN_VIDEO_BITRATE_BPS)
    }
}

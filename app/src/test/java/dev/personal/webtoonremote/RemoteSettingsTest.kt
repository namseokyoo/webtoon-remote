package dev.personal.webtoonremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSettingsTest {
    @Test
    fun anUnsetTransparencyUsesTheDefaultWithoutChangingSavedFields() {
        val legacy = RemoteSettings(14, 75, 30, 60)
        assertEquals(38, legacy.transparencyPercent)
        assertEquals(0.62f, legacy.panelAlpha(), 0.0001f)
        assertEquals(legacy, legacy.normalized())
    }

    @Test
    fun transparencyClampsAndMapsLinearlyAcrossNewRange() {
        assertEquals(6, RemoteSettings(transparencyPercent = -1).normalized().transparencyPercent)
        assertEquals(70, RemoteSettings(transparencyPercent = 100).normalized().transparencyPercent)
        assertEquals(0.94f, RemoteSettings(transparencyPercent = -1).panelAlpha(), 0.0001f)
        for (percent in 6..70) {
            val saved = RemoteSettings(20, 100, 0, 100, percent)
            assertEquals(saved, saved.normalized())
            assertEquals((100 - percent) / 100f, saved.panelAlpha(), 0.0001f)
        }
    }

    @Test
    fun unsetSettingsUseExactMidpointDefaults() {
        val settings = RemoteSettings()
        assertEquals(11, settings.distancePercent)
        assertEquals(60, settings.intervalMs)
        assertEquals(50, settings.horizontalPercent)
        assertEquals(50, settings.verticalPercent)
        assertEquals(38, settings.transparencyPercent)
        assertEquals(settings, settings.normalized())
        assertEquals(2..20, RemoteSettings.DISTANCE_RANGE)
        assertEquals(20..100, RemoteSettings.INTERVAL_RANGE)
        assertEquals(6..70, RemoteSettings.TRANSPARENCY_RANGE)
        for ((value, range) in listOf(
            settings.distancePercent to RemoteSettings.DISTANCE_RANGE,
            settings.intervalMs to RemoteSettings.INTERVAL_RANGE,
            settings.transparencyPercent to RemoteSettings.TRANSPARENCY_RANGE,
        )) assertEquals(value - range.first, range.last - value)
    }

    @Test
    fun outOfRangeValuesClampIndependently() {
        assertEquals(RemoteSettings(2, 100, 0, 100, 6), RemoteSettings(-1, 2000, -3, 200, -1).normalized())
        assertEquals(RemoteSettings(20, 20, 100, 0, 70), RemoteSettings(100, 0, 120, -10, 100).normalized())
        assertEquals(RemoteSettings(20, 100, 30, 60, 35), RemoteSettings(22, 530, 30, 60, 35).normalized())
    }

    @Test
    fun tapDistanceMapsToUsableHeightAndClampsInput() {
        assertEquals(110f, RemoteSettings().distancePixels(1000, false), 0.001f)
        assertEquals(20f, RemoteSettings(distancePercent = -10).distancePixels(1000, false), 0.001f)
        assertEquals(200f, RemoteSettings(distancePercent = 90).distancePixels(1000, false), 0.001f)
        assertEquals(0f, RemoteSettings().distancePixels(-1, false), 0f)
    }

    @Test
    fun repeatingUsesMicroStepsAndPreservesDistancesBelowTheCap() {
        assertEquals(50f, RemoteSettings(distancePercent = 20).distancePixels(1000, true), 0.001f)
        assertEquals(20f, RemoteSettings(distancePercent = 2).distancePixels(1000, true), 0.001f)
    }

    @Test
    fun everyAllowedIntervalLeavesTimeAfterGesture() {
        for (interval in 20..100) {
            val settings = RemoteSettings(intervalMs = interval)
            assertEquals(interval, settings.normalized().intervalMs)
            val duration = settings.gestureDurationMs()
            assertTrue(duration in 12L..80L)
            assertTrue(interval - duration in 8L..20L)
        }
        assertEquals(12L, RemoteSettings(intervalMs = Int.MIN_VALUE).gestureDurationMs())
        assertEquals(40L, RemoteSettings(intervalMs = 60).gestureDurationMs())
        assertEquals(80L, RemoteSettings(intervalMs = Int.MAX_VALUE).gestureDurationMs())
    }

    @Test
    fun preferredValuesAndArbitrarySupportedIntervalsKeepSavedPositions() {
        for (interval in listOf(20, 21, 60, 61, 90, 99, 100)) {
            val saved = RemoteSettings(11, interval, 20, 80, 38)
            assertEquals(saved, saved.normalized())
        }
    }

    @Test
    fun defaultPositionIsCenteredOnBothAxes() {
        val settings = RemoteSettings()
        assertEquals(PanelPlacement(468, 940, 64, 120), place(settings.horizontalPercent, settings.verticalPercent))
    }

    @Test
    fun extremePositionsRemainInsideAllMargins() {
        assertEquals(PanelPlacement(12, 12, 64, 120), place(-20, -10))
        assertEquals(PanelPlacement(924, 1868, 64, 120), place(200, 150))
    }

    @Test
    fun nonzeroSafeOriginIsIncludedInBothAxes() {
        assertEquals(
            PanelPlacement(418, 540, 64, 120),
            PanelGeometry.place(100, 200, 800, 1000, 64, 120, 50, 50, 12)
        )
    }

    @Test
    fun tinyBoundsShrinkPanelWithoutCrossingSafeEdges() {
        assertEquals(
            PanelPlacement(30, 40, 10, 8),
            PanelGeometry.place(30, 40, 40, 48, 64, 120, 100, 100, 12)
        )
        assertEquals(
            PanelPlacement(12, 10, 64, 120),
            PanelGeometry.place(10, 10, 78, 130, 64, 120, 50, 50, 12)
        )
    }

    @Test
    fun emptySafeRectangleProducesNoOversizedWindow() {
        assertEquals(
            PanelPlacement(10, 20, 0, 0),
            PanelGeometry.place(10, 20, 10, 20, 64, 120, 100, 100, 12)
        )
    }

    @Test
    fun realDisplayPositionsRoundTripUsingTheSameSafeArea() {
        val area = PanelGeometry.area(30, 80, 1010, 1910, 64, 120, 12)
        for (horizontal in 0..100) for (vertical in 0..100) {
            val bounds = area.place(horizontal, vertical)
            assertEquals(PanelPercentages(horizontal, vertical),
                area.percentages(bounds.x, bounds.y, PanelPercentages(50, 50)))
        }
    }

    @Test
    fun draggedCoordinatesAreClampedWithTheSameSizeAndMargin() {
        val area = PanelGeometry.area(100, 200, 800, 1000, 64, 120, 12)
        assertEquals(area.place(0, 100), area.clamp(-1000, 2000))
        assertEquals(area.place(100, 0), area.clamp(4000, -3000))
        assertEquals(PanelPercentages(100, 0), area.percentages(4000, -3000, PanelPercentages(50, 50)))
    }

    @Test
    fun percentagesPreserveAnAxisWithNoRoomAndSmallRangesRoundToTheSamePixel() {
        val narrow = PanelGeometry.area(10, 30, 74, 170, 64, 120, 3)
        for (percent in 0..100) {
            val position = narrow.place(61, percent)
            val recovered = narrow.percentages(position.x, position.y, PanelPercentages(61, 50))
            assertEquals(61, recovered.horizontal)
            assertEquals(position, narrow.place(recovered.horizontal, recovered.vertical))
        }
    }

    private fun place(horizontal: Int, vertical: Int): PanelPlacement =
        PanelGeometry.place(0, 0, 1000, 2000, 64, 120, horizontal, vertical, 12)
}

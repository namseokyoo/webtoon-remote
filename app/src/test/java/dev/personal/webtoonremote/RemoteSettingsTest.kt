package dev.personal.webtoonremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSettingsTest {
    @Test
    fun transparencyDefaultsForExistingSettingsAndMapsToAlpha() {
        val legacy = RemoteSettings(24, 500, 30, 60)
        assertEquals(12, legacy.transparencyPercent)
        assertEquals(0.88f, legacy.panelAlpha(), 0.0001f)
        assertEquals(24, legacy.normalized().distancePercent)
        assertEquals(500, legacy.normalized().intervalMs)
        assertEquals(30, legacy.normalized().horizontalPercent)
        assertEquals(60, legacy.normalized().verticalPercent)
    }

    @Test
    fun transparencyClampsAndBothExtremesRemainVisible() {
        assertEquals(0, RemoteSettings(transparencyPercent = -1).normalized().transparencyPercent)
        assertEquals(70, RemoteSettings(transparencyPercent = 100).normalized().transparencyPercent)
        assertEquals(1f, RemoteSettings(transparencyPercent = -1).panelAlpha(), 0f)
        assertEquals(0.3f, RemoteSettings(transparencyPercent = 100).panelAlpha(), 0.0001f)
    }

    @Test
    fun everyTransparencyValueMapsLinearlyWithoutChangingOtherSettings() {
        for (percent in 0..70) {
            val settings = RemoteSettings(40, 120, 0, 100, percent).normalized()
            assertEquals((100 - percent) / 100f, settings.panelAlpha(), 0.0001f)
            assertEquals(RemoteSettings(40, 120, 0, 100, percent), settings)
        }
    }

    @Test
    fun defaultsPreserveLegacyTapIntervalAndRightCenterPosition() {
        val settings = RemoteSettings()
        assertEquals(18, settings.distancePercent)
        assertEquals(380, settings.intervalMs)
        assertEquals(100, settings.horizontalPercent)
        assertEquals(50, settings.verticalPercent)
        assertEquals(settings, settings.normalized())
    }

    @Test
    fun outOfRangeValuesClampIndependently() {
        assertEquals(RemoteSettings(5, 1000, 0, 100), RemoteSettings(-1, 2000, -3, 200).normalized())
        assertEquals(RemoteSettings(40, 60, 100, 0), RemoteSettings(100, 0, 120, -10).normalized())
    }

    @Test
    fun tapDistanceMapsToUsableHeightAndClampsInput() {
        assertEquals(180f, RemoteSettings().distancePixels(1000, false), 0.001f)
        assertEquals(50f, RemoteSettings(distancePercent = -10).distancePixels(1000, false), 0.001f)
        assertEquals(400f, RemoteSettings(distancePercent = 90).distancePixels(1000, false), 0.001f)
        assertEquals(0f, RemoteSettings().distancePixels(-1, false), 0f)
    }

    @Test
    fun repeatingUsesMicroStepsEvenWhenTapDistanceIsLarge() {
        assertEquals(50f, RemoteSettings(distancePercent = 40).distancePixels(1000, true), 0.001f)
        assertEquals(25f, RemoteSettings(distancePercent = 5).distancePixels(500, true), 0.001f)
    }

    @Test
    fun everyAllowedIntervalLeavesTimeAfterGesture() {
        for (interval in 60..1000) {
            val settings = RemoteSettings(intervalMs = interval).normalized()
            assertEquals(interval, settings.intervalMs)
            val duration = settings.gestureDurationMs()
            assertTrue(duration in 40L..180L)
            assertTrue(duration <= interval - 20L)
            assertTrue(duration < settings.intervalMs)
            assertEquals((interval - 20).coerceIn(40, 180).toLong(), duration)
        }
        assertEquals(180L, RemoteSettings(intervalMs = Int.MAX_VALUE).gestureDurationMs())
    }

    @Test
    fun invalidOrBelowMinimumIntervalsNormalizeToSixtyWithFortyMsGestures() {
        for (interval in listOf(Int.MIN_VALUE, -120, -1, 0, 1, 59, 60)) {
            val settings = RemoteSettings(intervalMs = interval)
            assertEquals(60, settings.normalized().intervalMs)
            assertEquals(40L, settings.gestureDurationMs())
        }
    }

    @Test
    fun existingAndNewlyAllowedSavedIntervalsRetainOtherSettings() {
        for (interval in listOf(60, 61, 90, 119, 120, 380, 1000)) {
            val saved = RemoteSettings(25, interval, 20, 80, 45)
            assertEquals(saved, saved.normalized())
        }
        assertEquals(380, RemoteSettings().normalized().intervalMs)
        assertEquals(1000, RemoteSettings(intervalMs = 1001).normalized().intervalMs)
    }

    @Test
    fun defaultPositionIsRightInsetAndVerticallyCentered() {
        assertEquals(PanelPlacement(924, 940, 64, 120), place(100, 50))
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

    private fun place(horizontal: Int, vertical: Int): PanelPlacement =
        PanelGeometry.place(0, 0, 1000, 2000, 64, 120, horizontal, vertical, 12)
}

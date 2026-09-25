package dev.personal.webtoonremote

import kotlin.math.roundToInt

data class RemoteSettings(
    val distancePercent: Int = 18,
    val intervalMs: Int = 380,
    val horizontalPercent: Int = 100,
    val verticalPercent: Int = 50,
    val transparencyPercent: Int = 12
) {
    fun normalized(): RemoteSettings = copy(
        distancePercent = distancePercent.coerceIn(5, 40),
        intervalMs = intervalMs.coerceIn(60, 1000),
        horizontalPercent = horizontalPercent.coerceIn(0, 100),
        verticalPercent = verticalPercent.coerceIn(0, 100),
        transparencyPercent = transparencyPercent.coerceIn(0, 70)
    )

    fun panelAlpha(): Float = (100 - normalized().transparencyPercent) / 100f

    fun gestureDurationMs(): Long = (normalized().intervalMs - 20).coerceIn(40, 180).toLong()

    fun distancePixels(height: Int, repeated: Boolean): Float {
        val percent = if (repeated) normalized().distancePercent.coerceAtMost(5) else normalized().distancePercent
        return height.coerceAtLeast(0) * (percent / 100f)
    }
}

data class PanelPlacement(val x: Int, val y: Int, val width: Int, val height: Int)

object PanelGeometry {
    fun place(
        left: Int, top: Int, right: Int, bottom: Int,
        width: Int, height: Int,
        horizontalPercent: Int, verticalPercent: Int, margin: Int
    ): PanelPlacement {
        val availableWidth = (right - left).coerceAtLeast(0)
        val availableHeight = (bottom - top).coerceAtLeast(0)
        val panelWidth = width.coerceIn(0, availableWidth)
        val panelHeight = height.coerceIn(0, availableHeight)
        val marginX = margin.coerceIn(0, (availableWidth - panelWidth) / 2)
        val marginY = margin.coerceIn(0, (availableHeight - panelHeight) / 2)
        val travelX = availableWidth - panelWidth - marginX * 2
        val travelY = availableHeight - panelHeight - marginY * 2
        return PanelPlacement(
            left + marginX + (travelX * (horizontalPercent.coerceIn(0, 100) / 100f)).roundToInt(),
            top + marginY + (travelY * (verticalPercent.coerceIn(0, 100) / 100f)).roundToInt(),
            panelWidth,
            panelHeight
        )
    }
}

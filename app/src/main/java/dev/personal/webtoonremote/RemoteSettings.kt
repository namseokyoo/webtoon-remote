package dev.personal.webtoonremote

import kotlin.math.roundToInt

data class RemoteSettings(
    val distancePercent: Int = 11,
    val intervalMs: Int = 60,
    val horizontalPercent: Int = 50,
    val verticalPercent: Int = 50,
    val transparencyPercent: Int = 38
) {
    companion object {
        val DISTANCE_RANGE = 2..20
        val INTERVAL_RANGE = 20..100
        val TRANSPARENCY_RANGE = 6..70
    }

    fun normalized(): RemoteSettings = copy(
        distancePercent = distancePercent.coerceIn(DISTANCE_RANGE),
        intervalMs = intervalMs.coerceIn(INTERVAL_RANGE),
        horizontalPercent = horizontalPercent.coerceIn(0, 100),
        verticalPercent = verticalPercent.coerceIn(0, 100),
        transparencyPercent = transparencyPercent.coerceIn(TRANSPARENCY_RANGE)
    )

    fun panelAlpha(): Float = (100 - normalized().transparencyPercent) / 100f

    // Leave time before the next repeat, even at the 20 ms minimum interval.
    fun gestureDurationMs(): Long = (normalized().intervalMs - 20).coerceAtLeast(12).toLong()

    fun distancePixels(height: Int, repeated: Boolean): Float {
        val percent = if (repeated) normalized().distancePercent.coerceAtMost(5) else normalized().distancePercent
        return height.coerceAtLeast(0) * (percent / 100f)
    }
}

data class PanelPlacement(val x: Int, val y: Int, val width: Int, val height: Int)

data class PanelPercentages(val horizontal: Int, val vertical: Int)

class PanelArea internal constructor(
    private val minX: Int, private val minY: Int,
    private val travelX: Int, private val travelY: Int,
    private val width: Int, private val height: Int,
) {
    fun place(horizontal: Int, vertical: Int) = PanelPlacement(
        minX + (travelX * (horizontal.coerceIn(0, 100) / 100f)).roundToInt(),
        minY + (travelY * (vertical.coerceIn(0, 100) / 100f)).roundToInt(),
        width, height,
    )

    fun clamp(x: Int, y: Int) = PanelPlacement(
        x.coerceIn(minX, minX + travelX), y.coerceIn(minY, minY + travelY), width, height,
    )

    fun percentages(x: Int, y: Int, fallback: PanelPercentages): PanelPercentages {
        val position = clamp(x, y)
        return PanelPercentages(
            toPercent(position.x - minX, travelX, fallback.horizontal),
            toPercent(position.y - minY, travelY, fallback.vertical),
        )
    }

    private fun toPercent(delta: Int, travel: Int, fallback: Int): Int =
        if (travel == 0) fallback.coerceIn(0, 100) else (100.0 * delta / travel).roundToInt()
}

object PanelGeometry {
    fun area(
        left: Int, top: Int, right: Int, bottom: Int,
        width: Int, height: Int, margin: Int,
    ): PanelArea {
        val availableWidth = (right - left).coerceAtLeast(0)
        val availableHeight = (bottom - top).coerceAtLeast(0)
        val panelWidth = width.coerceIn(0, availableWidth)
        val panelHeight = height.coerceIn(0, availableHeight)
        val marginX = margin.coerceIn(0, (availableWidth - panelWidth) / 2)
        val marginY = margin.coerceIn(0, (availableHeight - panelHeight) / 2)
        return PanelArea(
            left + marginX, top + marginY,
            availableWidth - panelWidth - marginX * 2,
            availableHeight - panelHeight - marginY * 2, panelWidth, panelHeight,
        )
    }

    fun place(
        left: Int, top: Int, right: Int, bottom: Int,
        width: Int, height: Int,
        horizontalPercent: Int, verticalPercent: Int, margin: Int
    ): PanelPlacement = area(left, top, right, bottom, width, height, margin)
        .place(horizontalPercent, verticalPercent)
}

package dev.personal.webtoonremote

enum class Direction {
    UP,
    DOWN,
}

class HoldState {
    var direction: Direction? = null
        private set

    val active: Boolean
        get() = direction != null

    fun press(direction: Direction): Boolean {
        if (this.direction == direction) return false
        this.direction = direction
        return true
    }

    fun release() {
        direction = null
    }
}

object TargetPolicy {
    fun shouldShow(
        packageName: String?,
        selected: Set<String>,
        enabled: Boolean,
        overlayAllowed: Boolean,
    ): Boolean = enabled && overlayAllowed &&
        !packageName.isNullOrBlank() && packageName in selected
}

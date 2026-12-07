package dev.personal.webtoonremote

import kotlin.math.roundToInt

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

/** Resolve only a confirmed foreground app; a failed Android query means hide. */
fun TargetPolicy.visiblePackage(
    enabled: () -> Boolean,
    screenAvailable: () -> Boolean,
    overlayAllowed: () -> Boolean,
    foregroundPackage: () -> String?,
    selected: () -> Set<String>,
): String? = try {
    if (!enabled() || !screenAvailable() || !overlayAllowed()) null
    else foregroundPackage()?.takeIf { shouldShow(it, selected(), true, true) }
} catch (_: RuntimeException) {
    null
}

/** True only when removal was accepted or WindowManager no longer knows this view. */
object OverlayRemoval {
    fun remove(
        immediately: () -> Unit,
        suppress: () -> Unit,
        deferred: () -> Unit,
    ): Boolean = tryRemove(immediately) || run {
        suppress()
        tryRemove(deferred)
    }

    private fun tryRemove(remove: () -> Unit): Boolean = try {
        remove()
        true
    } catch (_: IllegalArgumentException) {
        // WindowManagerGlobal reports an unregistered view this way.
        true
    } catch (_: RuntimeException) {
        false
    }
}

data class DragPoint(val x: Int, val y: Int)

/** Tracks only touches that started on the panel background. */
class PanelDragGesture(touchSlop: Int) {
    private data class Anchor(val fingerX: Float, val fingerY: Float, val panel: DragPoint)
    private val slopSquared = touchSlop.toFloat() * touchSlop
    private var anchor: Anchor? = null
    var active: Boolean = false
        private set

    fun begin(fingerX: Float, fingerY: Float, panelX: Int, panelY: Int) {
        anchor = Anchor(fingerX, fingerY, DragPoint(panelX, panelY))
        active = false
    }

    fun activate(): Boolean {
        if (anchor == null || active) return false
        active = true
        return true
    }

    fun move(fingerX: Float, fingerY: Float): DragPoint? {
        val start = anchor ?: return null
        val dx = fingerX - start.fingerX
        val dy = fingerY - start.fingerY
        if (!active) {
            if (dx * dx + dy * dy > slopSquared) finish()
            return null
        }
        return DragPoint(start.panel.x + dx.roundToInt(), start.panel.y + dy.roundToInt())
    }

    /** Returns the original position for an activated drag, never for a short touch. */
    fun finish(): DragPoint? {
        val origin = if (active) anchor?.panel else null
        anchor = null
        active = false
        return origin
    }
}

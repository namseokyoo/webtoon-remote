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

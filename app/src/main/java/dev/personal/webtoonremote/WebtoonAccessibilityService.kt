package dev.personal.webtoonremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

class WebtoonAccessibilityService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        private const val TAG = "WebtoonRemote"
        private const val MONITOR_DELAY_MS = 350L
        private const val PANEL_DRAG_DELAY_MS = 350L
        private const val TRANSITION_RECHECKS = 4
        @Volatile var isConnected = false; private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hold = HoldState()
    private val panelDrag by lazy { PanelDragGesture(ViewConfiguration.get(this).scaledTouchSlop) }
    private val armPanelDrag = Runnable {
        refresh()
        if (panel != null && !panelRemovalPending && panelDrag.activate()) stopHold()
    }
    private lateinit var preferences: TargetPreferences
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelRemovalPending = false
    private var transitionRechecks = 0
    private var repeated = false
    private var foreground: String? = null
    private var generation = 0
    private var holdGeneration = 0
    private var lastFailureNotice = 0L
    private val repeat = object : Runnable {
        override fun run() {
            val direction = hold.direction ?: return
            refresh()
            if (!hold.active || panel == null || panelRemovalPending || panelDrag.active) return
            scroll(direction, repeated)
            repeated = true
            if (hold.active) {
                handler.removeCallbacks(this)
                handler.postDelayed(this, preferences.settings.intervalMs.toLong())
            }
        }
    }
    private val monitor = object : Runnable {
        override fun run() {
            if (transitionRechecks > 0) transitionRechecks--
            try {
                if (panelRemovalPending) hidePanel() else refresh()
            } finally {
                scheduleMonitor()
            }
        }
    }

    private fun scheduleMonitor() {
        handler.removeCallbacks(monitor)
        if (isConnected && (panel != null || transitionRechecks > 0)) {
            handler.postDelayed(monitor, MONITOR_DELAY_MS)
        }
    }

    private fun refreshAfterTransition() {
        // A window-change event can arrive before the new focused root is queryable.
        // Keep the panel hidden while uncertain, but retry briefly even with no panel.
        transitionRechecks = TRANSITION_RECHECKS
        refresh()
        scheduleMonitor()
    }

    override fun onServiceConnected() {
        preferences = TargetPreferences(this)
        windowManager = getSystemService(WindowManager::class.java)
        getSharedPreferences("remote", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(this)
        isConnected = true
        refreshAfterTransition()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (isConnected) refreshAfterTransition()
    }

    private fun currentPackage(): String? {
        // An active root can still refer to the last-touched reader while focus moves.
        // Our non-focusable overlay is not a confirmed application window.
        val focused = windows.firstOrNull { it.isFocused && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            ?: return null
        if (focused.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
        val root = focused.root ?: return null
        return try { root.packageName?.toString() } finally { root.recycle() }
    }

    private fun refresh() {
        if (!isConnected) return
        if (panelRemovalPending) {
            hidePanel()
            return
        }
        val next = TargetPolicy.visiblePackage(
            enabled = {
                val enabled = preferences.enabled
                if (!enabled) transitionRechecks = 0
                enabled
            },
            screenAvailable = {
                getSystemService(PowerManager::class.java).isInteractive &&
                    !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
            },
            overlayAllowed = { Settings.canDrawOverlays(this) },
            foregroundPackage = { currentPackage()?.takeUnless { it == packageName } },
            selected = { preferences.packages },
        )
        if (next == null) {
            foreground = null
            hidePanel()
            return
        }
        if (next != foreground) {
            endPanelDrag(save = false, restore = false)
            stopHold()
        }
        foreground = next
        try {
            showPanel()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Panel refresh failed; hiding controls", e)
            foreground = null
            hidePanel()
        }
    }

    private fun showPanel() {
        if (safeBounds().isEmpty) { hidePanel(); return }
        if (panel != null) {
            if (!panelDrag.active) updatePanelPosition()
            return
        }
        val layout = PanelTouchLayout(this).apply {
            onBackgroundTouch = ::handlePanelTouch
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundColor(0xFF243345.toInt())
            alpha = preferences.settings.panelAlpha()
            elevation = dp(8).toFloat()
        }
        addDragGrip(layout)
        addButton(layout, "▲", "위로 스크롤. 길게 누르면 반복", Direction.UP)
        addButton(layout, "▼", "아래로 스크롤. 길게 누르면 반복", Direction.DOWN)
        val params = WindowManager.LayoutParams(
            dp(64), dp(120),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                setFitInsetsTypes(0)
            }
        }
        applyPanelPosition(params)
        // Own the reference before asking WindowManager so a partial add is removable.
        panel = layout
        panelParams = params
        try {
            windowManager.addView(layout, params)
            scheduleMonitor()
        } catch (_: SecurityException) {
            hidePanel()
            notifyFailure("다른 앱 위에 표시 권한을 확인해 주세요.")
        } catch (_: WindowManager.BadTokenException) {
            hidePanel()
            notifyFailure("리모컨을 표시할 수 없습니다. 접근성 서비스를 다시 켜 주세요.")
        }
    }

    private fun safeBounds(): Rect {
        val safe = if (android.os.Build.VERSION.SDK_INT >= 30) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            Rect(metrics.bounds).apply { set(left + insets.left, top + insets.top, right - insets.right, bottom - insets.bottom) }
        } else {
            @Suppress("DEPRECATION")
            val bounds = Rect().also { windowManager.defaultDisplay.getRectSize(it) }
            @Suppress("DEPRECATION")
            panel?.rootWindowInsets?.let {
                bounds.set(bounds.left + it.systemWindowInsetLeft, bounds.top + it.systemWindowInsetTop,
                    bounds.right - it.systemWindowInsetRight, bounds.bottom - it.systemWindowInsetBottom)
            }
            bounds
        }
        val root = rootInActiveWindow
        if (root != null) {
            try {
                if (root.packageName?.toString() == foreground) {
                    val appBounds = Rect()
                    root.getBoundsInScreen(appBounds)
                    if (!safe.intersect(appBounds)) safe.setEmpty()
                }
            } finally { root.recycle() }
        }
        return safe
    }

    private fun panelArea(bounds: Rect): PanelArea = PanelGeometry.area(
        bounds.left, bounds.top, bounds.right, bounds.bottom, dp(64), dp(120), dp(12),
    )

    private fun setPanelPosition(params: WindowManager.LayoutParams, position: PanelPlacement) {
        params.x = position.x
        params.y = position.y
        params.width = position.width.coerceAtLeast(1)
        params.height = position.height.coerceAtLeast(1)
    }

    private fun applyPanelPosition(params: WindowManager.LayoutParams) {
        val settings = preferences.settings
        setPanelPosition(params, panelArea(safeBounds()).place(settings.horizontalPercent, settings.verticalPercent))
    }

    private fun addDragGrip(layout: LinearLayout) {
        // An actual background target separate from both scrolling buttons.
        val grip = FrameLayout(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val line = View(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFFC8D3DF.toInt())
                cornerRadius = dp(2).toFloat()
            }
        }
        grip.addView(line, FrameLayout.LayoutParams(dp(20), dp(3), Gravity.CENTER))
        layout.addView(grip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16)))
    }

    private fun handlePanelTouch(view: LinearLayout, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                endPanelDrag(save = false, restore = false)
                stopHold()
                refresh()
                val params = panelParams
                if (panel !== view || params == null || panelRemovalPending) return false
                panelDrag.begin(event.rawX, event.rawY, params.x, params.y)
                handler.postDelayed(armPanelDrag, PANEL_DRAG_DELAY_MS)
            }
            MotionEvent.ACTION_MOVE -> {
                if (panel === view && !panelRemovalPending) {
                    panelDrag.move(event.rawX, event.rawY)?.let { moveDraggedPanel(view, it) }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (panel === view && !panelRemovalPending) {
                    panelDrag.move(event.rawX, event.rawY)?.let { moveDraggedPanel(view, it) }
                    endPanelDrag(save = true, restore = true)
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_OUTSIDE,
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> endPanelDrag(save = false, restore = true)
        }
        return true
    }

    private fun moveDraggedPanel(view: LinearLayout, point: DragPoint) {
        val params = panelParams ?: return
        try {
            val bounds = safeBounds()
            if (bounds.isEmpty) { hidePanel(); return }
            val placement = panelArea(bounds).clamp(point.x, point.y)
            if (params.x == placement.x && params.y == placement.y &&
                params.width == placement.width && params.height == placement.height) return
            setPanelPosition(params, placement)
            windowManager.updateViewLayout(view, params)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Panel drag failed; hiding controls", e)
            hidePanel()
        }
    }

    private fun endPanelDrag(save: Boolean, restore: Boolean) {
        handler.removeCallbacks(armPanelDrag)
        val origin = panelDrag.finish() ?: return
        val params = panelParams ?: return
        if (save && !panelRemovalPending && (origin.x != params.x || origin.y != params.y)) {
            try {
                val bounds = safeBounds()
                if (bounds.isEmpty) { hidePanel(); return }
                val settings = preferences.settings
                val fallback = PanelPercentages(settings.horizontalPercent, settings.verticalPercent)
                preferences.updatePosition(panelArea(bounds).percentages(params.x, params.y, fallback))
            } catch (e: RuntimeException) {
                Log.w(TAG, "Panel drag could not save its position", e)
                hidePanel()
                return
            }
        }
        if (restore && isConnected) refresh()
    }

    private fun updatePanelPosition() {
        val view = panel ?: return
        view.alpha = preferences.settings.panelAlpha()
        val params = panelParams ?: return
        val previous = listOf(params.x, params.y, params.width, params.height)
        applyPanelPosition(params)
        if (previous == listOf(params.x, params.y, params.width, params.height)) return
        stopHold()
        try { windowManager.updateViewLayout(view, params) }
        catch (_: SecurityException) { hidePanel(); notifyFailure("다른 앱 위에 표시 권한을 확인해 주세요.") }
    }

    private fun addButton(layout: LinearLayout, label: String, description: String, direction: Direction) {
        val button = Button(this).apply {
            text = label
            textSize = 22f
            contentDescription = description
            isAllCaps = false
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                refresh()
                if (panel != null && !panelRemovalPending && !panelDrag.active) scroll(direction, false)
            }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        stopHold()
                        refresh()
                        if (panel != null && !panelRemovalPending && !panelDrag.active && hold.press(direction)) {
                            view.isPressed = true
                            repeat.run()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_OUTSIDE -> {
                        view.isPressed = false
                        stopHold()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.x < 0 || event.y < 0 || event.x > view.width || event.y > view.height) {
                            view.isPressed = false
                            stopHold()
                        }
                        true
                    }
                    else -> true
                }
            }
        }
        button.minimumWidth = 0
        button.minimumHeight = 0
        layout.addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun scroll(direction: Direction, repeated: Boolean) {
        val root = rootInActiveWindow ?: return
        try {
            if (root.packageName?.toString() != foreground) { stopHold(); return }
            val action = if (direction == Direction.DOWN) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            val bounds = Rect()
            root.getBoundsInScreen(bounds)
            if (bounds.intersect(safeBounds()) && bounds.width() >= dp(80) && bounds.height() >= dp(160)
                && swipe(direction, bounds, repeated)) return
            if (!tryNodeScroll(root, action, 0)) {
                stopHold()
                notifyFailure("이 화면에서 스크롤할 수 없습니다. 읽기 화면과 접근성 권한을 확인해 주세요.")
            }
        } finally { root.recycle() }
    }

    private fun tryNodeScroll(node: AccessibilityNodeInfo, action: Int, depth: Int): Boolean {
        if (depth > 40) return false
        if (node.isVisibleToUser && node.isScrollable && node.performAction(action)) return true
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try { if (tryNodeScroll(child, action, depth + 1)) return true } finally { child.recycle() }
        }
        return false
    }

    private fun swipe(direction: Direction, bounds: Rect, repeated: Boolean): Boolean {
        val settings = preferences.settings
        val center = bounds.exactCenterY()
        val distance = settings.distancePixels(bounds.height(), repeated)
        val start = if (direction == Direction.DOWN) center + distance / 2 else center - distance / 2
        val end = if (direction == Direction.DOWN) center - distance / 2 else center + distance / 2
        val occupied = Rect()
        panel?.let {
            val location = IntArray(2)
            it.getLocationOnScreen(location)
            occupied.set(location[0], location[1], location[0] + it.width, location[1] + it.height)
        }
        val x = listOf(0.45f, 0.2f, 0.8f).map { bounds.left + bounds.width() * it }.firstOrNull {
            it < occupied.left - dp(8) || it > occupied.right + dp(8) ||
                maxOf(start, end) < occupied.top || minOf(start, end) > occupied.bottom
        } ?: return false
        val path = Path().apply { moveTo(x, start); lineTo(x, end) }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, settings.gestureDurationMs())).build()
        val token = ++generation
        val holdToken = holdGeneration
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (token == generation && holdToken == holdGeneration) stopHold()
            }
        }, handler)
        return accepted
    }

    private fun stopHold() {
        holdGeneration++
        hold.release()
        repeated = false
        handler.removeCallbacks(repeat)
        panel?.let { for (index in 0 until it.childCount) it.getChildAt(index).isPressed = false }
    }

    private fun hidePanel() {
        endPanelDrag(save = false, restore = false)
        stopHold()
        handler.removeCallbacks(monitor)
        val view = panel ?: return
        panelRemovalPending = true
        // Attachment can lag WindowManager registration; never gate removal on it.
        val removed = OverlayRemoval.remove(
            immediately = { windowManager.removeViewImmediate(view) },
            suppress = { view.visibility = View.INVISIBLE },
            deferred = { windowManager.removeView(view) },
        )
        if (removed) {
            panel = null
            panelParams = null
            panelRemovalPending = false
        } else {
            // Retain the exact view so the monitor can retry; never add a second panel.
            scheduleMonitor()
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (!isConnected) return
        stopHold()
        // refresh checks enabled before reading focus, the keyguard, or window geometry.
        refreshAfterTransition()
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hidePanel()
        if (isConnected) refreshAfterTransition()
    }
    override fun onInterrupt() {
        transitionRechecks = 0
        hidePanel()
    }
    override fun onUnbind(intent: Intent?): Boolean { cleanup(); return super.onUnbind(intent) }
    override fun onDestroy() { cleanup(); super.onDestroy() }
    private fun cleanup() {
        isConnected = false
        transitionRechecks = 0
        hidePanel()
        handler.removeCallbacksAndMessages(null)
        generation++
        getSharedPreferences("remote", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(this)
    }
    private fun notifyFailure(message: String) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastFailureNotice > 4000) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); lastFailureNotice = now }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

/** Receives touches that no scrolling button consumed. */
private class PanelTouchLayout(context: Context) : LinearLayout(context) {
    var onBackgroundTouch: ((LinearLayout, MotionEvent) -> Boolean)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = onBackgroundTouch?.invoke(this, event) ?: return super.onTouchEvent(event)
        if (handled && event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return handled
    }

    override fun performClick(): Boolean = super.performClick()
}

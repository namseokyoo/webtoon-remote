package dev.personal.webtoonremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

class WebtoonAccessibilityService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object { @Volatile var isConnected = false; private set }

    private val handler = Handler(Looper.getMainLooper())
    private val hold = HoldState()
    private lateinit var preferences: TargetPreferences
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var repeated = false
    private var foreground: String? = null
    private var generation = 0
    private var holdGeneration = 0
    private var lastFailureNotice = 0L
    private val repeat = object : Runnable {
        override fun run() {
            val direction = hold.direction ?: return
            refresh()
            if (!hold.active || panel == null) return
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
            refresh()
            if (panel != null) handler.postDelayed(this, 350)
        }
    }

    override fun onServiceConnected() {
        preferences = TargetPreferences(this)
        windowManager = getSystemService(WindowManager::class.java)
        getSharedPreferences("remote", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(this)
        isConnected = true
        refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (isConnected) refresh()
    }

    private fun currentPackage(): String? {
        // Our non-focusable overlay must never become the foreground app.
        val focused = windows.firstOrNull { it.isFocused && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
        if (focused != null) {
            if (focused.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
            val root = focused.root ?: return null
            return try { root.packageName?.toString() } finally { root.recycle() }
        }
        val root = rootInActiveWindow ?: return null
        return try { root.packageName?.toString() } finally { root.recycle() }
    }

    private fun refresh() {
        val next = currentPackage()
        if (next != foreground) stopHold()
        foreground = next
        val unlocked = !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (unlocked && TargetPolicy.shouldShow(next, preferences.packages, preferences.enabled, Settings.canDrawOverlays(this))) {
            showPanel()
        } else hidePanel()
    }

    private fun showPanel() {
        if (safeBounds().isEmpty) { hidePanel(); return }
        if (panel != null) { updatePanelPosition(); return }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundColor(0xFF243345.toInt())
            alpha = preferences.settings.panelAlpha()
            elevation = dp(8).toFloat()
        }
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
        try {
            windowManager.addView(layout, params)
            panel = layout
            panelParams = params
            handler.removeCallbacks(monitor)
            handler.postDelayed(monitor, 350)
        } catch (_: SecurityException) {
            stopHold()
            notifyFailure("다른 앱 위에 표시 권한을 확인해 주세요.")
        } catch (_: WindowManager.BadTokenException) {
            stopHold()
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

    private fun applyPanelPosition(params: WindowManager.LayoutParams) {
        val bounds = safeBounds()
        val settings = preferences.settings
        val position = PanelGeometry.place(bounds.left, bounds.top, bounds.right, bounds.bottom,
            dp(64), dp(120), settings.horizontalPercent, settings.verticalPercent, dp(12))
        params.x = position.x
        params.y = position.y
        params.width = position.width.coerceAtLeast(1)
        params.height = position.height.coerceAtLeast(1)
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
                if (panel != null) scroll(direction, false)
            }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        stopHold()
                        refresh()
                        if (panel != null && hold.press(direction)) {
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
        stopHold()
        handler.removeCallbacks(monitor)
        panel?.let { if (it.isAttachedToWindow) windowManager.removeViewImmediate(it) }
        panel = null
        panelParams = null
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        stopHold()
        if (isConnected) refresh()
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); hidePanel(); if (isConnected) refresh() }
    override fun onInterrupt() { hidePanel() }
    override fun onUnbind(intent: Intent?): Boolean { cleanup(); return super.onUnbind(intent) }
    override fun onDestroy() { cleanup(); super.onDestroy() }
    private fun cleanup() {
        isConnected = false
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

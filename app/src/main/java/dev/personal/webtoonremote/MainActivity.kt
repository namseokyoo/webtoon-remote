package dev.personal.webtoonremote

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.Collator

class MainActivity : Activity() {
    private lateinit var preferences: TargetPreferences
    private lateinit var readiness: TextView
    private lateinit var accessibilityStatus: TextView
    private lateinit var overlayStatus: TextView
    private lateinit var selectionStatus: TextView
    private var appLabels = emptyMap<String, String>()
    private var targetsExpanded = false
    private var helpExpanded = false
    private val handler = Handler(Looper.getMainLooper())
    private val refreshStatus = object : Runnable {
        override fun run() {
            updateStatus()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = TargetPreferences(this)
        targetsExpanded = savedInstanceState?.getBoolean("targetsExpanded") ?: preferences.packages.isEmpty()
        helpExpanded = savedInstanceState?.getBoolean("helpExpanded") ?: false
        configureSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
        handler.removeCallbacks(refreshStatus)
        handler.postDelayed(refreshStatus, 1000)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshStatus)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("targetsExpanded", targetsExpanded)
        outState.putBoolean("helpExpanded", helpExpanded)
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    private fun configureSystemBars() {
        val decor = window.decorView
        window.statusBarColor = BACKGROUND
        window.navigationBarColor = BACKGROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            decor.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    private fun render() {
        val content = column().apply { setPadding(dp(16), dp(24), dp(16), dp(24)) }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(BACKGROUND)
            addView(content)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setOnApplyWindowInsetsListener { view, insets ->
                    val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                    insets
                }
            }
        }
        setContentView(scroll)
        scroll.requestApplyInsets()
        content.addView(label("웹툰 리모트", 28f, bold = true))
        content.addView(label("읽는 화면 위에서, 가볍게 위·아래로", muted = true).apply {
            setPadding(0, dp(8), 0, dp(24))
        })

        val statusCard = card(content)
        readiness = label("", 16f, bold = true).apply { setTextColor(ACCENT) }
        statusCard.addView(Switch(this).apply {
            text = "리모컨 사용"
            textSize = 18f
            setTextColor(TEXT)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = dp(48)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(ACCENT, MUTED)
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(PALE_ACCENT, BORDER)
            )
            isChecked = preferences.enabled
            setOnCheckedChangeListener { _, checked ->
                preferences.enabled = checked
                updateStatus()
            }
        })
        statusCard.addView(readiness)
        accessibilityStatus = permissionRow(statusCard, "접근성") {
            openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        overlayStatus = permissionRow(statusCard, "다른 앱 위에 표시") {
            openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        addRemoteSettings(card(content))
        addTargets(card(content))
        addHelp(card(content))
        updateStatus()
    }

    private fun permissionRow(parent: LinearLayout, title: String, onClick: () -> Unit): TextView {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val status = label(title).apply { setPadding(0, 0, dp(8), 0) }
        row.addView(status, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(action("설정", primary = true, callback = onClick).apply {
            contentDescription = "$title 설정 열기"
        }, LinearLayout.LayoutParams(dp(80), LinearLayout.LayoutParams.WRAP_CONTENT))
        parent.addView(row)
        return status
    }

    private fun addRemoteSettings(parent: LinearLayout) {
        parent.addView(heading("리모컨 설정"))
        val controls = column()
        parent.addView(controls)
        fun refreshControls() {
            controls.removeAllViews()
            val current = preferences.settings
            addSlider(controls, "한 번 이동량", "%", "화면 높이 기준 · 홀드 반복은 최대 5%씩", RemoteSettings.DISTANCE_RANGE, current.distancePercent, keyStep = 1) {
                preferences.updateSettings(preferences.settings.copy(distancePercent = it))
            }
            addSlider(controls, "홀드 속도", "ms", "간격이 짧을수록 빠르게", RemoteSettings.INTERVAL_RANGE, current.intervalMs, keyStep = 1) {
                preferences.updateSettings(preferences.settings.copy(intervalMs = it))
            }
            addSlider(controls, "투명도", "%", "6%는 가장 선명 · 높을수록 더 투명", RemoteSettings.TRANSPARENCY_RANGE, current.transparencyPercent, keyStep = 1) {
                preferences.updateSettings(preferences.settings.copy(transparencyPercent = it))
            }
            addSlider(controls, "가로 위치", "%", "왼쪽 0% · 오른쪽 100%", 0..100, current.horizontalPercent) {
                preferences.updateSettings(preferences.settings.copy(horizontalPercent = it))
            }
            addSlider(controls, "세로 위치", "%", "위 0% · 중앙 50% · 아래 100%", 0..100, current.verticalPercent) {
                preferences.updateSettings(preferences.settings.copy(verticalPercent = it))
            }
        }
        refreshControls()
        parent.addView(action("설정 초기화") {
            preferences.resetSettings()
            refreshControls()
            Toast.makeText(this, "리모컨 설정을 초기화했습니다. 선택한 앱과 사용 여부는 유지됩니다.", Toast.LENGTH_SHORT).show()
        })
    }

    private fun addSlider(
        parent: LinearLayout, title: String, unit: String, hint: String,
        range: IntRange, value: Int, keyStep: Int? = null, onChange: (Int) -> Unit
    ) {
        val status = label("$title  $value$unit", 16f, bold = true).apply { setPadding(0, dp(16), 0, 0) }
        parent.addView(status)
        parent.addView(label(hint, muted = true))
        parent.addView(SeekBar(this).apply {
            max = range.last
            min = range.first
            keyStep?.let { keyProgressIncrement = it }
            progress = value
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
            thumbTintList = ColorStateList.valueOf(ACCENT)
            progressTintList = ColorStateList.valueOf(ACCENT)
            contentDescription = "$title: $value$unit"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    status.text = "$title  $progress$unit"
                    seekBar.contentDescription = "$title: $progress$unit"
                    if (fromUser) onChange(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        })
    }

    private fun addTargets(parent: LinearLayout) {
        parent.addView(heading("대상 앱"))
        selectionStatus = label("")
        parent.addView(selectionStatus)
        val list = column()
        val toggle = action("") {}
        fun showExpanded() {
            list.visibility = if (targetsExpanded) View.VISIBLE else View.GONE
            toggle.text = if (targetsExpanded) "앱 목록 접기" else "앱 선택 · 펼치기"
        }
        toggle.setOnClickListener { targetsExpanded = !targetsExpanded; showExpanded() }
        parent.addView(toggle)
        parent.addView(list)
        addInstalledApps(list)
        showExpanded()
    }

    private fun addInstalledApps(parent: LinearLayout) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }
        val collator = Collator.getInstance()
        val apps = activities.filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .sortedWith { first, second -> collator.compare(first.second, second.second) }
        appLabels = apps.toMap()
        val selected = preferences.packages
        apps.forEach { (id, name) -> parent.addView(appChoice(id, "$name\n$id", id in selected)) }
        (selected - appLabels.keys).sorted().forEach { id ->
            parent.addView(appChoice(id, "현재 목록에 없는 앱\n$id", true))
        }
        if (apps.isEmpty()) parent.addView(label("선택할 앱이 없습니다. 웹툰 앱 설치 후 다시 열어주세요.", muted = true))
    }

    private fun appChoice(id: String, title: String, selected: Boolean): CheckBox = CheckBox(this).apply {
        text = title
        textSize = 14f
        setTextColor(TEXT)
        minHeight = dp(48)
        setPadding(0, dp(8), 0, dp(8))
        buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, MUTED))
        isChecked = selected
        setOnCheckedChangeListener { _, checked -> preferences.setSelected(id, checked); updateStatus() }
    }

    private fun addHelp(parent: LinearLayout) {
        parent.addView(heading("권한 및 도움말"))
        val details = column()
        val toggle = action("") {}
        fun showExpanded() {
            details.visibility = if (helpExpanded) View.VISIBLE else View.GONE
            toggle.text = if (helpExpanded) "도움말 접기" else "사용 방법 · 권한 안내 펼치기"
        }
        toggle.setOnClickListener { helpExpanded = !helpExpanded; showExpanded() }
        parent.addView(toggle)
        parent.addView(details)
        val topics = listOf(
            "사용 방법" to "선택한 앱의 읽기 화면에서 ▲·▼를 짧게 누르면 한 번, 길게 누르면 조금씩 반복 스크롤합니다. 손을 떼거나 버튼 밖으로 나가면 멈추고, 다른 앱이나 홈으로 이동하면 숨겨집니다. 패널 위 손잡이처럼 버튼이 아닌 배경을 길게 누른 채 끌면 위치가 저장됩니다.",
            "스크롤이 멈추거나 이동량이 다를 때" to "설정값을 반영하는 스와이프를 먼저 시도합니다. 지원되지 않으면 앱의 접근성 스크롤을 사용하므로 이동량은 읽기 앱이 결정합니다. Android가 누르는 터치를 취소해 홀드가 멈출 수 있습니다. 이때 짧게 반복해서 눌러주세요. 이미 시작된 짧은 스와이프는 손을 뗀 뒤 끝날 수 있습니다.",
            "접근성과 화면 위 표시" to "접근성은 실행 중인 앱 확인과 스크롤에만 사용합니다. 다른 앱 위에 표시 권한은 작은 리모컨을 띄우는 데 필요하며 두 권한 모두 허용해야 합니다. 설정 → 접근성 → 설치된 앱(또는 설치된 서비스) → 웹툰 리모트에서 켜주세요. 연결되지 않으면 서비스를 껐다 켜세요.",
            "제한된 설정 복구" to "APK 설치 후 제한된 설정 안내가 나오면 설정 → 애플리케이션 → 웹툰 리모트 → 더보기 → 제한된 설정 허용 후 다시 시도하세요. Android 버전에 따라 메뉴 이름이 다릅니다.",
            "개인정보와 중지" to "화면 내용이나 읽기 기록을 저장·전송하지 않으며 인터넷 권한도 요청하지 않습니다. 선택한 앱, 사용 여부, 리모컨 설정만 기기에 저장합니다. 접근성 설정에서 서비스를 끄면 완전히 중지됩니다."
        )
        topics.forEach { (title, body) ->
            details.addView(label(title, 16f, bold = true).apply { setPadding(0, dp(16), 0, dp(8)) })
            details.addView(label(body, muted = true))
        }
        showExpanded()
    }

    private fun updateStatus() {
        val expected = ComponentName(this, WebtoonAccessibilityService::class.java)
        val enabled = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info = it.resolveInfo.serviceInfo
                ComponentName(info.packageName, info.name) == expected
            }
        val connected = enabled && WebtoonAccessibilityService.isConnected
        val overlay = Settings.canDrawOverlays(this)
        val selected = preferences.packages
        setChanged(readiness, when {
            !preferences.enabled -> "사용 중지됨"
            !enabled || !overlay -> "권한 필요 · 아래 설정을 확인하세요"
            !connected -> "서비스 연결 대기 · 도움말을 확인하세요"
            selected.isEmpty() -> "대상 앱 없음 · 읽을 앱을 선택하세요"
            else -> "준비됨 · 선택한 앱에서 표시됩니다"
        })
        setChanged(accessibilityStatus, "접근성 · " + when {
            connected -> "연결됨"
            enabled -> "연결 대기"
            else -> "허용 필요"
        })
        setChanged(overlayStatus, "다른 앱 위에 표시 · " + if (overlay) "허용됨" else "허용 필요")
        val names = selected.map { appLabels[it] ?: "현재 목록에 없는 앱" }.sorted().joinToString(", ")
        setChanged(selectionStatus, if (selected.isEmpty()) "선택한 앱이 없습니다. 아래에서 선택하세요." else "${selected.size}개 선택 · $names")
    }

    private fun setChanged(view: TextView, value: String) {
        if (view.text.toString() != value) view.text = value
    }

    private fun openSettings(intent: Intent) {
        try { startActivity(intent) } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "설정 화면을 열 수 없습니다. 기기의 설정 앱에서 직접 권한을 변경하세요.", Toast.LENGTH_LONG).show()
        }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun card(parent: LinearLayout): LinearLayout = column().apply {
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), BORDER)
        }
        parent.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(16)
        })
    }

    private fun label(value: String, size: Float = 14f, bold: Boolean = false, muted: Boolean = false): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(if (muted) MUTED else TEXT)
        setPadding(0, dp(4), 0, dp(4))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun heading(value: String): TextView = label(value, 18f, bold = true).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setAccessibilityHeading(true)
    }

    private fun action(title: String, primary: Boolean = false, callback: () -> Unit): Button = Button(this).apply {
        text = title
        textSize = 14f
        isAllCaps = false
        minHeight = dp(48)
        setTextColor(if (primary) Color.WHITE else ACCENT)
        backgroundTintList = ColorStateList.valueOf(if (primary) ACCENT else PALE_ACCENT)
        setOnClickListener { callback() }
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    companion object {
        private val BACKGROUND = Color.rgb(243, 245, 247)
        private val TEXT = Color.rgb(23, 43, 58)
        private val MUTED = Color.rgb(83, 100, 115)
        private val ACCENT = Color.rgb(19, 92, 103)
        private val PALE_ACCENT = Color.rgb(232, 241, 242)
        private val BORDER = Color.rgb(222, 229, 232)
    }
}

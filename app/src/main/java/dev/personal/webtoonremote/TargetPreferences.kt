package dev.personal.webtoonremote

import android.content.Context

class TargetPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

    val packages: Set<String>
        get() = preferences.getStringSet("packages", emptySet())?.toSet().orEmpty()

    var enabled: Boolean
        get() = preferences.getBoolean("enabled", true)
        set(value) {
            preferences.edit().putBoolean("enabled", value).apply()
        }

    val settings: RemoteSettings
        get() {
            val defaults = RemoteSettings()
            return RemoteSettings(
                preferences.getInt("distancePercent", defaults.distancePercent),
                preferences.getInt("intervalMs", defaults.intervalMs),
                preferences.getInt("horizontalPercent", defaults.horizontalPercent),
                preferences.getInt("verticalPercent", defaults.verticalPercent),
                preferences.getInt("transparencyPercent", defaults.transparencyPercent)
            ).normalized()
        }

    fun updateSettings(settings: RemoteSettings) {
        val normalized = settings.normalized()
        preferences.edit()
            .putInt("distancePercent", normalized.distancePercent)
            .putInt("intervalMs", normalized.intervalMs)
            .putInt("horizontalPercent", normalized.horizontalPercent)
            .putInt("verticalPercent", normalized.verticalPercent)
            .putInt("transparencyPercent", normalized.transparencyPercent)
            .apply()
    }

    fun updatePosition(position: PanelPercentages) {
        preferences.edit()
            .putInt("horizontalPercent", position.horizontal.coerceIn(0, 100))
            .putInt("verticalPercent", position.vertical.coerceIn(0, 100))
            .apply()
    }

    fun resetSettings() {
        updateSettings(RemoteSettings())
    }

    fun setSelected(packageName: String, selected: Boolean) {
        val updated = packages.toMutableSet()
        if (selected) updated.add(packageName) else updated.remove(packageName)
        preferences.edit().putStringSet("packages", updated).apply()
    }
}

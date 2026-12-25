package com.example.data

import android.content.Context
import com.example.ui.theme.AppBackgroundStyle
import com.example.ui.theme.AppThemeMode

class AppearancePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("prism_hdr_prefs", Context.MODE_PRIVATE)

    fun loadAppearance(): AppearanceSettings = AppearanceSettings(
        themeMode = AppThemeMode.fromId(prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.id)),
        backgroundStyle = AppBackgroundStyle.fromId(
            prefs.getString(KEY_BG_STYLE, AppBackgroundStyle.STUDIO_GLOW.id),
        ),
        customBackgroundUri = prefs.getString(KEY_BG_URI, null),
        backgroundOpacity = prefs.getFloat(KEY_BG_OPACITY, 0.38f).coerceIn(0.10f, 0.85f),
    )

    fun saveAppearance(settings: AppearanceSettings) {
        prefs.edit()
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .putString(KEY_BG_STYLE, settings.backgroundStyle.id)
            .putString(KEY_BG_URI, settings.customBackgroundUri)
            .putFloat(KEY_BG_OPACITY, settings.backgroundOpacity)
            .apply()
    }

    fun loadVisionPqBypass(): Boolean = prefs.getBoolean(KEY_VISION_PQ_BYPASS, true)

    fun saveVisionPqBypass(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VISION_PQ_BYPASS, enabled).apply()
    }

    companion object {
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BG_STYLE = "background_style"
        private const val KEY_BG_URI = "custom_background_uri"
        private const val KEY_BG_OPACITY = "background_opacity"
        private const val KEY_VISION_PQ_BYPASS = "vision_pq_bypass"
    }
}

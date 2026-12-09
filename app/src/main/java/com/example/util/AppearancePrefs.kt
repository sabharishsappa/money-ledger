package com.example.util

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val label: String, val subtitle: String) {
    SYSTEM("System", "Match device"),
    LIGHT("Light", "Bright ledger"),
    DARK("Dark", "Charcoal dark")
}

enum class AppTextSize(val label: String, val scale: Float, val percentLabel: String) {
    SMALL("Small", 0.90f, "90%"),
    MEDIUM("Medium", 1.00f, "100%"),
    LARGE("Large", 1.13f, "113%")
}

enum class AppTextFormat(val label: String, val subtitle: String) {
    SYSTEM("System Default", "Device default font"),
    MODERN("Modern Sans", "Plus Jakarta Sans & Inter"),
    ROUNDED("Soft Rounded", "Nunito clean rounded"),
    SERIF("Classic Serif", "Lora editorial ledger"),
    MONO("Ledger Mono", "Roboto Mono accounting")
}

@Immutable
data class AppearancePreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val textSize: AppTextSize = AppTextSize.MEDIUM,
    val textFormat: AppTextFormat = AppTextFormat.SYSTEM,
    /** Fine text scale chosen on the slider (1.0 = 100%). Presets above set it too. */
    val textScale: Float = 1.0f,
    /** Scales the whole layout (spacing, icons, cards and text) like Android's display size. */
    val displayScale: Float = 1.0f
) {
    fun summaryLabel(): String =
        "${themeMode.label} • Text ${percent(textScale)} • View ${percent(displayScale)} • ${textFormat.label}"

    companion object {
        const val MIN_TEXT_SCALE = 0.80f
        const val MAX_TEXT_SCALE = 1.40f
        const val MIN_DISPLAY_SCALE = 0.80f
        const val MAX_DISPLAY_SCALE = 1.30f

        fun percent(scale: Float): String = "${(scale * 100f).toInt()}%"
    }
}

object AppearanceManager {
    private const val PREFS_NAME = "money_ledger_appearance_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_TEXT_FORMAT = "text_format"
    private const val KEY_TEXT_SCALE = "text_scale"
    private const val KEY_DISPLAY_SCALE = "display_scale"

    private val _state = MutableStateFlow(AppearancePreferences())
    val state: StateFlow<AppearancePreferences> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val theme = runCatching {
                AppThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.name) ?: AppThemeMode.DARK.name)
            }.getOrDefault(AppThemeMode.DARK)
            val size = runCatching {
                AppTextSize.valueOf(prefs.getString(KEY_TEXT_SIZE, AppTextSize.MEDIUM.name) ?: AppTextSize.MEDIUM.name)
            }.getOrDefault(AppTextSize.MEDIUM)
            val format = runCatching {
                AppTextFormat.valueOf(prefs.getString(KEY_TEXT_FORMAT, AppTextFormat.SYSTEM.name) ?: AppTextFormat.SYSTEM.name)
            }.getOrDefault(AppTextFormat.SYSTEM)
            val textScale = prefs.getFloat(KEY_TEXT_SCALE, size.scale)
                .coerceIn(AppearancePreferences.MIN_TEXT_SCALE, AppearancePreferences.MAX_TEXT_SCALE)
            val displayScale = prefs.getFloat(KEY_DISPLAY_SCALE, 1.0f)
                .coerceIn(AppearancePreferences.MIN_DISPLAY_SCALE, AppearancePreferences.MAX_DISPLAY_SCALE)
            _state.value = AppearancePreferences(
                themeMode = theme,
                textSize = size,
                textFormat = format,
                textScale = textScale,
                displayScale = displayScale
            )
            initialized = true
        }
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        init(context)
        if (_state.value.themeMode == mode) return
        _state.value = _state.value.copy(themeMode = mode)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.name)
            .apply()
    }

    fun setTextSize(context: Context, size: AppTextSize) {
        init(context)
        if (_state.value.textSize == size && _state.value.textScale == size.scale) return
        _state.value = _state.value.copy(textSize = size, textScale = size.scale)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TEXT_SIZE, size.name)
            .putFloat(KEY_TEXT_SCALE, size.scale)
            .apply()
    }

    /** Sets the text scale from the slider; snaps to 5% steps. */
    fun setTextScale(context: Context, scale: Float) {
        init(context)
        val snapped = snap(scale, AppearancePreferences.MIN_TEXT_SCALE, AppearancePreferences.MAX_TEXT_SCALE)
        if (_state.value.textScale == snapped) return
        val nearest = AppTextSize.entries.minByOrNull { kotlin.math.abs(it.scale - snapped) } ?: AppTextSize.MEDIUM
        _state.value = _state.value.copy(textScale = snapped, textSize = nearest)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_TEXT_SCALE, snapped)
            .putString(KEY_TEXT_SIZE, nearest.name)
            .apply()
    }

    /** Sets the whole-view scale from the slider; snaps to 5% steps. */
    fun setDisplayScale(context: Context, scale: Float) {
        init(context)
        val snapped = snap(scale, AppearancePreferences.MIN_DISPLAY_SCALE, AppearancePreferences.MAX_DISPLAY_SCALE)
        if (_state.value.displayScale == snapped) return
        _state.value = _state.value.copy(displayScale = snapped)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_DISPLAY_SCALE, snapped)
            .apply()
    }

    private fun snap(value: Float, min: Float, max: Float): Float {
        val stepped = kotlin.math.round(value * 20f) / 20f
        return stepped.coerceIn(min, max)
    }

    fun setTextFormat(context: Context, format: AppTextFormat) {
        init(context)
        if (_state.value.textFormat == format) return
        _state.value = _state.value.copy(textFormat = format)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TEXT_FORMAT, format.name)
            .apply()
    }

    fun resetDefaults(context: Context) {
        init(context)
        val defaults = AppearancePreferences()
        _state.value = defaults
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, defaults.themeMode.name)
            .putString(KEY_TEXT_SIZE, defaults.textSize.name)
            .putString(KEY_TEXT_FORMAT, defaults.textFormat.name)
            .putFloat(KEY_TEXT_SCALE, defaults.textScale)
            .putFloat(KEY_DISPLAY_SCALE, defaults.displayScale)
            .apply()
    }
}

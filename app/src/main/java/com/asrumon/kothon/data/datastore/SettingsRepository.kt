package com.asrumon.kothon.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.asrumon.kothon.data.model.AppTheme
import com.asrumon.kothon.data.model.TypingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "kothon_settings")

class SettingsRepository(private val context: Context) {

    companion object {
        private val KEY_SELECTED_LANGUAGES = stringSetPreferencesKey("selected_languages")
        private val KEY_ACTIVE_LANGUAGE = stringPreferencesKey("active_language")
        private val KEY_TYPING_MODE = stringPreferencesKey("typing_mode")
        private val KEY_AUTO_STOP_SILENCE_SEC = intPreferencesKey("auto_stop_silence_sec")
        private val KEY_VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        private val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        private val KEY_BAR_OPACITY = floatPreferencesKey("bar_opacity")
        private val KEY_BAR_SIZE_DP = intPreferencesKey("bar_size_dp")
        private val KEY_THREAD_COUNT = intPreferencesKey("thread_count")
        private val KEY_HISTORY_ENABLED = booleanPreferencesKey("history_enabled")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_MINIFIED_MODE = booleanPreferencesKey("minified_mode")
        private val KEY_FLOATING_BAR_X_DP = intPreferencesKey("floating_bar_x_dp")
        private val KEY_FLOATING_BAR_Y_DP = intPreferencesKey("floating_bar_y_dp")
    }

    val selectedLanguagesFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_SELECTED_LANGUAGES] ?: setOf("en", "bn")
    }

    val activeLanguageFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_LANGUAGE] ?: "bn"
    }

    val typingModeFlow: Flow<TypingMode> = context.dataStore.data.map { prefs ->
        val mode = prefs[KEY_TYPING_MODE] ?: TypingMode.DIRECT_INSERT.name
        try { TypingMode.valueOf(mode) } catch (e: Exception) { TypingMode.DIRECT_INSERT }
    }

    val autoStopSilenceSecFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_STOP_SILENCE_SEC] ?: 3
    }

    val vibrationEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_VIBRATION_ENABLED] ?: true
    }

    val soundEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SOUND_ENABLED] ?: true
    }

    val barOpacityFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_BAR_OPACITY] ?: 0.95f
    }

    val barSizeDpFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_BAR_SIZE_DP] ?: 48
    }

    val threadCountFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_THREAD_COUNT] ?: 4
    }

    val historyEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_HISTORY_ENABLED] ?: true
    }

    val onboardingCompletedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_COMPLETED] ?: false
    }

    val themeModeFlow: Flow<AppTheme> = context.dataStore.data.map { prefs ->
        val mode = prefs[KEY_THEME_MODE] ?: AppTheme.SYSTEM.name
        try { AppTheme.valueOf(mode) } catch (e: Exception) { AppTheme.SYSTEM }
    }

    val dynamicColorFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_DYNAMIC_COLOR] ?: true
    }

    val minifiedModeFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_MINIFIED_MODE] ?: false
    }

    val floatingBarPositionFlow: Flow<Pair<Int, Int>> = context.dataStore.data.map { prefs ->
        (prefs[KEY_FLOATING_BAR_X_DP] ?: 0) to (prefs[KEY_FLOATING_BAR_Y_DP] ?: 250)
    }

    suspend fun setLanguageSelected(code: String, selected: Boolean) {
        context.dataStore.edit { prefs ->
            val languages = prefs[KEY_SELECTED_LANGUAGES] ?: setOf("en", "bn")
            prefs[KEY_SELECTED_LANGUAGES] = if (selected) languages + code else languages - code
        }
    }

    fun orderSelectedLanguages(languages: Set<String>): List<String> =
        buildList {
            if ("en" in languages) add("en")
            addAll(languages.filterNot { it == "en" }.sorted())
        }

    suspend fun setActiveLanguage(langCode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_LANGUAGE] = langCode
        }
    }

    suspend fun setTypingMode(mode: TypingMode) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TYPING_MODE] = mode.name
        }
    }

    suspend fun setAutoStopSilenceSec(sec: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_STOP_SILENCE_SEC] = sec
        }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_VIBRATION_ENABLED] = enabled
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SOUND_ENABLED] = enabled
        }
    }

    suspend fun setBarOpacity(opacity: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BAR_OPACITY] = opacity
        }
    }

    suspend fun setBarSizeDp(sizeDp: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BAR_SIZE_DP] = sizeDp
        }
    }

    suspend fun setThreadCount(count: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THREAD_COUNT] = count
        }
    }

    suspend fun setHistoryEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_HISTORY_ENABLED] = enabled
        }
    }

    suspend fun setThemeMode(themeMode: AppTheme) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = themeMode.name
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setMinifiedMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MINIFIED_MODE] = enabled
        }
    }

    suspend fun setFloatingBarPosition(xDp: Int, yDp: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FLOATING_BAR_X_DP] = xDp
            prefs[KEY_FLOATING_BAR_Y_DP] = yDp
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }
}

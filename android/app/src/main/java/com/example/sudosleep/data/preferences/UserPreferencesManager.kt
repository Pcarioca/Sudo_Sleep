package com.example.sudosleep.data.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppSessionMode {
    SIGNED_OUT,
    SIGNED_IN,
    LOCAL_ONLY
}

enum class AppColorTheme(val displayName: String, val emoji: String, val subtitle: String) {
    PASTEL_DREAM("Pastel Dream", "🌸", "Soft lavender & cotton-candy indigo"),
    MATCHA_MINT("Matcha Mint", "🍵", "Cozy botanical greens & warm cream"),
    SAKURA_BLOSSOM("Sakura Blossom", "🌷", "Sweet cherry pink & rose quartz"),
    OCEAN_BREEZE("Ocean Breeze", "🌊", "Crisp sky blue & coastal teal"),
    SUNSET_PEACH("Sunset Peach", "🍑", "Warm coral, amber & golden hour"),
    DYNAMIC_SYSTEM("Dynamic Material You", "✨", "Adapts to your phone wallpaper")
}

enum class DarkModeConfig(val displayName: String) {
    SYSTEM("Follow System"),
    LIGHT("Always Light ☀️"),
    DARK("Always Cozy Dark 🌙")
}

data class UserPreferencesState(
    val sessionMode: AppSessionMode = AppSessionMode.SIGNED_OUT,
    val userDisplayName: String = "Sleepy Scholar",
    val userEmail: String = "",
    val authProvider: String = "LOCAL",
    val hasCompletedOnboarding: Boolean = false,
    val globalNotificationsEnabled: Boolean = true,
    val defaultReminderOffsetsCsv: String = "15,60",
    val colorTheme: AppColorTheme = AppColorTheme.PASTEL_DREAM,
    val darkModeConfig: DarkModeConfig = DarkModeConfig.SYSTEM,
    val hourHeightDp: Float = 68f
) {
    val isLoggedIn: Boolean
        get() = sessionMode == AppSessionMode.SIGNED_IN

    val isLocalOnly: Boolean
        get() = sessionMode == AppSessionMode.LOCAL_ONLY

    val isInApp: Boolean
        get() = sessionMode != AppSessionMode.SIGNED_OUT

    fun getDefaultReminderOffsets(): List<Int> {
        if (defaultReminderOffsetsCsv.isBlank()) return emptyList()
        return defaultReminderOffsetsCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .distinct()
            .sorted()
    }
}

class UserPreferencesManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("sudo_sleep_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<UserPreferencesState> = _state.asStateFlow()

    private fun resolveSessionMode(): AppSessionMode {
        val explicit = prefs.getString(KEY_SESSION_MODE, null)
        if (explicit != null) {
            return runCatching { AppSessionMode.valueOf(explicit) }
                .getOrDefault(AppSessionMode.SIGNED_OUT)
        }
        return if (prefs.getBoolean(KEY_LEGACY_IS_LOGGED_IN, false)) {
            AppSessionMode.SIGNED_IN
        } else {
            AppSessionMode.SIGNED_OUT
        }
    }

    private fun loadState(): UserPreferencesState {
        val mode = resolveSessionMode()
        val themeName = prefs.getString("color_theme", AppColorTheme.PASTEL_DREAM.name)
        val darkName = prefs.getString("dark_mode_config", DarkModeConfig.SYSTEM.name)

        val displayName = when (mode) {
            AppSessionMode.LOCAL_ONLY ->
                prefs.getString(KEY_LOCAL_DISPLAY_NAME, "Sleepy Scholar") ?: "Sleepy Scholar"
            else ->
                prefs.getString(KEY_ACCOUNT_DISPLAY_NAME, "Sleepy Scholar") ?: "Sleepy Scholar"
        }

        val email = if (mode == AppSessionMode.SIGNED_IN) {
            prefs.getString(KEY_ACCOUNT_EMAIL, "") ?: ""
        } else {
            ""
        }

        val provider = if (mode == AppSessionMode.SIGNED_IN) {
            prefs.getString(KEY_ACCOUNT_PROVIDER, "LOCAL") ?: "LOCAL"
        } else {
            "LOCAL_ONLY"
        }

        val onboardingCompleted = when (mode) {
            AppSessionMode.LOCAL_ONLY -> {
                if (prefs.contains(KEY_LOCAL_ONBOARDING)) {
                    prefs.getBoolean(KEY_LOCAL_ONBOARDING, false)
                } else {
                    prefs.getBoolean(KEY_LEGACY_ONBOARDING, false)
                }
            }
            AppSessionMode.SIGNED_IN -> {
                if (prefs.contains(KEY_ACCOUNT_ONBOARDING)) {
                    prefs.getBoolean(KEY_ACCOUNT_ONBOARDING, false)
                } else {
                    prefs.getBoolean(KEY_LEGACY_ONBOARDING, false)
                }
            }
            AppSessionMode.SIGNED_OUT -> false
        }

        val reminderOffsetsCsv = when (mode) {
            AppSessionMode.LOCAL_ONLY -> {
                prefs.getString(KEY_LOCAL_REMINDERS, null)
                    ?: prefs.getString(KEY_LEGACY_REMINDERS, "15,60")
                    ?: "15,60"
            }
            AppSessionMode.SIGNED_IN -> {
                prefs.getString(KEY_ACCOUNT_REMINDERS, null)
                    ?: prefs.getString(KEY_LEGACY_REMINDERS, "15,60")
                    ?: "15,60"
            }
            AppSessionMode.SIGNED_OUT -> "15,60"
        }

        return UserPreferencesState(
            sessionMode = mode,
            userDisplayName = displayName,
            userEmail = email,
            authProvider = provider,
            hasCompletedOnboarding = onboardingCompleted,
            globalNotificationsEnabled = prefs.getBoolean("global_notifications_enabled", true),
            defaultReminderOffsetsCsv = reminderOffsetsCsv,
            colorTheme = runCatching { AppColorTheme.valueOf(themeName!!) }.getOrDefault(AppColorTheme.PASTEL_DREAM),
            darkModeConfig = runCatching { DarkModeConfig.valueOf(darkName!!) }.getOrDefault(DarkModeConfig.SYSTEM),
            hourHeightDp = prefs.getFloat("hour_height_dp", 68f).coerceIn(38f, 115f)
        )
    }

    fun setLoggedIn(
        displayName: String,
        email: String,
        provider: String,
        hasCompletedOnboarding: Boolean? = null,
        defaultReminderOffsetsCsv: String? = null
    ) {
        prefs.edit().apply {
            putString(KEY_SESSION_MODE, AppSessionMode.SIGNED_IN.name)
            putBoolean(KEY_LEGACY_IS_LOGGED_IN, true)
            putString(KEY_ACCOUNT_DISPLAY_NAME, displayName)
            putString(KEY_ACCOUNT_EMAIL, email)
            putString(KEY_ACCOUNT_PROVIDER, provider)
            if (hasCompletedOnboarding != null) {
                putBoolean(KEY_ACCOUNT_ONBOARDING, hasCompletedOnboarding)
            }
            if (defaultReminderOffsetsCsv != null) {
                putString(KEY_ACCOUNT_REMINDERS, defaultReminderOffsetsCsv)
            }
            apply()
        }
        _state.value = loadState()
    }

    fun updateUserProfile(
        displayName: String,
        email: String? = null,
        provider: String? = null,
        hasCompletedOnboarding: Boolean? = null,
        defaultReminderOffsetsCsv: String? = null
    ) {
        prefs.edit().apply {
            putString(KEY_ACCOUNT_DISPLAY_NAME, displayName)
            if (email != null) putString(KEY_ACCOUNT_EMAIL, email)
            if (provider != null) putString(KEY_ACCOUNT_PROVIDER, provider)
            if (hasCompletedOnboarding != null) {
                putBoolean(KEY_ACCOUNT_ONBOARDING, hasCompletedOnboarding)
            }
            if (defaultReminderOffsetsCsv != null) {
                putString(KEY_ACCOUNT_REMINDERS, defaultReminderOffsetsCsv)
            }
            apply()
        }
        _state.value = loadState()
    }

    fun enterLocalOnlyMode() {
        prefs.edit()
            .putString(KEY_SESSION_MODE, AppSessionMode.LOCAL_ONLY.name)
            .putBoolean(KEY_LEGACY_IS_LOGGED_IN, false)
            .apply()
        _state.value = loadState()
    }

    fun exitLocalOnlyMode() {
        prefs.edit()
            .putString(KEY_SESSION_MODE, AppSessionMode.SIGNED_OUT.name)
            .putBoolean(KEY_LEGACY_IS_LOGGED_IN, false)
            .apply()
        _state.value = loadState()
    }

    fun setLocalDisplayName(displayName: String) {
        val trimmed = displayName.trim().ifEmpty { "Sleepy Scholar" }
        prefs.edit()
            .putString(KEY_LOCAL_DISPLAY_NAME, trimmed)
            .apply()
        _state.value = loadState()
    }

    fun logOut() {
        prefs.edit()
            .putString(KEY_SESSION_MODE, AppSessionMode.SIGNED_OUT.name)
            .putBoolean(KEY_LEGACY_IS_LOGGED_IN, false)
            .remove(KEY_ACCOUNT_DISPLAY_NAME)
            .remove(KEY_ACCOUNT_EMAIL)
            .remove(KEY_ACCOUNT_PROVIDER)
            .remove(KEY_ACCOUNT_ONBOARDING)
            .remove(KEY_ACCOUNT_REMINDERS)
            .apply()
        _state.value = loadState()
    }

    fun setOnboardingCompleted(completed: Boolean) {
        val key = if (_state.value.isLocalOnly) KEY_LOCAL_ONBOARDING else KEY_ACCOUNT_ONBOARDING
        prefs.edit()
            .putBoolean(key, completed)
            .apply()
        _state.value = loadState()
    }

    fun setGlobalNotificationsEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean("global_notifications_enabled", enabled)
            .apply()
        _state.value = loadState()
    }

    fun setDefaultReminderOffsets(offsets: List<Int>) {
        val csv = offsets.distinct().sorted().joinToString(",")
        setDefaultReminderOffsetsCsv(csv)
    }

    fun setDefaultReminderOffsetsCsv(csv: String) {
        val key = if (_state.value.isLocalOnly) KEY_LOCAL_REMINDERS else KEY_ACCOUNT_REMINDERS
        prefs.edit()
            .putString(key, csv)
            .apply()
        _state.value = loadState()
    }

    fun setColorTheme(theme: AppColorTheme) {
        prefs.edit()
            .putString("color_theme", theme.name)
            .apply()
        _state.value = loadState()
    }

    fun setDarkModeConfig(config: DarkModeConfig) {
        prefs.edit()
            .putString("dark_mode_config", config.name)
            .apply()
        _state.value = loadState()
    }

    fun setHourHeightDp(heightDp: Float) {
        val clamped = heightDp.coerceIn(38f, 115f)
        prefs.edit()
            .putFloat("hour_height_dp", clamped)
            .apply()
        _state.value = _state.value.copy(hourHeightDp = clamped)
    }

    companion object {
        private const val KEY_SESSION_MODE = "session_mode"
        private const val KEY_LEGACY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_LEGACY_ONBOARDING = "has_completed_onboarding"
        private const val KEY_LEGACY_REMINDERS = "default_reminder_offsets"

        private const val KEY_ACCOUNT_DISPLAY_NAME = "user_display_name"
        private const val KEY_ACCOUNT_EMAIL = "user_email"
        private const val KEY_ACCOUNT_PROVIDER = "auth_provider"
        private const val KEY_ACCOUNT_ONBOARDING = "account_has_completed_onboarding"
        private const val KEY_ACCOUNT_REMINDERS = "account_default_reminder_offsets"

        private const val KEY_LOCAL_DISPLAY_NAME = "local_display_name"
        private const val KEY_LOCAL_ONBOARDING = "local_has_completed_onboarding"
        private const val KEY_LOCAL_REMINDERS = "local_default_reminder_offsets"
    }
}

package com.tkleisas.videoedit.settings

import android.content.Context

/** Device preferences; deliberately separate from project state and undo. */
class SettingsStore(context: Context) {

    private val preferences = context.getSharedPreferences(
        "videoedit-settings",
        Context.MODE_PRIVATE,
    )

    fun load(): EditorSettings = EditorSettings(
        fullScreen = preferences.getBoolean(KEY_FULL_SCREEN, false),
        keepScreenOn = preferences.getBoolean(KEY_KEEP_SCREEN_ON, true),
        haptics = preferences.getBoolean(KEY_HAPTICS, true),
    )

    fun save(settings: EditorSettings) {
        preferences.edit()
            .putBoolean(KEY_FULL_SCREEN, settings.fullScreen)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_HAPTICS, settings.haptics)
            .apply()
    }

    private companion object {
        const val KEY_FULL_SCREEN = "fullScreen"
        const val KEY_KEEP_SCREEN_ON = "keepScreenOn"
        const val KEY_HAPTICS = "haptics"
    }
}

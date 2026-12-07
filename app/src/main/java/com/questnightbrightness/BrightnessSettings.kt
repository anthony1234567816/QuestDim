package com.questnightbrightness

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

internal data class BrightnessState(val level: Int, val mode: Int)

internal class BrightnessSettings(private val context: Context) {
    companion object {
        const val LOWEST_LEVEL = 1
        const val DEFAULT_MINIMUM = 5
        const val DIM_LEVEL = 10
        const val META_MINIMUM = 45
        const val MANUAL = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL

        private const val PREVIOUS = "previous"
        private const val PENDING = "pending"
        private const val MINIMUM = "minimum_brightness"
        private const val CONFIRM_CHANGES = "confirm_brightness_changes"
    }

    // Keep the v1.0 keys so an existing Restore Previous Brightness still works after an update.
    private val prefs = context.getSharedPreferences("brightness_restore_state", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    val minimum: Int
        get() = prefs.getInt(MINIMUM, DEFAULT_MINIMUM).coerceIn(LOWEST_LEVEL, META_MINIMUM - 1)
    val previous: BrightnessState? get() = readSaved(PREVIOUS)
    val pending: BrightnessState? get() = readSaved(PENDING)
    val confirmChanges: Boolean get() = prefs.getBoolean(CONFIRM_CHANGES, true)

    fun saveControls(value: Int, confirmChanges: Boolean): Boolean = prefs.edit()
        .putInt(MINIMUM, value.coerceIn(LOWEST_LEVEL, META_MINIMUM - 1))
        .putBoolean(CONFIRM_CHANGES, confirmChanges)
        .commit()

    fun read(): BrightnessState = BrightnessState(
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, META_MINIMUM),
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, MANUAL)
    )

    fun write(state: BrightnessState): Boolean = try {
        val current = read()
        val modeChanged = current.mode != state.mode
        // Freeze adaptive brightness before applying a manual level. Restore auto mode last.
        val ready = !modeChanged || state.mode != MANUAL ||
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, state.mode)
        ready && (current.level == state.level ||
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, state.level)) &&
            (!modeChanged || state.mode == MANUAL ||
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, state.mode))
    } catch (_: SecurityException) {
        false
    }

    // Persist rollback information before changing any system setting.
    fun beginChange(original: BrightnessState): Boolean = prefs.edit()
        .save(PENDING, original)
        .commit()

    fun acceptChange(original: BrightnessState, restoring: Boolean, skipFuturePrompts: Boolean): Boolean {
        val edit = prefs.edit().save(PENDING, null)
        if (skipFuturePrompts) edit.putBoolean(CONFIRM_CHANGES, false)
        if (restoring) {
            edit.save(PREVIOUS, null)
        } else if (previous == null) {
            edit.save(PREVIOUS, original)
        }
        return edit.commit()
    }

    fun rollback(original: BrightnessState): Boolean =
        write(original) && prefs.edit().save(PENDING, null).commit()

    private fun readSaved(prefix: String): BrightnessState? {
        if (!prefs.getBoolean("has_$prefix", false)) return null
        return BrightnessState(
            prefs.getInt("${prefix}_brightness", META_MINIMUM),
            prefs.getInt("${prefix}_mode", MANUAL)
        )
    }

    private fun SharedPreferences.Editor.save(
        prefix: String,
        state: BrightnessState?
    ): SharedPreferences.Editor = if (state == null) {
        remove("has_$prefix").remove("${prefix}_brightness").remove("${prefix}_mode")
    } else {
        putBoolean("has_$prefix", true)
            .putInt("${prefix}_brightness", state.level)
            .putInt("${prefix}_mode", state.mode)
    }
}

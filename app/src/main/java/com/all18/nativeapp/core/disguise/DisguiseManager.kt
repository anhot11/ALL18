package com.all18.nativeapp.core.disguise

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

enum class DisguiseMode(val key: String) {
    NORMAL("normal"),
    CALCULATOR("calculator"),
    NOTE("note");

    companion object {
        fun fromKey(key: String?): DisguiseMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NORMAL
    }
}

/**
 * Manages the launcher icon/label disguise (All18 / Calculator / Note) and the note text.
 * Uses activity-alias components declared in AndroidManifest.xml.
 */
object DisguiseManager {
    private const val TAG = "DisguiseManager"
    private const val PREFS = "all18_disguise"
    private const val KEY_MODE = "mode"
    private const val KEY_NOTE = "note_text"

    private const val ALIAS_ALL18 = "com.all18.nativeapp.LauncherAll18"
    private const val ALIAS_CALCULATOR = "com.all18.nativeapp.LauncherCalculator"
    private const val ALIAS_NOTE = "com.all18.nativeapp.LauncherNotes"

    fun init(context: Context) {
        val mode = getMode(context)
        applyAlias(context, mode)
    }

    fun getMode(context: Context): DisguiseMode {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DisguiseMode.fromKey(prefs.getString(KEY_MODE, DisguiseMode.NORMAL.key))
    }

    fun setMode(context: Context, mode: DisguiseMode) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_MODE, mode.key).apply()
        applyAlias(context, mode)
    }

    private fun applyAlias(context: Context, mode: DisguiseMode) {
        val pm = context.packageManager
        val states = listOf(
            ALIAS_ALL18 to (mode == DisguiseMode.NORMAL),
            ALIAS_CALCULATOR to (mode == DisguiseMode.CALCULATOR),
            ALIAS_NOTE to (mode == DisguiseMode.NOTE)
        )
        // Enable the target alias first so the launcher always has an icon.
        for ((alias, enabled) in states.sortedBy { if (it.second) 0 else 1 }) {
            try {
                val state = if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not update alias $alias: ${e.message}")
            }
        }
    }

    fun getNote(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_NOTE, "") ?: ""
    }

    fun setNote(context: Context, text: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_NOTE, text).apply()
    }
}

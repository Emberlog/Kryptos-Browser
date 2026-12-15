package com.kryptos.browser.data.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * Centralized SharedPreferences manager for Kryptos Browser (V6).
 *
 * All app-level preference reads/writes should go through this object
 * so that keys and storage stay consistent across activities.
 *
 * V6 initial scope: Tor network flag.
 * More preferences (dark mode, suggestions, force dark, fullscreen,
 * incognito auto-kill, video downloader) will be migrated here incrementally.
 */
object AppPreferences {

    /** SharedPreferences file name for Kryptos Browser app-level prefs. */
    private const val PREFS_NAME = "kryptos_prefs"

    // ---- Keys ----
    private const val KEY_TOR_ENABLED = "tor_enabled"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ============================================================
    // Tor Network
    // ============================================================

    /**
     * Whether Tor routing is enabled.
     * Default: false (normal traffic).
     */
    fun isTorEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TOR_ENABLED, false)

    /**
     * Persist Tor routing state.
     * Caller is responsible for actually starting/stopping TorService.
     */
    fun setTorEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TOR_ENABLED, enabled).apply()
    }
}

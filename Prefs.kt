package com.tapstorm.app

import android.content.Context

class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("tapstorm", Context.MODE_PRIVATE)

    /** Seconds between taps, 0.01 .. 100 */
    var interval: Double
        get() = (sp.getString("interval", "0.1")?.toDoubleOrNull() ?: 0.1).coerceIn(0.01, 100.0)
        set(v) { sp.edit().putString("interval", v.coerceIn(0.01, 100.0).toString()).apply() }

    /** Random +/- variation in percent, 0..50 */
    var jitter: Int
        get() = sp.getInt("jitter", 0)
        set(v) { sp.edit().putInt("jitter", v.coerceIn(0, 50)).apply() }

    /** Stop after N taps (0 = never) */
    var maxClicks: Long
        get() = sp.getLong("max", 0L)
        set(v) { sp.edit().putLong("max", v.coerceAtLeast(0)).apply() }

    /** Seconds to wait after pressing play */
    var startDelay: Double
        get() = sp.getString("delay", "0")?.toDoubleOrNull() ?: 0.0
        set(v) { sp.edit().putString("delay", v.coerceIn(0.0, 60.0).toString()).apply() }
}

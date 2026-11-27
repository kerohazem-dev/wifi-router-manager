package com.kerohazem.routerguard

import android.content.Context
import android.net.TrafficStats
import java.text.SimpleDateFormat
import java.util.*

/** This phone's data use today (Wi-Fi + mobile), from Android's own counters. Approximate: counts from the first time the app runs each day. */
object Usage {
    data class Day(val wifi: Long, val mobile: Long)

    @Synchronized
    fun update(c: Context): Day {
        val p = Session.prefs(c)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val total = TrafficStats.getTotalRxBytes().coerceAtLeast(0) + TrafficStats.getTotalTxBytes().coerceAtLeast(0)
        val mob = TrafficStats.getMobileRxBytes().coerceAtLeast(0) + TrafficStats.getMobileTxBytes().coerceAtLeast(0)
        var day = p.getString("uDay", "")
        var accT = p.getLong("uAccT", 0); var accM = p.getLong("uAccM", 0)
        val lastT = p.getLong("uLastT", -1); val lastM = p.getLong("uLastM", -1)
        if (day != today) { accT = 0; accM = 0; day = today }
        else if (lastT >= 0) {
            accT += if (total >= lastT) total - lastT else total
            accM += if (mob >= lastM) mob - lastM else mob
        }
        p.edit().putString("uDay", day).putLong("uAccT", accT).putLong("uAccM", accM).putLong("uLastT", total).putLong("uLastM", mob).apply()
        return Day((accT - accM).coerceAtLeast(0), accM)
    }

    fun fmt(b: Long): String = when {
        b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024 * 1024))
        b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024))
        else -> "${b / 1024} KB"
    }
}

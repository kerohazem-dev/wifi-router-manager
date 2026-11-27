package com.kerohazem.routerguard

import org.json.JSONObject

/** Per-device rule. All times are epoch millis. */
data class Policy(
    val mac: String,
    var name: String = "",
    var ip: String = "",
    var dailyLimitMin: Int = -1,     // -1 = no limit
    var usedSec: Long = 0,           // online seconds counted today
    var day: String = "",            // yyyyMMdd of usedSec
    var sessionEnd: Long = 0,        // >0 = temporary session ends then
    var blocked: Boolean = false,
    var lastSeen: Long = 0,
    var unblockAt: Long = 0,         // >0 = auto-unblock at this time (one shot)
) {
    fun toJson() = JSONObject().put("mac", mac).put("name", name).put("ip", ip).put("limit", dailyLimitMin)
        .put("used", usedSec).put("day", day).put("session", sessionEnd).put("blocked", blocked).put("seen", lastSeen).put("unblockAt", unblockAt)

    companion object {
        fun fromJson(o: JSONObject) = Policy(
            o.getString("mac"), o.optString("name"), o.optString("ip"), o.optInt("limit", -1),
            o.optLong("used"), o.optString("day"), o.optLong("session"), o.optBoolean("blocked"), o.optLong("seen"), o.optLong("unblockAt"),
        )
    }
}

/**
 * Pure decision logic, kept free of Android so it is unit-tested.
 * Returns what to do with the device on this tick.
 */
enum class Action { NONE, BLOCK, UNBLOCK }

object Rules {
    /** Advance usage and decide. [elapsedSec] is the time since the previous tick, [online] if the device is connected now. */
    fun tick(p: Policy, now: Long, today: String, online: Boolean, elapsedSec: Long, limitsActive: Boolean = true): Action {
        if (p.day != today) {
            p.day = today
            p.usedSec = 0
            // A daily-limit block is lifted on a new day; a manual block (no limit set) stays.
            if (p.blocked && p.dailyLimitMin >= 0 && p.sessionEnd == 0L) { p.blocked = false; return Action.UNBLOCK }
        }
        // Scheduled auto-unblock (only once any temporary session has ended).
        if (p.unblockAt > 0 && p.sessionEnd == 0L && now >= p.unblockAt) {
            p.unblockAt = 0
            p.usedSec = 0
            if (p.blocked) { p.blocked = false; return Action.UNBLOCK }
        }
        if (p.sessionEnd > 0) {
            if (now >= p.sessionEnd) {
                p.sessionEnd = 0
                return if (!p.blocked) Action.BLOCK else Action.NONE
            }
            return if (p.blocked) Action.UNBLOCK else Action.NONE
        }
        if (!limitsActive) return Action.NONE
        if (online) p.usedSec += elapsedSec.coerceIn(0, 120)
        if (p.dailyLimitMin >= 0 && p.usedSec >= p.dailyLimitMin * 60L && !p.blocked) return Action.BLOCK
        return Action.NONE
    }
}

/** Daily on/off window for the daily limits (quiet hours). Pure so it can be unit-tested. */
object Sched {
    /** [dayOfWeek] is java.util.Calendar.DAY_OF_WEEK (1=Sunday..7=Saturday); [mask] has bit (day-1) per enabled day. */
    fun activeAt(on: Boolean, from: Int, to: Int, mask: Int, dayOfWeek: Int, minute: Int): Boolean {
        if (!on) return true
        fun d(x: Int) = (mask shr (x - 1)) and 1 == 1
        val prev = (dayOfWeek + 5) % 7 + 1
        if (from == to) return d(dayOfWeek)
        return if (from < to) d(dayOfWeek) && minute >= from && minute < to
        else (minute >= from && d(dayOfWeek)) || (minute < to && d(prev))
    }
    fun active(prefs: android.content.SharedPreferences, cal: java.util.Calendar = java.util.Calendar.getInstance()): Boolean =
        activeAt(prefs.getBoolean("sch_on", false), prefs.getInt("sch_from", 8 * 60), prefs.getInt("sch_to", 23 * 60), prefs.getInt("sch_days", 127),
            cal.get(java.util.Calendar.DAY_OF_WEEK), cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE))
    fun hm(m: Int) = String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60)
}

class PolicyStore(private val prefs: android.content.SharedPreferences) {
    @Synchronized
    fun all(): MutableMap<String, Policy> {
        val out = LinkedHashMap<String, Policy>()
        val raw = prefs.getString("policies", "{}") ?: "{}"
        val o = JSONObject(raw)
        for (k in o.keys()) out[k] = Policy.fromJson(o.getJSONObject(k))
        return out
    }

    @Synchronized
    fun save(map: Map<String, Policy>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v.toJson()) }
        prefs.edit().putString("policies", o.toString()).apply()
    }

    /** Atomic read-modify-write so the service and the screen never overwrite each other's counters. */
    @Synchronized
    fun edit(f: (MutableMap<String, Policy>) -> Unit) { val m = all(); f(m); save(m) }

    @Synchronized
    fun update(mac: String, f: (Policy) -> Unit) {
        val m = all()
        val p = m.getOrPut(mac) { Policy(mac) }
        f(p)
        save(m)
    }
}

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
) {
    fun toJson() = JSONObject().put("mac", mac).put("name", name).put("ip", ip).put("limit", dailyLimitMin)
        .put("used", usedSec).put("day", day).put("session", sessionEnd).put("blocked", blocked).put("seen", lastSeen)

    companion object {
        fun fromJson(o: JSONObject) = Policy(
            o.getString("mac"), o.optString("name"), o.optString("ip"), o.optInt("limit", -1),
            o.optLong("used"), o.optString("day"), o.optLong("session"), o.optBoolean("blocked"), o.optLong("seen"),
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
    fun tick(p: Policy, now: Long, today: String, online: Boolean, elapsedSec: Long): Action {
        if (p.day != today) {
            p.day = today
            p.usedSec = 0
            // A daily-limit block is lifted on a new day; a manual block (no limit set) stays.
            if (p.blocked && p.dailyLimitMin >= 0 && p.sessionEnd == 0L) { p.blocked = false; return Action.UNBLOCK }
        }
        if (p.sessionEnd > 0) {
            if (now >= p.sessionEnd) {
                p.sessionEnd = 0
                return if (!p.blocked) Action.BLOCK else Action.NONE
            }
            return if (p.blocked) Action.UNBLOCK else Action.NONE
        }
        if (online) p.usedSec += elapsedSec.coerceIn(0, 120)
        if (p.dailyLimitMin >= 0 && p.usedSec >= p.dailyLimitMin * 60L && !p.blocked) return Action.BLOCK
        return Action.NONE
    }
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

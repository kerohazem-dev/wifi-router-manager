package com.kerohazem.routerguard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class RouterProfile(val name: String, val host: String, val user: String, val pass: String, val adapter: String)

/** Saved routers (the user can keep several, e.g. home and family house). */
object Profiles {
    fun list(c: Context): List<RouterProfile> {
        val a = try { JSONArray(Session.prefs(c).getString("profiles", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map { val o = a.getJSONObject(it); RouterProfile(o.optString("name"), o.optString("host"), o.optString("user"), o.optString("pass"), o.optString("adapter", "auto")) }
    }
    private fun save(c: Context, l: List<RouterProfile>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("name", it.name).put("host", it.host).put("user", it.user).put("pass", it.pass).put("adapter", it.adapter)) }
        Session.prefs(c).edit().putString("profiles", a.toString()).apply()
    }
    fun upsert(c: Context, p: RouterProfile) { save(c, list(c).filter { it.host != p.host } + p) }
    fun remove(c: Context, host: String) { save(c, list(c).filter { it.host != host }) }
}

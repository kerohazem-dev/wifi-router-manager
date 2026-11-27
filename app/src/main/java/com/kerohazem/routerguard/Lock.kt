package com.kerohazem.routerguard

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** App lock: salted SHA-256 of the PIN is stored, never the PIN itself. */
object Lock {
    private fun p(c: Context) = Session.prefs(c)
    private fun hash(pin: String, salt: String) = MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    fun enabled(c: Context) = p(c).getString("pinHash", null) != null
    fun set(c: Context, pin: String) {
        val salt = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        p(c).edit().putString("pinSalt", salt).putString("pinHash", hash(pin, salt)).apply()
    }
    fun clear(c: Context) { p(c).edit().remove("pinHash").remove("pinSalt").putBoolean("bio", false).apply() }
    fun check(c: Context, pin: String): Boolean {
        val s = p(c).getString("pinSalt", "") ?: ""
        return p(c).getString("pinHash", null) == hash(pin, s)
    }
    fun bioOn(c: Context) = p(c).getBoolean("bio", false)
    fun setBio(c: Context, on: Boolean) { p(c).edit().putBoolean("bio", on).apply() }

    @Volatile var unlockedAt = 0L
    fun isUnlocked() = System.currentTimeMillis() - unlockedAt < 60_000L
    fun markUnlocked() { unlockedAt = System.currentTimeMillis() }
}

package com.kerohazem.routerguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Checks the router every 30 seconds, counts online time per device and blocks devices whose time is up. */
class EnforcerService : Service() {
    private var exec: ScheduledExecutorService? = null
    private var last = 0L
    @Volatile private var stopped = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopped = false
        startForeground(1, notification("الحماية شغالة: بتابع الأجهزة كل 30 ثانية"))
        if (exec == null) {
            exec = Executors.newSingleThreadScheduledExecutor().also {
                it.scheduleWithFixedDelay({ safeTick() }, 0, 30, TimeUnit.SECONDS)
            }
        }
        Session.prefs(this).edit().putBoolean("running", true).apply()
        return START_STICKY
    }

    override fun onDestroy() {
        stopped = true
        exec?.shutdownNow(); exec = null
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(1)
        Session.prefs(this).edit().putBoolean("running", false).apply()
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("guard", "Kero Router", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "guard")
            .setContentTitle("Kero Router").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock).setOngoing(true).build()
    }

    private fun safeTick() {
        if (stopped) return
        try { tick() } catch (e: Exception) {
            if (stopped) return
            Session.lastError = e.message ?: e.javaClass.simpleName
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(1, notification("خطأ: ${Session.lastError}"))
        }
    }

    private fun tick() {
        val wl = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "kerorouter:tick")
        wl.acquire(60_000)
        try { tickInner() } finally { if (wl.isHeld) wl.release() }
    }

    private fun tickInner() {
        if (Session.busy) return
        val now = System.currentTimeMillis()
        val elapsed = if (last == 0L) 30 else (now - last) / 1000
        last = now
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        val store = Session.store(this)
        val clients = Session.withRouter(this) { h, a -> a.clients(h) }
        val online = clients.filter { it.online }.map { it.mac }.toSet()
        val onlineNow = online
        val limitsOn = Sched.active(Session.prefs(this))
        var acts: List<Pair<Policy, Action>> = emptyList()
        store.edit { policies ->
            for (c in clients) {
                val p = policies.getOrPut(c.mac) { Policy(c.mac) }
                if (c.ip.isNotEmpty()) p.ip = c.ip
                if (c.name.isNotEmpty() && p.name.isEmpty()) p.name = c.name
                p.lastSeen = now
            }
            acts = policies.values.toList().map { p -> p to Rules.tick(p, now, today, p.mac in onlineNow, elapsed, limitsOn) }
        }
        for ((p, act) in acts) {
            when (act) {
                Action.BLOCK -> try { Session.withRouter(this) { h, a -> a.block(h, p.mac) }; store.update(p.mac) { it.blocked = true } } catch (e: Exception) { store.update(p.mac) { it.blocked = false }; Session.lastError = e.message ?: "" }
                Action.UNBLOCK -> try { Session.withRouter(this) { h, a -> a.unblock(h, p.mac) }; store.update(p.mac) { it.blocked = false } } catch (e: Exception) { store.update(p.mac) { it.blocked = true }; Session.lastError = e.message ?: "" }
                Action.NONE -> {}
            }
        }
        if (stopped) return
        Session.prefs(this).edit().putLong("lastTick", now).apply()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(1, notification((if (limitsOn) "شغال، آخر فحص " else "الحدود متوقفة بالجدول، آخر فحص ") + SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now)) + "، أونلاين: " + onlineNow.size))
    }

    companion object {
        fun start(c: Context) = c.startForegroundService(Intent(c, EnforcerService::class.java))
        fun stop(c: Context) {
            Session.prefs(c).edit().putBoolean("running", false).apply()
            c.stopService(Intent(c, EnforcerService::class.java))
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(1)
        }
    }
}

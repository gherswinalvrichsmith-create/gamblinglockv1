package com.gamblinglock

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserManager

object Lock {
    private const val CHROME = "com.android.chrome"

    private fun prefs(c: Context) =
        c.createDeviceProtectedStorageContext().getSharedPreferences("lock", Context.MODE_PRIVATE)

    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    private fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun endMillis(c: Context): Long = prefs(c).getLong("end", 0L)
    fun isActive(c: Context): Boolean = System.currentTimeMillis() < endMillis(c)
    fun isOwner(c: Context): Boolean = dpm(c).isDeviceOwnerApp(c.packageName)

    private fun restrictions(): List<String> {
        val list = mutableListOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_CONFIG_VPN,
            UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
            UserManager.DISALLOW_CONFIG_DATE_TIME,
            UserManager.DISALLOW_APPS_CONTROL,
            UserManager.DISALLOW_NETWORK_RESET,
            UserManager.DISALLOW_ADD_USER
        )
        // Debug builds keep USB debugging so you can clean up after a test lock.
        if (!BuildConfig.DEBUG) list.add(UserManager.DISALLOW_DEBUGGING_FEATURES)
        return list
    }

    /** Begin the lock. Only works once the app has been made Device Owner. */
    fun start(c: Context, endAtMillis: Long) {
        if (!isOwner(c)) return
        prefs(c).edit().putLong("end", endAtMillis).commit()
        enforce(c)
        schedule(c)
    }

    /** Apply every protection. Safe to call repeatedly (app open, boot). */
    fun enforce(c: Context) {
        if (!isActive(c) || !isOwner(c)) return
        val d = dpm(c)
        val a = admin(c)
        try {
            restrictions().forEach { d.addUserRestriction(a, it) }
            d.setUninstallBlocked(a, c.packageName, true)
            if (Build.VERSION.SDK_INT >= 30) d.setAutoTimeEnabled(a, true)
            else @Suppress("DEPRECATION") d.setAutoTimeRequired(a, true)
            // Stop Chrome from bypassing our DNS filter with its own encrypted DNS.
            d.setApplicationRestrictions(a, CHROME, Bundle().apply { putString("DnsOverHttpsMode", "off") })
            // Always-on VPN. No lockdown, so a crash never leaves you without internet.
            d.setAlwaysOnVpnPackage(a, c.packageName, false)
        } catch (e: Exception) { /* keep going; boot/open will retry */ }
        try { c.startService(Intent(c, BlockerVpnService::class.java)) } catch (e: Exception) { }
    }

    fun schedule(c: Context) {
        val end = endMillis(c)
        if (end <= System.currentTimeMillis()) return
        val pi = PendingIntent.getBroadcast(
            c, 1, Intent(c, ExpiryReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        c.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC_WAKEUP, end + 1000, pi)
    }

    fun checkExpiry(c: Context) {
        if (endMillis(c) > 0 && !isActive(c) && isOwner(c)) release(c)
    }

    /** Only ever runs after the chosen time has passed. */
    private fun release(c: Context) {
        if (isActive(c)) return
        val d = dpm(c)
        val a = admin(c)
        try {
            restrictions().forEach { d.clearUserRestriction(a, it) }
            d.setUninstallBlocked(a, c.packageName, false)
            d.setAlwaysOnVpnPackage(a, null, false)
            d.setApplicationRestrictions(a, CHROME, Bundle())
            c.stopService(Intent(c, BlockerVpnService::class.java))
        } catch (e: Exception) { }
        @Suppress("DEPRECATION") d.clearDeviceOwnerApp(c.packageName)
    }
}

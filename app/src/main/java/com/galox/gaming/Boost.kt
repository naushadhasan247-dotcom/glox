package com.galox.gaming

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/** Real phone actions that a GALOX preset runs when you press PLAY. It does not change a game's FPS or CPU/GPU clocks. */
object Boost {
    val profiles = listOf("Balanced", "Performance", "Ultra", "Max", "High Ultra", "High Max")

    data class Plan(val freeRam: Boolean, val dnd: Boolean, val timeout: Boolean, val brightness: Int?)

    fun plan(p: String) = when (p) {
        "Performance" -> Plan(true, false, false, null)
        "Ultra" -> Plan(true, true, false, null)
        "Max" -> Plan(true, true, true, null)
        "High Ultra" -> Plan(true, true, true, 70)
        "High Max" -> Plan(true, true, true, 50)
        else -> Plan(false, false, false, null)
    }

    fun needsWriteSettings(p: String) = plan(p).let { it.timeout || it.brightness != null }
    fun needsDnd(p: String) = plan(p).dnd

    fun describe(p: String): String {
        val pl = plan(p)
        val parts = mutableListOf<String>()
        if (pl.freeRam) parts += "clear background apps"
        if (pl.dnd) parts += "Do Not Disturb"
        if (pl.timeout) parts += "30 min screen timeout"
        pl.brightness?.let { parts += "brightness $it%" }
        return if (parts.isEmpty()) "No changes" else parts.joinToString(" · ")
    }

    fun effective(prefs: SharedPreferences, pkg: String): String =
        prefs.getString("profile_$pkg", null) ?: prefs.getString("global_profile", "Balanced") ?: "Balanced"

    fun enableDnd(ctx: Context, prefs: SharedPreferences): Boolean {
        if (!Dnd.granted(ctx)) return false
        if (!Dnd.isOn(ctx)) prefs.edit().putBoolean("dnd_by_galox", true).apply()
        return Dnd.set(ctx, true)
    }

    private fun clearBackground(ctx: Context, gamePkg: String) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = ctx.packageManager
        val skip = mutableSetOf(ctx.packageName, gamePkg)
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName?.let { skip += it }
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.forEach { skip += it.packageName }
        @Suppress("DEPRECATION")
        for (ai in pm.getInstalledApplications(0)) {
            if (ai.packageName in skip) continue
            if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0) continue
            try { am.killBackgroundProcesses(ai.packageName) } catch (_: Exception) { }
        }
    }

    private fun saveOriginals(ctx: Context, prefs: SharedPreferences) {
        if (prefs.getBoolean("orig_saved", false)) return
        val cr = ctx.contentResolver
        prefs.edit()
            .putInt("orig_brightness", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128))
            .putInt("orig_bmode", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC))
            .putInt("orig_timeout", Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 60000))
            .putBoolean("orig_saved", true).apply()
    }

    /** Runs the preset's real actions. Call off the main thread. */
    fun apply(ctx: Context, prefs: SharedPreferences, gamePkg: String, profile: String): String {
        val pl = plan(profile)
        val done = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        if (pl.freeRam) { clearBackground(ctx, gamePkg); done += "background apps cleared" }
        if (pl.dnd) { if (enableDnd(ctx, prefs)) done += "Do Not Disturb on" else skipped += "Do Not Disturb (allow access in Tools)" }
        if (pl.timeout || pl.brightness != null) {
            if (Settings.System.canWrite(ctx)) {
                saveOriginals(ctx, prefs)
                val cr = ctx.contentResolver
                if (pl.timeout) { Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 30 * 60 * 1000); done += "screen timeout 30 min" }
                pl.brightness?.let { b ->
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, b * 255 / 100)
                    done += "brightness $b%"
                }
            } else skipped += "brightness / timeout (allow Modify system settings)"
        }
        if (done.isEmpty() && skipped.isEmpty()) return "No changes"
        return (if (done.isNotEmpty()) "Done: ${done.joinToString(", ")}. " else "") +
            (if (skipped.isNotEmpty()) "Skipped: ${skipped.joinToString(", ")}." else "")
    }

    /** Undo what presets changed (brightness, screen timeout, Do Not Disturb). */
    fun restore(ctx: Context, prefs: SharedPreferences): String {
        val out = mutableListOf<String>()
        if (prefs.getBoolean("orig_saved", false) && Settings.System.canWrite(ctx)) {
            val cr = ctx.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, prefs.getInt("orig_brightness", 128))
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, prefs.getInt("orig_bmode", Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC))
            Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, prefs.getInt("orig_timeout", 60000))
            prefs.edit().putBoolean("orig_saved", false).apply()
            out += "brightness and screen timeout restored"
        }
        if (prefs.getBoolean("dnd_by_galox", false) && Dnd.granted(ctx)) {
            Dnd.set(ctx, false)
            prefs.edit().putBoolean("dnd_by_galox", false).apply()
            out += "Do Not Disturb off"
        }
        return if (out.isEmpty()) "Nothing to restore" else "Restored: ${out.joinToString(", ")}"
    }
}

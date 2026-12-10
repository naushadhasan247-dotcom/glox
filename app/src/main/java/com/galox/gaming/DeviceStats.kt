package com.galox.gaming

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

data class DeviceStats(
    val battery: Int, val tempC: Float, val charging: Boolean, val thermal: String,
    val ramFreeMb: Long, val ramTotalMb: Long, val storageFreeGb: Float
) {
    fun summary(): String =
        "Battery $battery%${if (charging) " (charging)" else ""} · ${"%.1f".format(tempC)}°C\n" +
        "Thermal: $thermal\nRAM free: $ramFreeMb / $ramTotalMb MB\nStorage free: ${"%.1f".format(storageFreeGb)} GB"
}

object DeviceInfo {
    /** Real readings from Android system APIs. */
    fun read(ctx: Context): DeviceStats {
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val st = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            when ((ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus) {
                0 -> "Normal"; 1 -> "Light"; 2 -> "Moderate"; 3 -> "Severe"
                4 -> "Critical"; 5 -> "Emergency"; else -> "Shutdown"
            }
        } else "N/A"
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val sf = StatFs(Environment.getDataDirectory().path)
        return DeviceStats(
            pct, temp, charging, thermal,
            mi.availMem / 1048576, mi.totalMem / 1048576,
            sf.availableBytes / 1073741824f
        )
    }

    /** Real TCP connect latency in ms (average of 3), or null if unreachable. Call off the main thread. */
    fun ping(host: String, port: Int = 443): Int? {
        val times = mutableListOf<Long>()
        repeat(3) {
            try {
                val s = Socket()
                val t = System.nanoTime()
                s.connect(InetSocketAddress(host, port), 2000)
                times += (System.nanoTime() - t) / 1_000_000
                s.close()
            } catch (_: Exception) { }
        }
        return if (times.isEmpty()) null else (times.sum() / times.size).toInt()
    }
}

object Dnd {
    private fun nm(ctx: Context) = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    fun granted(ctx: Context) = nm(ctx).isNotificationPolicyAccessGranted
    fun isOn(ctx: Context): Boolean {
        if (!granted(ctx)) return false
        val f = nm(ctx).currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }
    fun set(ctx: Context, on: Boolean): Boolean {
        if (!granted(ctx)) return false
        nm(ctx).setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return true
    }
}

@Composable
fun rememberDeviceStats(context: Context): DeviceStats {
    var s by remember { mutableStateOf(DeviceInfo.read(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            s = withContext(Dispatchers.Default) { DeviceInfo.read(context) }
        }
    }
    return s
}

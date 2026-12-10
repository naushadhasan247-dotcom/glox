package com.galox.gaming.overlay

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import com.galox.gaming.DeviceInfo
import com.galox.gaming.Boost
import com.galox.gaming.Dnd
import com.galox.gaming.record.RecorderService

class EdgePanelService : Service() {
    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: View? = null
    private var expanded = false
    private var side = "Right"
    private var size = "Small"
    private val ui = Handler(Looper.getMainLooper())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate() { super.onCreate(); wm = getSystemService(WINDOW_SERVICE) as WindowManager }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        side = intent?.getStringExtra("side") ?: side
        size = intent?.getStringExtra("size") ?: size
        startForeground(731, notification())
        showHandle()
        return START_STICKY
    }
    private fun notification(): Notification {
        val channel = "galox_edge"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel, "GALOX Edge Panel", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, channel).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("GALOX Edge Panel active").setContentText("Tap the edge handle to open gaming tools").setOngoing(true).build()
    }
    private fun params(w: Int, h: Int, y: Int = 240): WindowManager.LayoutParams {
        val gravity = if (side == "Left") Gravity.TOP or Gravity.LEFT else Gravity.TOP or Gravity.RIGHT
        return WindowManager.LayoutParams(w, h, if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { this.gravity = gravity; this.y = y }
    }
    private fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    private fun showHandle() {
        removeViews()
        val v = TextView(this).apply { text = "G"; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; background = bg(Color.rgb(117, 42, 230), 24f); setOnClickListener { showPanel() } }
        handle = v
        val width = if (size == "Small") 30 else 38
        wm.addView(v, params(width, 54))
    }

    private fun launch(intent: Intent?): Boolean {
        if (intent == null) return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    private fun showPanel() {
        if (expanded) { showHandle(); return }
        expanded = true
        handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }; handle = null
        val prefs = getSharedPreferences("galox", 0)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 12, 14, 12); background = bg(Color.rgb(14, 18, 34), 24f) }
        val head = TextView(this).apply { text = "♛  GALOX QUICK PANEL"; textSize = 14f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, 10) }
        box.addView(head)
        val info = TextView(this).apply { textSize = 11f; setTextColor(Color.rgb(24, 217, 255)); setPadding(0, 0, 0, 6); visibility = View.GONE }
        box.addView(info)
        fun show(text: String) { info.text = text; info.visibility = View.VISIBLE }
        fun action(label: String, callback: (Button) -> Unit): Button {
            val b = Button(this).apply { text = label; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(43, 35, 78)) }
            b.setOnClickListener { callback(b) }
            box.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 48).apply { bottomMargin = 5 })
            return b
        }

        action("Quick stats + ping") {
            val s = DeviceInfo.read(this).summary()
            show("$s\nPing: testing…")
            Thread {
                val p = DeviceInfo.ping("8.8.8.8")
                ui.post { show("$s\nPing: ${p?.let { "$it ms" } ?: "failed"}") }
            }.start()
        }
        action(if (Dnd.isOn(this)) "Do Not Disturb: ON (tap to turn off)" else "Do Not Disturb: OFF (tap to turn on)") { b ->
            if (!Dnd.granted(this)) {
                show("Allow Do Not Disturb access for GALOX first")
                launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } else {
                Dnd.set(this, !Dnd.isOn(this))
                b.text = if (Dnd.isOn(this)) "Do Not Disturb: ON (tap to turn off)" else "Do Not Disturb: OFF (tap to turn on)"
            }
        }
        action(if (RecorderService.running) "Stop recording" else "Recording: start in GALOX > Tools") {
            if (RecorderService.running) {
                startService(Intent(this, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
                show("Recording stopped. Saved in Movies/GALOX")
            } else show("Open GALOX > Tools > Start recording, then return to your game")
        }
        action("Aim reference values") {
            val labels = listOf("General", "Red Dot", "2x Scope", "4x Scope", "Sniper", "Shotgun")
            val defaults = listOf(92f, 88f, 82f, 76f, 48f, 90f)
            show(labels.indices.joinToString("\n") { i -> "${labels[i]}: ${prefs.getFloat("aim_$i", defaults[i]).toInt()}" })
        }
        action("Restore phone settings") { show(Boost.restore(this, prefs)) }
        action("Return to game") {
            val pkg = prefs.getString("last_game", null)
            val li = pkg?.let { packageManager.getLaunchIntentForPackage(it) }
            if (launch(li)) showHandle() else show("No game launched from GALOX yet. Press PLAY in the Games tab first.")
        }
        action("Open GALOX") { launch(packageManager.getLaunchIntentForPackage(packageName)); showHandle() }
        action("Close panel") { showHandle() }
        action("Stop GALOX panel") { stopSelf() }

        val width = if (size == "Small") 230 else 270
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val maxH = (resources.displayMetrics.heightPixels * 0.85f).toInt()
        val sv = ScrollView(this).apply { addView(box) }
        panel = sv
        wm.addView(sv, params(width, minOf(box.measuredHeight, maxH), 180))
    }
    private fun removeViews() {
        listOfNotNull(handle, panel).forEach { try { wm.removeView(it) } catch (_: Exception) {} }
        handle = null; panel = null; expanded = false
    }
    override fun onDestroy() { removeViews(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}

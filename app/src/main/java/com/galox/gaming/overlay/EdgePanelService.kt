package com.galox.gaming.overlay

import android.app.*
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.app.ActivityManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import android.view.animation.DecelerateInterpolator
import com.galox.gaming.MainActivity
import kotlin.math.abs

/** Minimal edge handle + on-demand tools. Notification intentionally contains status only. */
class EdgePanelService : Service() {
    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: View? = null
    private var side = "Right"
    private var expanded = false
    private var mode = "Balanced"
    private val modes = listOf("Balanced", "Performance", "Ultra", "Max", "High Ultra", "High Max")
    private val violet = Color.rgb(139, 61, 255)
    private val cyan = Color.rgb(24, 217, 255)
    private val dark = Color.rgb(8, 13, 28)
    override fun onCreate() { super.onCreate(); wm = getSystemService(WINDOW_SERVICE) as WindowManager }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        side = intent?.getStringExtra("side") ?: getSharedPreferences("galox", 0).getString("side", "Right") ?: "Right"
        mode = getSharedPreferences("galox", 0).getString("global_profile", "Balanced") ?: "Balanced"
        startForeground(731, statusNotification())
        showHandle()
        return START_STICKY
    }

    private fun statusNotification(): Notification {
        val channel = "galox_gaming_active"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Gaming status", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("GALOX · Gaming Active")
            .setContentText("Gaming panel is running")
            .setContentIntent(open).setOngoing(true).build()
    }

    private fun layoutParams(w: Int, h: Int, y: Int = 260): WindowManager.LayoutParams {
        val gravity = Gravity.TOP or if (side == "Left") Gravity.LEFT else Gravity.RIGHT
        return WindowManager.LayoutParams(w, h,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { this.gravity = gravity; this.y = y }
    }
    private fun shape(color: Int, radius: Float, stroke: Int = violet) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius; setStroke(2, stroke)
    }
    private fun label(value: String, size: Float = 13f, color: Int = Color.WHITE) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun showHandle() {
        removePanel()
        handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        handle = null
        // A narrow edge marker only: no logo, letter, or bulky button.
        val pill = View(this).apply {
            background = GradientDrawable().apply { setColor(Color.argb(220, 188, 139, 255)); cornerRadius = 18f; setStroke(1, cyan) }
            var downX = 0f; var downY = 0f
            setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; true }
                    MotionEvent.ACTION_MOVE -> true
                    MotionEvent.ACTION_UP -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        // Tap opens; a deliberate inward swipe also opens. Vertical movement is ignored.
                        val inward = if (side == "Right") dx < -18f else dx > 18f
                        if (inward || (abs(dx) < 18f && abs(dy) < 24f)) showPanel()
                        true
                    }
                    else -> true
                }
            }
        }
        handle = pill
        wm.addView(pill, layoutParams(7, 58))
    }

    private fun showPanel() {
        if (expanded) return
        expanded = true
        handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }; handle = null
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(13, 13, 13, 13)
            background = shape(dark, 28f, cyan)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content, FrameLayout.LayoutParams(-1, -2))
            setOnTouchListener { _, event ->
                // FLAG_WATCH_OUTSIDE_TOUCH delivers ACTION_OUTSIDE for taps anywhere beyond this panel.
                if (event.action == MotionEvent.ACTION_OUTSIDE) { showHandle(); true } else false
            }
        }
        val root = content
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("GALOX  /  GAME PANEL", 14f, cyan), LinearLayout.LayoutParams(0, -2, 1f))
        val close = Button(this).apply { text = "×"; textSize = 18f; setTextColor(Color.WHITE); isAllCaps = false; setBackgroundColor(Color.TRANSPARENT); setOnClickListener { showHandle() } }
        header.addView(close, LinearLayout.LayoutParams(42, 42)); root.addView(header)
        root.addView(label("PERFORMANCE PROFILE", 10f, Color.LTGRAY))
        val modeText = label("ACTIVE: $mode", 15f, Color.YELLOW); modeText.setPadding(0, 5, 0, 8); root.addView(modeText)
        val modeGrid = GridLayout(this).apply { columnCount = 2 }
        modes.forEach { item ->
            val b = Button(this).apply {
                text = item; isAllCaps = false; textSize = 11f; setTextColor(Color.WHITE)
                setBackground(shape(if (item == mode) Color.rgb(64, 25, 110) else Color.rgb(23, 32, 54), 16f, if (item == mode) cyan else violet))
                setOnClickListener {
                    mode = item
                    getSharedPreferences("galox", 0).edit().putString("global_profile", item).apply()
                    modeText.text = "ACTIVE: $mode"
                    Toast.makeText(this@EdgePanelService, "$item profile saved", Toast.LENGTH_SHORT).show()
                }
            }
            modeGrid.addView(b, GridLayout.LayoutParams().apply { width = 0; height = 48; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(3, 3, 3, 3) })
        }
        root.addView(modeGrid)
        root.addView(label("DEVICE STATUS", 10f, Color.LTGRAY).apply { setPadding(0, 9, 0, 4) })
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo(); am.getMemoryInfo(mem)
        val totalMb = mem.totalMem / (1024 * 1024); val availMb = mem.availMem / (1024 * 1024)
        val usedPct = if (totalMb > 0) ((totalMb - availMb) * 100 / totalMb).toInt() else 0
        root.addView(label("Device RAM: $usedPct% used  ·  ${availMb} MB free", 12f, Color.WHITE))
        root.addView(label("FPS: Not exposed by Android for this game", 11f, Color.LTGRAY).apply { setPadding(0, 4, 0, 0) })
        root.addView(label("Game FPS / ping / GPU clocks are not fabricated", 9f, Color.GRAY).apply { setPadding(0, 2, 0, 8) })
        fun action(text: String, desc: String, onClick: () -> Unit = {}) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(9, 7, 9, 7); background = shape(Color.rgb(19, 29, 49), 15f, Color.rgb(57, 73, 115)); setOnClickListener { onClick() } }
            row.addView(label(text, 12f, Color.WHITE)); row.addView(label(desc, 9f, Color.LTGRAY))
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 5 })
        }
        action("One Tap Boost", "Opens Android app settings; no forced CPU/GPU overclock") {
            try { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
        action("Screen Recorder", "Start from GALOX app to grant Android screen-capture consent") {
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i)
        }
        action("Aim & Sensitivity", "Saved reference profiles · no aimbot or touch injection") {
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i)
        }
        val footer = Button(this).apply { text = "CLOSE PANEL"; isAllCaps = false; setTextColor(Color.WHITE); setBackground(shape(Color.rgb(48, 22, 91), 18f, cyan)); setOnClickListener { showHandle() } }
        root.addView(footer, LinearLayout.LayoutParams(-1, 46).apply { topMargin = 9 })
        panel = scroll
        val params = layoutParams(286, (resources.displayMetrics.heightPixels * 0.78f).toInt(), 110).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }
        scroll.alpha = 0f
        scroll.translationX = if (side == "Right") 34f else -34f
        wm.addView(scroll, params)
        scroll.animate().alpha(1f).translationX(0f).setDuration(145).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun removePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        expanded = false
    }
    private fun removeAll() { removePanel(); handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }; handle = null }
    override fun onDestroy() { removeAll(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}

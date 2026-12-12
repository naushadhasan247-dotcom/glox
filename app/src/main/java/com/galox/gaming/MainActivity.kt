package com.galox.gaming

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.galox.gaming.overlay.EdgePanelService
import com.galox.gaming.recording.ScreenRecorderService
import android.media.projection.MediaProjectionManager
import android.Manifest

private val Ink = Color(0xFF04060F)
private val Panel = Color(0xFF101728)
private val Violet = Color(0xFF8B3DFF)
private val Cyan = Color(0xFF00E5FF)
private val Gold = Color(0xFFFFD700)
private val profiles = listOf("Balanced", "Performance", "Ultra", "Ultra Max", "Max", "High Ultra", "High Max")
data class GameItem(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestScreenCapture() else Toast.makeText(this, "Microphone permission is required for commentary", Toast.LENGTH_LONG).show()
    }
    private val captureConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val service = Intent(this, ScreenRecorderService::class.java).apply {
                action = ScreenRecorderService.ACTION_START
                putExtra(ScreenRecorderService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenRecorderService.EXTRA_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, service)
            Toast.makeText(this, "GALOX VIP Screen Recorder Started", Toast.LENGTH_SHORT).show()
        }
    }
    fun beginScreenRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) micPermission.launch(Manifest.permission.RECORD_AUDIO)
        else requestScreenCapture()
    }
    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureConsent.launch(manager.createScreenCaptureIntent())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        setContent { GaloxApp(this) }
    }
}

@Composable
fun GaloxApp(activity: Activity) {
    val context = activity
    val prefs = remember { context.getSharedPreferences("galox", 0) }
    var page by remember { mutableStateOf("Dashboard") }
    var side by remember { mutableStateOf(prefs.getString("side", "Right") ?: "Right") }
    var size by remember { mutableStateOf(prefs.getString("size", "Small") ?: "Small") }
    var games by remember { mutableStateOf(loadGames(context.packageManager, prefs.getStringSet("games", emptySet()) ?: emptySet())) }
    var notice by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var selectedGame by remember { mutableStateOf<GameItem?>(null) }
    var search by remember { mutableStateOf("") }
    var performance by remember { mutableStateOf(prefs.getString("global_profile", "Balanced") ?: "Balanced") }

    fun saveGames(list: List<GameItem>) { games = list; prefs.edit().putStringSet("games", list.map { it.packageName }.toSet()).apply() }

    MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Cyan, background = Ink, surface = Panel)) {
        Row(Modifier.fillMaxSize().background(Ink)) {
            NavigationRail(containerColor = Color(0xFF070B16)) {
                listOf("Dashboard", "Games", "Aim", "Edge", "Tools", "VIP").forEach { item ->
                    NavigationRailItem(selected = page == item, onClick = { page = item },
                        icon = { Icon(when(item) { "Dashboard" -> Icons.Default.Dashboard; "Games" -> Icons.Default.SportsEsports; "Edge" -> Icons.Default.Tune; "Aim" -> Icons.Default.TrackChanges; "Tools" -> Icons.Default.Build; "VIP" -> Icons.Default.WorkspacePremium; else -> Icons.Default.Home }, item, tint = if(item == "VIP" || item == "Dashboard") Gold else LocalContentColor.current) },
                        label = { Text(item, fontSize = 9.sp, color = if(item == "VIP" || item == "Dashboard") Gold else Color.LightGray) })
                }
            }
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("♛", color = Gold, fontSize = 28.sp)
                    Spacer(Modifier.width(6.dp))
                    Text("GALOX", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(6.dp))
                    Surface(color = Gold, shape = RoundedCornerShape(6.dp)) {
                        Text(" VIP ", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.weight(1f)); Text("PREMIUM DASHBOARD", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
                when(page) {
                    "Dashboard" -> {
                        Text("DEVICE HEALTH & HARDWARE STATUS", color = Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Real system metrics: RAM, Battery level, and Storage availability.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))

                        // Real RAM Info
                        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                        val memInfo = android.app.ActivityManager.MemoryInfo()
                        am.getMemoryInfo(memInfo)
                        val totalRamMb = memInfo.totalMem / (1024 * 1024)
                        val availRamMb = memInfo.availMem / (1024 * 1024)
                        val usedRamMb = totalRamMb - availRamMb
                        val ramPercent = if (totalRamMb > 0) ((usedRamMb * 100) / totalRamMb).toInt() else 0

                        // Real Battery Info
                        val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
                        val batteryPct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)

                        // Real Storage Info
                        val stat = StatFs(Environment.getDataDirectory().path)
                        val totalStorageGb = stat.totalBytes / (1024 * 1024 * 1024)
                        val freeStorageGb = stat.availableBytes / (1024 * 1024 * 1024)

                        LazyColumn(Modifier.weight(1f)) {
                            item {
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                                    Column(Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Memory, null, tint = Cyan, modifier = Modifier.size(28.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text("RAM Usage: $ramPercent% ($usedRamMb MB / $totalRamMb MB)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text("Available RAM: $availRamMb MB free", color = Color.LightGray, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                                    Column(Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.BatteryChargingFull, null, tint = Gold, modifier = Modifier.size(28.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text("Battery Level: $batteryPct%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text("Real hardware battery status", color = Color.LightGray, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                                    Column(Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Storage, null, tint = Cyan, modifier = Modifier.size(28.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text("Internal Storage: ${freeStorageGb} GB free / ${totalStorageGb} GB total", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text("Device storage capacity", color = Color.LightGray, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                Text("QUICK SYSTEM CONTROLS", color = Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                                        } catch (_: Exception) { notice = "Could not open settings" }
                                    }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                                        Icon(Icons.Default.DoNotDisturb, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("DND / Sound", fontSize = 12.sp)
                                    }
                                    Button(onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                                        } catch (_: Exception) { notice = "Could not open display settings" }
                                    }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                                        Icon(Icons.Default.DisplaySettings, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Display Settings", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    "VIP" -> {
                        Text("GALOX VIP MEMBERSHIP", color = Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Unlock unlimited multi-game profiles, advanced sensitivity presets & priority recording.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(14.dp))
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.WorkspacePremium, null, tint = Gold, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text("VIP Lifetime Active", color = Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text("All premium gaming features unlocked", color = Color.LightGray, fontSize = 12.sp)
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                StatusCard("Custom Payment / UPI Address", "https://rzp.io/l/galox-vip", true)
                                StatusCard("Telegram Support Channel", "https://t.me/galox_support", true)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/galox_support"))
                                        context.startActivity(intent)
                                    } catch (_: Exception) { notice = "Could not open link" }
                                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                                    Icon(Icons.Default.SupportAgent, null); Text("  Contact VIP Support")
                                }
                            }
                        }
                    }
                    "Games" -> {
                        Text("VIP GAME LIBRARY & LAUNCHER", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Launch Free Fire or any installed game quickly.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(Modifier.weight(1f)) {
                            items(games, key = { it.packageName }) { game ->
                                val gameProfile = prefs.getString("profile_${game.packageName}", "Ultra Max") ?: "Ultra Max"
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) { Text(game.label, color = Color.White, fontWeight = FontWeight.SemiBold); Text(game.packageName, color = Color.Gray, fontSize = 9.sp) }
                                            TextButton(onClick = { selectedGame = game }) { Text("PROFILE", color = Cyan) }
                                            IconButton(onClick = { saveGames(games.filterNot { it.packageName == game.packageName }) }) { Icon(Icons.Default.Delete, "Remove", tint = Color.LightGray) }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("VIP Profile: $gameProfile", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                            Button(onClick = {
                                                prefs.edit().putString("global_profile", gameProfile).apply()
                                                val launch = context.packageManager.getLaunchIntentForPackage(game.packageName)
                                                if (launch != null) {
                                                    context.startActivity(launch)
                                                    notice = "🚀 Launching ${game.label}!"
                                                } else notice = "App launch activity not found"
                                            }, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text("LAUNCH GAME") }
                                        }
                                    }
                                }
                            }
                        }
                        Button(onClick = { search = ""; showPicker = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("  Add / Select Games") }
                    }
                    "Aim" -> {
                        Text("PRO AIM & SENSITIVITY", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Fine-tune reference slider values for precision gameplay.", color = Color.LightGray, fontSize = 11.sp)
                        Spacer(Modifier.height(10.dp))
                        val aimKeys = listOf("General Pro", "Red Dot VIP", "2x Scope", "4x Scope", "Sniper Scope", "Shotgun Master")
                        LazyColumn(Modifier.weight(1f)) {
                            items(aimKeys.size) { index ->
                                val label = aimKeys[index]
                                var value by remember { mutableFloatStateOf(prefs.getFloat("aim_$index", listOf(95f, 90f, 85f, 80f, 50f, 92f)[index])) }
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) { Text(label, color = Color.White, modifier = Modifier.weight(1f)); Text(value.toInt().toString(), color = Gold, fontWeight = FontWeight.Bold) }
                                        Slider(value = value, onValueChange = { value = it }, onValueChangeFinished = { prefs.edit().putFloat("aim_$index", value).apply() }, valueRange = 0f..100f)
                                    }
                                }
                            }
                        }
                    }
                    "Edge" -> {
                        Text("VIP EDGE SIDEBAR", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Custom floating edge handle for quick gaming overlay access.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = side == "Left", onClick = { side = "Left"; prefs.edit().putString("side", side).apply() }, label = { Text("Left edge") }); FilterChip(selected = side == "Right", onClick = { side = "Right"; prefs.edit().putString("side", side).apply() }, label = { Text("Right edge") }) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = size == "Small", onClick = { size = "Small"; prefs.edit().putString("size", size).apply() }, label = { Text("Small") }); FilterChip(selected = size == "Medium", onClick = { size = "Medium"; prefs.edit().putString("size", size).apply() }, label = { Text("Medium") }) }
                        Button(onClick = { if (!Settings.canDrawOverlays(context)) context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) else { ContextCompat.startForegroundService(context, Intent(context, EdgePanelService::class.java).putExtra("side", side).putExtra("size", size)); notice = "VIP Edge Sidebar Started" } }, modifier = Modifier.fillMaxWidth()) { Text("Enable Edge Sidebar") }
                        OutlinedButton(onClick = { context.stopService(Intent(context, EdgePanelService::class.java)); notice = "Sidebar stopped" }, modifier = Modifier.fillMaxWidth()) { Text("Stop Sidebar") }
                    }
                    "Tools" -> {
                        Text("PREMIUM GAMING TOOLS", color = Cyan, fontWeight = FontWeight.Bold)
                        StatusCard("Multi-game library", "Unlimited installed apps support", true)
                        StatusCard("Per-game VIP profiles", "Custom preset per app", true)
                        StatusCard("Screen Recorder", "High bitrate video + mic commentary to Movies/GALOX", true)
                        Button(onClick = { (activity as? MainActivity)?.beginScreenRecording() }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.FiberManualRecord, null); Text("  Start Screen Recording")
                        }
                        OutlinedButton(onClick = {
                            ContextCompat.startForegroundService(context, Intent(context, ScreenRecorderService::class.java).setAction(ScreenRecorderService.ACTION_STOP))
                            notice = "Stopping recording…"
                        }, modifier = Modifier.fillMaxWidth()) { Text("Stop Recording") }
                    }
                }
                if (notice.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(notice, color = Cyan, fontSize = 11.sp) }
            }
        }
        if (showPicker) {
            val installed = remember { findLaunchableApps(context.packageManager) }
            val filtered = installed.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
            AlertDialog(onDismissRequest = { showPicker = false }, containerColor = Panel,
                title = { Text("Select installed apps", color = Color.White) },
                text = {
                    Column(Modifier.fillMaxWidth()) {
                        OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search apps") })
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.heightIn(max = 390.dp)) {
                            items(filtered, key = { it.packageName }) { app ->
                                val checked = games.any { it.packageName == app.packageName }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Checkbox(checked = checked, onCheckedChange = { yes -> saveGames(if (yes) (games + app).distinctBy { it.packageName } else games.filterNot { it.packageName == app.packageName }) })
                                    Column { Text(app.label, color = Color.White, fontSize = 13.sp); Text(app.packageName, color = Color.Gray, fontSize = 9.sp) }
                                }
                            }
                        }
                    }
                }, confirmButton = { TextButton(onClick = { showPicker = false }) { Text("DONE", color = Cyan) } })
        }
        selectedGame?.let { game ->
            var chosen by remember(game.packageName) { mutableStateOf(prefs.getString("profile_${game.packageName}", "Ultra Max") ?: "Ultra Max") }
            AlertDialog(onDismissRequest = { selectedGame = null }, containerColor = Panel,
                title = { Text("${game.label} VIP profile", color = Color.White) },
                text = { Column { Text("Choose a VIP preset for this app.", color = Color.LightGray, fontSize = 12.sp); profiles.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = chosen == p, onClick = { chosen = p }); Text(p, color = Color.White) } } } },
                confirmButton = { TextButton(onClick = { prefs.edit().putString("profile_${game.packageName}", chosen).apply(); selectedGame = null; notice = "${game.label}: $chosen saved" }) { Text("SAVE", color = Cyan) } })
        }
    }
}

@Composable private fun StatusCard(title: String, detail: String, active: Boolean) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (active) Icons.Default.CheckCircle else Icons.Default.Info, null, tint = if (active) Gold else Cyan)
            Spacer(Modifier.width(10.dp)); Column { Text(title, color = Color.White, fontWeight = FontWeight.Bold); Text(detail, color = Color.LightGray, fontSize: 11.sp) }
        }
    }
}

private fun findLaunchableApps(pm: PackageManager): List<GameItem> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    @Suppress("DEPRECATION") val resolved = pm.queryIntentActivities(intent, 0)
    return resolved.mapNotNull { ri ->
        val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == "com.galox.gaming") return@mapNotNull null
        GameItem(ri.loadLabel(pm).toString(), pkg)
    }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
}
private fun loadGames(pm: PackageManager, saved: Set<String>): List<GameItem> = saved.mapNotNull { pkg ->
    try { GameItem(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), pkg) } catch (_: Exception) { null }
}

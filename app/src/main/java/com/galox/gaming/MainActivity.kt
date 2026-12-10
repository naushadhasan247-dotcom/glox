package com.galox.gaming

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

private val Ink = Color(0xFF070A16)
private val Panel = Color(0xFF121A2C)
private val Violet = Color(0xFF963DFF)
private val Cyan = Color(0xFF18D9FF)
private val Gold = Color(0xFFFFC857)
private val profiles = Boost.profiles
data class GameItem(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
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
    var page by remember { mutableStateOf("Home") }
    var side by remember { mutableStateOf(prefs.getString("side", "Right") ?: "Right") }
    var size by remember { mutableStateOf(prefs.getString("size", "Small") ?: "Small") }
    var games by remember { mutableStateOf(loadGames(context.packageManager, prefs.getStringSet("games", emptySet()) ?: emptySet())) }
    var notice by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var selectedGame by remember { mutableStateOf<GameItem?>(null) }
    var profileTick by remember { mutableIntStateOf(0) }
    var performance by remember { mutableStateOf(prefs.getString("global_profile", "Balanced") ?: "Balanced") }
    fun saveGames(list: List<GameItem>) { games = list; prefs.edit().putStringSet("games", list.map { it.packageName }.toSet()).apply() }
    fun play(game: GameItem) {
        val launch = context.packageManager.getLaunchIntentForPackage(game.packageName)
        if (launch == null) { notice = "App launch activity not found"; return }
        prefs.edit().putString("last_game", game.packageName).apply()
        val profile = Boost.effective(prefs, game.packageName)
        val autoDnd = prefs.getBoolean("dnd_on_play", false)
        Thread {
            val msg = Boost.apply(context, prefs, game.packageName, profile)
            if (autoDnd) Boost.enableDnd(context, prefs)
            context.runOnUiThread {
                if (profile != "Balanced") notice = "$profile: $msg"
                context.startActivity(launch)
            }
        }.start()
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Cyan, background = Ink, surface = Panel)) {
        Row(Modifier.fillMaxSize().background(Ink)) {
            NavigationRail(containerColor = Color(0xFF0B1020)) {
                listOf("Home", "Games", "Aim", "Edge", "Tools").forEach { item ->
                    NavigationRailItem(selected = page == item, onClick = { page = item },
                        icon = { Icon(when(item) { "Games" -> Icons.Default.SportsEsports; "Edge" -> Icons.Default.Tune; "Aim" -> Icons.Default.TrackChanges; "Tools" -> Icons.Default.Build; else -> Icons.Default.Dashboard }, item) },
                        label = { Text(item, fontSize = 10.sp) })
                }
            }
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("♛", color = Gold, fontSize = 27.sp)
                    Spacer(Modifier.width(8.dp)); Text("GALOX", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.weight(1f)); Text("NATIVE GAMING", color = Cyan, fontSize = 10.sp)
                }
                Spacer(Modifier.height(16.dp))
                when(page) {
                    "Games" -> {
                        Text("GAME LIBRARY", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Add multiple installed apps and keep a separate profile for each.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(Modifier.weight(1f)) {
                            items(games, key = { it.packageName }) { game ->
                                val gameProfile = profileTick.let { Boost.effective(prefs, game.packageName) }
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) { Text(game.label, color = Color.White, fontWeight = FontWeight.SemiBold); Text(game.packageName, color = Color.Gray, fontSize = 9.sp) }
                                            TextButton(onClick = { selectedGame = game }) { Text("PROFILE", color = Cyan) }
                                            IconButton(onClick = { saveGames(games.filterNot { it.packageName == game.packageName }) }) { Icon(Icons.Default.Delete, "Remove", tint = Color.LightGray) }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("${gameProfile.uppercase()} PROFILE", color = Gold, fontSize = 9.sp, modifier = Modifier.weight(1f))
                                            Button(onClick = { play(game) }, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) { Text("PLAY") }
                                        }
                                    }
                                }
                            }
                        }
                        Button(onClick = { search = ""; showPicker = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("  Add / Select Games") }
                    }
                    "Aim" -> {
                        Text("MANUAL AIM & SWIPE PROFILES", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Saved here and shown over your game from the Edge panel. Set them manually inside your game. No aimbot, auto-fire, macros or touch injection.", color = Color.LightGray, fontSize = 11.sp)
                        Spacer(Modifier.height(10.dp))
                        val aimKeys = listOf("General", "Red Dot", "2x Scope", "4x Scope", "Sniper Scope", "Shotgun / Precision")
                        LazyColumn(Modifier.weight(1f)) {
                            items(aimKeys.size) { index ->
                                val label = aimKeys[index]
                                var value by remember { mutableFloatStateOf(prefs.getFloat("aim_$index", listOf(92f, 88f, 82f, 76f, 48f, 90f)[index])) }
                                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) { Text(label, color = Color.White, modifier = Modifier.weight(1f)); Text(value.toInt().toString(), color = Cyan, fontWeight = FontWeight.Bold) }
                                        Slider(value = value, onValueChange = { value = it }, onValueChangeFinished = { prefs.edit().putFloat("aim_$index", value).apply() }, valueRange = 0f..100f)
                                    }
                                }
                            }
                        }
                    }
                    "Edge" -> {
                        Text("EDGE SIDEBAR", color = Cyan, fontWeight = FontWeight.Bold)
                        Text("Compact floating G handle. Allow display-over-other-apps permission before starting.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = side == "Left", onClick = { side = "Left"; prefs.edit().putString("side", side).apply() }, label = { Text("Left edge") }); FilterChip(selected = side == "Right", onClick = { side = "Right"; prefs.edit().putString("side", side).apply() }, label = { Text("Right edge") }) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = size == "Small", onClick = { size = "Small"; prefs.edit().putString("size", size).apply() }, label = { Text("Small") }); FilterChip(selected = size == "Medium", onClick = { size = "Medium"; prefs.edit().putString("size", size).apply() }, label = { Text("Medium") }) }
                        Button(onClick = { if (!Settings.canDrawOverlays(context)) context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) else { ContextCompat.startForegroundService(context, Intent(context, EdgePanelService::class.java).putExtra("side", side).putExtra("size", size)); notice = "GALOX Edge handle started" } }, modifier = Modifier.fillMaxWidth()) { Text("Enable Edge Sidebar") }
                        OutlinedButton(onClick = { context.stopService(Intent(context, EdgePanelService::class.java)); notice = "Edge Sidebar stopped" }, modifier = Modifier.fillMaxWidth()) { Text("Stop Sidebar") }
                    }
                    "Tools" -> {
                        var sub by remember { mutableStateOf("Tools") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = sub == "Tools", onClick = { sub = "Tools" }, label = { Text("Tools") })
                            FilterChip(selected = sub == "Voice", onClick = { sub = "Voice" }, label = { Text("Voice Studio") })
                        }
                        if (sub == "Voice") VoicePage(context) { notice = it } else ToolsPage(context, prefs) { notice = it }
                    }
                    else -> {
                        Text("GAMING COMMAND CENTER", color = Cyan, fontWeight = FontWeight.Bold)
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(17.dp)) {
                                Text("GALOX EDGE", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("Your games. One compact panel.", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text("Launch games, keep per-game profiles and call the floating sidebar over gameplay.", color = Color.LightGray, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("GLOBAL PERFORMANCE PRESET", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        profiles.forEach { preset ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                RadioButton(selected = performance == preset, onClick = { performance = preset; prefs.edit().putString("global_profile", preset).apply(); profileTick++ })
                                Text(preset, color = Color.White, modifier = Modifier.weight(1f))
                                if (performance == preset) Text("ACTIVE", color = Cyan, fontSize = 9.sp)
                            }
                        }
                        Text("When you press PLAY the preset really runs: ${Boost.describe(performance).lowercase()}. Android does not allow this app to force another game's FPS, CPU/GPU clocks or graphics quality.", color = Color.Gray, fontSize = 10.sp)
                        Spacer(Modifier.height(8.dp))
                        StatusCard("Game Library", "${games.size} selected apps", true)
                        StatusCard("Edge Sidebar", "$side side · ${size.lowercase()} handle", true)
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
            var chosen by remember(game.packageName) { mutableStateOf(Boost.effective(prefs, game.packageName)) }
            AlertDialog(onDismissRequest = { selectedGame = null }, containerColor = Panel,
                title = { Text("${game.label} profile", color = Color.White) },
                text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { Text("Choose what GALOX does on your phone when you press PLAY.", color = Color.LightGray, fontSize = 12.sp); profiles.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = chosen == p, onClick = { chosen = p }); Column { Text(p, color = Color.White); Text(Boost.describe(p), color = Color.Gray, fontSize = 9.sp) } } } } },
                confirmButton = { TextButton(onClick = {
                    prefs.edit().putString("profile_${game.packageName}", chosen).apply()
                    if (Boost.needsDnd(chosen) && !Dnd.granted(context)) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); notice = "Allow Do Not Disturb access for GALOX, then press PLAY" }
                    else if (Boost.needsWriteSettings(chosen) && !Settings.System.canWrite(context)) { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))); notice = "Allow Modify system settings for GALOX, then press PLAY" }
                    else notice = "${game.label}: $chosen profile saved"
                    profileTick++; selectedGame = null }) { Text("SAVE", color = Cyan) } })
        }
    }
}

@Composable fun StatusCard(title: String, detail: String, active: Boolean) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (active) Icons.Default.CheckCircle else Icons.Default.Info, null, tint = if (active) Cyan else Gold)
            Spacer(Modifier.width(10.dp)); Column { Text(title, color = Color.White, fontWeight = FontWeight.Bold); Text(detail, color = Color.LightGray, fontSize = 11.sp) }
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

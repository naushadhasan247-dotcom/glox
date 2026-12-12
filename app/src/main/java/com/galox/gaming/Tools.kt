package com.galox.gaming

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.galox.gaming.record.RecorderService
import kotlinx.coroutines.delay
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Cyan = Color(0xFF18D9FF)
private val Panel = Color(0xFF121A2C)

@Composable
private fun SwitchCard(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(detail, color = Color.LightGray, fontSize = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun ToolStatusCard(title: String, detail: String, active: Boolean) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(detail, color = Color.LightGray, fontSize = 11.sp)
            }
            Text("●", color = if (active) Cyan else Color.Gray, fontSize = 14.sp)
        }
    }
}

@Composable
fun ColumnScope.ToolsPage(context: Context, prefs: SharedPreferences, onNotice: (String) -> Unit) {
    val stats = rememberDeviceStats(context)
    val scope = rememberCoroutineScope()
    var ping by remember { mutableStateOf("Not tested yet") }
    var pinging by remember { mutableStateOf(false) }
    var dndNow by remember { mutableStateOf(Dnd.isOn(context)) }
    var dndOnPlay by remember { mutableStateOf(prefs.getBoolean("dnd_on_play", false)) }

    fun askDndAccess() {
        onNotice("Allow Do Not Disturb access for GALOX, then come back and switch it on")
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    var recMic by remember { mutableStateOf(prefs.getBoolean("rec_mic", true)) }
    var recLand by remember { mutableStateOf(prefs.getBoolean("rec_land", true)) }
    var recOn by remember { mutableStateOf(RecorderService.running) }
    var recMsg by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            recOn = RecorderService.running
            recMsg = if (RecorderService.lastError.isNotEmpty()) RecorderService.lastError
            else if (RecorderService.lastSaved.isNotEmpty()) "Saved: ${RecorderService.lastSaved}" else ""
            delay(500)
        }
    }
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            RecorderService.lastError = ""; RecorderService.lastSaved = ""
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_START)
                    .putExtra("code", r.resultCode).putExtra("data", data)
                    .putExtra("mic", recMic).putExtra("land", recLand)
            )
            onNotice("Recording started. Open your game. Stop from the Edge panel or the notification.")
        } else onNotice("Screen capture permission denied")
    }
    fun startProjection() {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startProjection() else onNotice("Microphone permission is needed to record audio")
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text("GAMING TOOLS", color = Cyan, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("Screen recorder", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Records the screen with game sound and your mic, saved in Movies/GALOX.", color = Color.LightGray, fontSize = 11.sp)
                Text("To also record other players' voices: put the phone call/voice chat on SPEAKER (not headphones) so the mic can hear them. Game sound is captured directly if the game allows it.", color = Color.Gray, fontSize = 9.sp)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Record my mic", color = Color.White, modifier = Modifier.weight(1f)); Switch(checked = recMic, onCheckedChange = { recMic = it; prefs.edit().putBoolean("rec_mic", it).apply() }, enabled = !recOn) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Landscape (for games)", color = Color.White, modifier = Modifier.weight(1f)); Switch(checked = recLand, onCheckedChange = { recLand = it; prefs.edit().putBoolean("rec_land", it).apply() }, enabled = !recOn) }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    if (recOn) context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) micPerm.launch(Manifest.permission.RECORD_AUDIO)
                    else startProjection()
                }) { Text(if (recOn) "Stop recording" else "Start recording") }
                if (recMsg.isNotEmpty()) Text(recMsg, color = Cyan, fontSize = 10.sp)
            }
        }
        ToolStatusCard("Battery & temperature", "${stats.battery}% · ${"%.1f".format(stats.tempC)}°C${if (stats.charging) " · charging" else ""}", true)
        ToolStatusCard("Thermal state", "${stats.thermal} (reported by Android)", true)
        ToolStatusCard("Memory", "${stats.ramFreeMb} MB free of ${stats.ramTotalMb} MB · storage ${"%.1f".format(stats.storageFreeGb)} GB free", true)
        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("Network ping", color = Color.White, fontWeight = FontWeight.Bold)
                Text(ping, color = Color.LightGray, fontSize = 11.sp)
                Text("Measures your internet latency (Google / Cloudflare), not a specific game server.", color = Color.Gray, fontSize = 9.sp)
                Spacer(Modifier.height(6.dp))
                Button(enabled = !pinging, onClick = {
                    pinging = true; ping = "Testing…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { DeviceInfo.ping("8.8.8.8") to DeviceInfo.ping("1.1.1.1") }
                        ping = "Google ${r.first?.let { "$it ms" } ?: "failed"} · Cloudflare ${r.second?.let { "$it ms" } ?: "failed"}"
                        pinging = false
                    }
                }) { Text("Test ping") }
            }
        }
        SwitchCard("Do Not Disturb now", "Silence calls and notifications while you play", dndNow) { on ->
            if (!Dnd.granted(context)) askDndAccess() else { Dnd.set(context, on); dndNow = Dnd.isOn(context) }
        }
        SwitchCard("Auto Do Not Disturb on PLAY", "Turns Do Not Disturb on when you launch a game from GALOX", dndOnPlay) { on ->
            if (on && !Dnd.granted(context)) askDndAccess()
            else { dndOnPlay = on; prefs.edit().putBoolean("dnd_on_play", on).apply() }
        }
        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("Restore phone settings", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Undo the brightness, screen timeout and Do Not Disturb changes made by a preset", color = Color.LightGray, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Button(onClick = { onNotice(Boost.restore(context, prefs)); dndNow = Dnd.isOn(context) }) { Text("Restore") }
            }
        }
    }
}

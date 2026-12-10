package com.galox.gaming

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class VoiceFx(val label: String) {
    NORMAL("Normal"), DEEP("Deep"), HEAVY("Monster"), HIGH("High"),
    CHILD("Child"), ROBOT("Robot"), ECHO("Echo")
}

private const val RATE = 16000

/** Real pitch shifter (two crossfaded delay-line taps). */
private class PitchShifter(private val ratio: Float, private val window: Int = 1024) {
    private val buf = FloatArray(4096)
    private var w = 0
    private var phase = 0f
    fun process(x: Float): Float {
        buf[w] = x
        phase += (1f - ratio) / window
        if (phase >= 1f) phase -= 1f
        if (phase < 0f) phase += 1f
        val p2 = (phase + 0.5f) % 1f
        val g1 = 1f - abs(2f * phase - 1f)
        val g2 = 1f - abs(2f * p2 - 1f)
        val out = read(phase * window) * g1 + read(p2 * window) * g2
        w = (w + 1) % buf.size
        return out
    }
    private fun read(delay: Float): Float {
        var pos = w - delay
        while (pos < 0f) pos += buf.size
        val i = pos.toInt() % buf.size
        val f = pos - pos.toInt()
        return buf[i] + (buf[(i + 1) % buf.size] - buf[i]) * f
    }
}

private class FxChain(fx: VoiceFx) {
    private val ratio = when (fx) {
        VoiceFx.DEEP -> 0.78f; VoiceFx.HEAVY -> 0.6f; VoiceFx.HIGH -> 1.3f; VoiceFx.CHILD -> 1.6f
        else -> 1f
    }
    private val shifter = if (ratio != 1f) PitchShifter(ratio) else null
    private val robot = fx == VoiceFx.ROBOT
    private val echo = fx == VoiceFx.ECHO
    private val echoBuf = FloatArray(RATE / 4)
    private var ei = 0
    private var phase = 0.0
    fun process(x: Float): Float {
        var y = shifter?.process(x) ?: x
        if (robot) {
            phase += 2 * PI * 50 / RATE
            if (phase > 2 * PI) phase -= 2 * PI
            y = 0.5f * y + 0.5f * y * sin(phase).toFloat() * 1.6f
        }
        if (echo) {
            val d = echoBuf[ei]
            val o = y + 0.45f * d
            echoBuf[ei] = y + 0.4f * d
            ei = (ei + 1) % echoBuf.size
            y = o
        }
        return y.coerceIn(-1f, 1f)
    }
}

private fun toShort(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()

class VoiceEngine {
    @Volatile var fx: VoiceFx = VoiceFx.NORMAL
    @Volatile private var live = false
    @Volatile private var recording = false
    @Volatile private var playing = false
    @Volatile private var recorded = ShortArray(0)
    private val main = Handler(Looper.getMainLooper())

    fun hasRecording() = recorded.isNotEmpty()

    @SuppressLint("MissingPermission")
    private fun newRecord(): AudioRecord {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(
            MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(min, 4096)
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); throw IllegalStateException("Microphone is busy or unavailable") }
        return r
    }

    private fun newTrack(): AudioTrack {
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(max(min, 4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    /** Mic -> effect -> speaker/headphones, in real time. Use headphones to avoid feedback. */
    fun startLive(onError: (String) -> Unit) {
        if (live || recording || playing) return
        live = true
        Thread {
            var rec: AudioRecord? = null
            var trk: AudioTrack? = null
            try {
                rec = newRecord(); trk = newTrack()
                rec.startRecording(); trk.play()
                val pcm = ShortArray(512)
                var cur = fx
                var chain = FxChain(cur)
                while (live) {
                    val n = rec.read(pcm, 0, pcm.size)
                    if (n <= 0) continue
                    if (cur != fx) { cur = fx; chain = FxChain(cur) }
                    for (i in 0 until n) pcm[i] = toShort(chain.process(pcm[i] / 32768f))
                    trk.write(pcm, 0, n)
                }
            } catch (e: Exception) {
                main.post { onError(e.message ?: "Audio error") }
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                rec?.release()
                try { trk?.stop() } catch (_: Exception) {}
                trk?.release()
                live = false
            }
        }.start()
    }
    fun stopLive() { live = false }

    fun startRecord(onDone: () -> Unit, onError: (String) -> Unit) {
        if (recording || live || playing) return
        recording = true
        Thread {
            var rec: AudioRecord? = null
            try {
                rec = newRecord(); rec.startRecording()
                val out = ShortArray(RATE * 15)
                val tmp = ShortArray(1024)
                var n = 0
                while (recording && n < out.size) {
                    val r = rec.read(tmp, 0, min(tmp.size, out.size - n))
                    if (r < 0) break
                    if (r > 0) { System.arraycopy(tmp, 0, out, n, r); n += r }
                }
                recorded = out.copyOf(n)
            } catch (e: Exception) {
                main.post { onError(e.message ?: "Recording failed") }
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                rec?.release()
                recording = false
                main.post { onDone() }
            }
        }.start()
    }
    fun stopRecord() { recording = false }

    fun playRecorded(onDone: () -> Unit, onError: (String) -> Unit) {
        if (playing || live || recording || recorded.isEmpty()) return
        playing = true
        val src = recorded
        val effect = fx
        Thread {
            var trk: AudioTrack? = null
            try {
                val chain = FxChain(effect)
                val tail = if (effect == VoiceFx.ECHO) RATE else 0
                val out = ShortArray(src.size + tail)
                for (i in out.indices) out[i] = toShort(chain.process(if (i < src.size) src[i] / 32768f else 0f))
                trk = newTrack(); trk.play()
                var off = 0
                while (playing && off < out.size) {
                    val w = trk.write(out, off, min(2048, out.size - off))
                    if (w <= 0) break
                    off += w
                }
                var guard = 0
                while (playing && trk.playbackHeadPosition < out.size && guard < 600) { Thread.sleep(20); guard++ }
            } catch (e: Exception) {
                main.post { onError(e.message ?: "Playback failed") }
            } finally {
                try { trk?.stop() } catch (_: Exception) {}
                trk?.release()
                playing = false
                main.post { onDone() }
            }
        }.start()
    }
    fun stopPlay() { playing = false }

    fun stopAll() { live = false; recording = false; playing = false }
}

private val Cyan = Color(0xFF18D9FF)

@Composable
fun ColumnScope.VoicePage(context: Context, onNotice: (String) -> Unit) {
    val engine = remember { VoiceEngine() }
    var fx by remember { mutableStateOf(VoiceFx.NORMAL) }
    var live by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var hasRec by remember { mutableStateOf(engine.hasRecording()) }
    var micOk by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        micOk = it
        if (!it) onNotice("Microphone permission is needed for Voice Studio")
    }
    DisposableEffect(Unit) { onDispose { engine.stopAll() } }
    fun needMic(): Boolean {
        if (!micOk) { askMic.launch(Manifest.permission.RECORD_AUDIO); return true }
        return false
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text("VOICE STUDIO", color = Cyan, fontWeight = FontWeight.Bold)
        Text(
            "Real voice effects processed live on your phone. They play inside GALOX only: " +
                "Android does not let this app change what Free Fire's voice chat hears. " +
                "Use headphones in Live mode to avoid feedback.",
            color = Color.LightGray, fontSize = 11.sp
        )
        Spacer(Modifier.height(10.dp))
        VoiceFx.values().toList().chunked(4).forEach { rowFx ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowFx.forEach { f ->
                    FilterChip(selected = fx == f, onClick = { fx = f; engine.fx = f }, label = { Text(f.label) })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                if (live) { engine.stopLive(); live = false }
                else if (!needMic()) {
                    if (recording || playing) onNotice("Stop recording / playback first")
                    else { live = true; engine.fx = fx; engine.startLive { msg -> live = false; onNotice(msg) } }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(if (live) Icons.Default.Stop else Icons.Default.Mic, null)
            Text(if (live) "  Stop live voice" else "  Start live voice (headphones)")
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = {
                if (recording) engine.stopRecord()
                else if (!needMic()) {
                    if (live || playing) onNotice("Stop live voice / playback first")
                    else { recording = true; engine.startRecord({ recording = false; hasRec = engine.hasRecording() }, { recording = false; onNotice(it) }) }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (recording) "Stop recording" else "Record (max 15 s)") }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = {
                if (playing) engine.stopPlay()
                else { engine.fx = fx; playing = true; engine.playRecorded({ playing = false }, { playing = false; onNotice(it) }) }
            },
            enabled = hasRec && !recording && !live,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, null)
            Text(if (playing) "  Stop" else "  Play recording with ${fx.label}")
        }
    }
}

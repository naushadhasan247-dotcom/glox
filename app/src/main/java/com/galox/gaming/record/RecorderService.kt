package com.galox.gaming.record

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioAttributes
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Real screen recorder: H.264 video + AAC audio mixed from
 *  (1) game/media playback audio (Android playback capture, API 29+) and
 *  (2) the microphone (picks up your voice, and other players' voices if the phone is on speaker).
 * Saved to Movies/GALOX.
 */
class RecorderService : Service() {
    companion object {
        const val ACTION_START = "galox.rec.start"
        const val ACTION_STOP = "galox.rec.stop"
        @Volatile var running = false
        @Volatile var lastSaved = ""
        @Volatile var lastError = ""
        private const val RATE = 44100
    }

    private var projection: MediaProjection? = null
    private var vdisplay: VirtualDisplay? = null
    private var venc: MediaCodec? = null
    private var aenc: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var playRec: AudioRecord? = null
    private var micRec: AudioRecord? = null
    private var vThread: Thread? = null
    private var aThread: Thread? = null
    private var vTrack = -1
    private var aTrack = -1
    private var audioEnabled = false
    private var originUs = 0L
    private var lastV = -1L
    private var lastA = -1L
    @Volatile private var muxStarted = false
    @Volatile private var stopping = false
    private val lock = Any()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopRecording(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        val code = intent?.getIntExtra("code", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        val useMic = intent?.getBooleanExtra("mic", true) ?: true
        val land = intent?.getBooleanExtra("land", true) ?: true
        goForeground()
        if (code != Activity.RESULT_OK || data == null) { fail("Screen capture permission was not granted"); return START_NOT_STICKY }
        try { begin(code, data, useMic, land) } catch (e: Exception) { fail(e.message ?: "Could not start recording") }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val ch = "galox_rec"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(ch, "GALOX Recorder", NotificationManager.IMPORTANCE_LOW))
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, RecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        @Suppress("DEPRECATION")
        val n: Notification = Notification.Builder(this, ch)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("GALOX is recording your screen")
            .setContentText("Tap Stop to finish and save")
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) {
            var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (Build.VERSION.SDK_INT >= 30 && micOk) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(732, n, t)
        } else startForeground(732, n)
    }

    private fun even(x: Float) = (x.toInt() / 2) * 2

    private fun begin(code: Int, data: Intent, useMic: Boolean, land: Boolean) {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpm.getMediaProjection(code, data) ?: throw IOException("Screen capture unavailable")
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopRecording() }
        }, Handler(Looper.getMainLooper()))

        val dm = resources.displayMetrics
        val longS = max(dm.widthPixels, dm.heightPixels)
        val shortS = min(dm.widthPixels, dm.heightPixels)
        val sc = if (shortS > 720) 720f / shortS else 1f
        val lw = even(longS * sc); val sh = even(shortS * sc)
        val w = if (land) lw else sh
        val h = if (land) sh else lw

        muxer = openMuxer()
        setupAudio(proj, useMic)
        if (audioEnabled) {
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val ae = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            ae.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            ae.start(); aenc = ae
        }
        val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val ve = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        ve.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = ve.createInputSurface()
        ve.start(); venc = ve

        originUs = System.nanoTime() / 1000
        vdisplay = proj.createVirtualDisplay(
            "galox-rec", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null
        )
        running = true
        lastError = ""
        vThread = Thread { videoLoop() }.also { it.start() }
        if (audioEnabled) aThread = Thread { audioLoop() }.also { it.start() }
    }

    private fun openMuxer(): MediaMuxer {
        val name = "GALOX_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GALOX")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val u = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: throw IOException("Cannot create video file")
            uri = u
            pfd = contentResolver.openFileDescriptor(u, "rw")
            lastSaved = "Movies/GALOX/$name"
            return MediaMuxer(pfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
        val dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES)
        dir?.mkdirs()
        val f = File(dir, name)
        lastSaved = f.absolutePath
        return MediaMuxer(f.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    @SuppressLint("MissingPermission")
    private fun setupAudio(proj: MediaProjection, useMic: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val buf = max(min, 16384)
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val cfg = AudioPlaybackCaptureConfiguration.Builder(proj)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
                val r = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(buf)
                    .setAudioPlaybackCaptureConfig(cfg).build()
                if (r.state == AudioRecord.STATE_INITIALIZED) playRec = r else r.release()
            } catch (_: Exception) { }
        }
        if (useMic) {
            try {
                // MIC source (not VOICE_COMMUNICATION) so echo cancellation does not remove speaker voices.
                val r = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buf)
                if (r.state == AudioRecord.STATE_INITIALIZED) micRec = r else r.release()
            } catch (_: Exception) { }
        }
        audioEnabled = playRec != null || micRec != null
    }

    private fun addTrack(isVideo: Boolean, fmt: MediaFormat) {
        synchronized(lock) {
            val m = muxer ?: return
            if (isVideo) vTrack = m.addTrack(fmt) else aTrack = m.addTrack(fmt)
            if (vTrack >= 0 && (!audioEnabled || aTrack >= 0) && !muxStarted) { m.start(); muxStarted = true }
        }
    }

    /** Returns true when the codec signalled end of stream. */
    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, isVideo: Boolean, timeoutUs: Long): Boolean {
        while (true) {
            val i = codec.dequeueOutputBuffer(info, timeoutUs)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) return false
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { addTrack(isVideo, codec.outputFormat); continue }
            if (i < 0) continue
            val buf = codec.getOutputBuffer(i)
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
            if (info.size > 0 && buf != null) {
                var waited = 0
                while (!muxStarted && waited < 400) { Thread.sleep(5); waited++ }
                if (muxStarted) {
                    buf.position(info.offset); buf.limit(info.offset + info.size)
                    if (isVideo) info.presentationTimeUs = max(0L, info.presentationTimeUs - originUs)
                    val last = if (isVideo) lastV else lastA
                    if (info.presentationTimeUs <= last) info.presentationTimeUs = last + 1
                    if (isVideo) lastV = info.presentationTimeUs else lastA = info.presentationTimeUs
                    synchronized(lock) { try { muxer?.writeSampleData(if (isVideo) vTrack else aTrack, buf, info) } catch (_: Exception) { } }
                }
            }
            codec.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
        }
    }

    private fun videoLoop() {
        val ve = venc ?: return
        val info = MediaCodec.BufferInfo()
        var eosSent = false
        var stopAt = 0L
        try {
            while (true) {
                if (drain(ve, info, true, 10_000)) break
                if (stopping) {
                    if (!eosSent) { ve.signalEndOfInputStream(); eosSent = true; stopAt = System.currentTimeMillis() }
                    else if (System.currentTimeMillis() - stopAt > 3000) break
                }
            }
        } catch (_: Exception) { }
    }

    private fun audioLoop() {
        val ae = aenc ?: return
        val p = playRec; val m = micRec
        val n = 1024
        val a = ShortArray(n); val b = ShortArray(n); val mix = ShortArray(n)
        val info = MediaCodec.BufferInfo()
        var samples = 0L
        val startUs = System.nanoTime() / 1000 - originUs
        try {
            p?.startRecording(); m?.startRecording()
            while (!stopping) {
                if (p != null) { val r = p.read(a, 0, n); for (i in r.coerceAtLeast(0) until n) a[i] = 0 }
                if (m != null) { val r = m.read(b, 0, n); for (i in r.coerceAtLeast(0) until n) b[i] = 0 }
                for (i in 0 until n) {
                    val s = (if (p != null) (a[i] * 0.8f).toInt() else 0) + (if (m != null) b[i].toInt() else 0)
                    mix[i] = s.coerceIn(-32768, 32767).toShort()
                }
                val idx = ae.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val ib = ae.getInputBuffer(idx)!!
                    ib.clear()
                    ib.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mix, 0, n)
                    ae.queueInputBuffer(idx, 0, n * 2, startUs + samples * 1_000_000L / RATE, 0)
                    samples += n
                }
                drain(ae, info, false, 0)
            }
            var tries = 0
            while (tries < 100) {
                val idx = ae.dequeueInputBuffer(10_000)
                if (idx >= 0) { ae.queueInputBuffer(idx, 0, 0, startUs + samples * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
                tries++
            }
            val end = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < end) { if (drain(ae, info, false, 10_000)) break }
        } catch (_: Exception) {
        } finally {
            try { p?.stop() } catch (_: Exception) { }
            try { m?.stop() } catch (_: Exception) { }
        }
    }

    private fun stopRecording() {
        if (!running || stopping) return
        stopping = true
        Thread {
            try { vThread?.join(6000); aThread?.join(6000) } catch (_: Exception) { }
            finish(true)
        }.start()
    }

    private fun fail(msg: String) {
        lastError = msg
        finish(false)
    }

    private fun finish(ok: Boolean) {
        try { vdisplay?.release() } catch (_: Exception) { }
        try { venc?.stop() } catch (_: Exception) { }
        try { venc?.release() } catch (_: Exception) { }
        try { aenc?.stop() } catch (_: Exception) { }
        try { aenc?.release() } catch (_: Exception) { }
        try { playRec?.release() } catch (_: Exception) { }
        try { micRec?.release() } catch (_: Exception) { }
        try { if (muxStarted) muxer?.stop() } catch (_: Exception) { lastError = "Recording may be damaged" }
        try { muxer?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        val u = uri
        if (u != null && Build.VERSION.SDK_INT >= 29) {
            try {
                if (ok && muxStarted) contentResolver.update(u, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                else contentResolver.delete(u, null, null)
            } catch (_: Exception) { }
        }
        try { projection?.stop() } catch (_: Exception) { }
        if (!ok || !muxStarted) { if (lastError.isEmpty()) lastError = "Nothing was recorded"; lastSaved = "" }
        running = false
        Handler(Looper.getMainLooper()).post {
            @Suppress("DEPRECATION") stopForeground(true)
            stopSelf()
        }
    }
}

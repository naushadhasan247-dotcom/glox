package com.galox.gaming.recording

import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Screen video + microphone recorder. Internal playback/team-chat audio is subject to each game's capture policy. */
class ScreenRecorderService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var outputUri: Uri? = null
    private var outputPath: String? = null
    private var recording = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (Build.VERSION.SDK_INT >= 26) startForeground(NOTIFICATION_ID, notification("Stopping recording"))
                stopRecording(); return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
                if (resultCode != Activity.RESULT_OK || data == null) { stopSelf(); return START_NOT_STICKY }
                if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification("Preparing screen recording"), foregroundType())
                else startForeground(NOTIFICATION_ID, notification("Preparing screen recording"))
                startCapture(resultCode, data)
            }
        }
        return START_NOT_STICKY
    }

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT >= 29) {
            var type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= 30) type = type or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            return type
        }
        return 0
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mgr.getMediaProjection(resultCode, data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopRecording() }
            }, null)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val (width, height) = recordingSize(metrics.widthPixels, metrics.heightPixels)
            val density = metrics.densityDpi
            val name = "GALOX_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GALOX")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                val fd = outputUri?.let { contentResolver.openFileDescriptor(it, "w")?.fileDescriptor }
                    ?: throw IllegalStateException("Cannot create recording file")
                recorder = createRecorder().apply { setOutputFile(fd); prepare() }
            } else {
                val dir = getExternalFilesDir("Movies") ?: cacheDir
                val file = File(dir, name)
                outputPath = file.absolutePath
                recorder = createRecorder().apply { setOutputFile(file.absolutePath); prepare() }
            }
            virtualDisplay = projection!!.createVirtualDisplay(
                "GALOX-Screen-Capture", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, recorder!!.surface, null, null
            )
            recorder!!.start()
            recording = true
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,
                notification("Recording screen + microphone · internal/team audio depends on game permission"))
        } catch (e: Exception) {
            android.util.Log.e("GALOXRecorder", "Unable to start recording", e)
            cleanup(deleteEmpty = true)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createRecorder(): MediaRecorder {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val (w, h) = recordingSize(metrics.widthPixels, metrics.heightPixels)
        return r.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setVideoSize(w, h)
            setVideoFrameRate(30)
            setVideoEncodingBitRate(6_000_000)
            setAudioEncodingBitRate(128_000)
            setAudioSamplingRate(44100)
        }
    }

    private fun recordingSize(screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        val scale = minOf(1f, 1920f / screenHeight.coerceAtLeast(1), 1080f / screenWidth.coerceAtLeast(1))
        val w = ((screenWidth * scale).toInt() / 2) * 2
        val h = ((screenHeight * scale).toInt() / 2) * 2
        return w.coerceAtLeast(2) to h.coerceAtLeast(2)
    }

    private fun notification(message: String): android.app.Notification {
        val channel = "galox_recording"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "GALOX Screen Recording", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 882,
            Intent(this, ScreenRecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("GALOX · Recording")
            .setContentText(message).setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop).build()
    }

    private fun stopRecording() {
        if (!recording && recorder == null) { stopSelf(); return }
        try { recorder?.stop() } catch (_: Exception) { }
        val completedUri = outputUri
        cleanup(deleteEmpty = false)
        completedUri?.let { uri ->
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                contentResolver.update(uri, values, null, null)
            }
        }
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup(deleteEmpty: Boolean) {
        recording = false
        try { virtualDisplay?.release() } catch (_: Exception) { }
        virtualDisplay = null
        try { recorder?.reset(); recorder?.release() } catch (_: Exception) { }
        recorder = null
        try { projection?.stop() } catch (_: Exception) { }
        projection = null
        if (deleteEmpty) {
            outputUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) { } }
            outputPath?.let { try { File(it).delete() } catch (_: Exception) { } }
        }
        outputUri = null
        outputPath = null
    }

    override fun onDestroy() { if (recording) stopRecording() else cleanup(true); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.galox.gaming.recording.START"
        const val ACTION_STOP = "com.galox.gaming.recording.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "projection_data"
        const val NOTIFICATION_ID = 882
    }
}

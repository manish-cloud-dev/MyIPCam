package com.example.mjpegcam.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.example.mjpegcam.MainActivity
import com.example.mjpegcam.R
import com.example.mjpegcam.network.MjpegServer
import com.example.mjpegcam.util.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

class CameraStreamService : LifecycleService() {

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_FLIP = "ACTION_FLIP"
        const val ACTION_RESTART = "ACTION_RESTART"
        const val ACTION_LOCK_MODE = "ACTION_LOCK_MODE"
        const val EXTRA_KEEP_LOCKED = "EXTRA_KEEP_LOCKED"

        private const val CHANNEL_ID = "mjpeg_stream_channel"
        private const val NOTIF_ID = 1001

        private val _isStreaming = MutableStateFlow(false)
        val isStreaming = _isStreaming.asStateFlow()

        private val _streamUrl = MutableStateFlow("Not streaming")
        val streamUrl = _streamUrl.asStateFlow()

        private val _isBackCamera = MutableStateFlow(true)
        val isBackCamera = _isBackCamera.asStateFlow()

        private val _keepAliveScreenLock = MutableStateFlow(true)
        val keepAliveScreenLock = _keepAliveScreenLock.asStateFlow()
    }

    private val mjpegServer = MjpegServer(8080)
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> startStreaming()
            ACTION_STOP -> stopStreaming()
            ACTION_FLIP -> {
                _isBackCamera.value = !_isBackCamera.value
                if (_isStreaming.value) bindCamera()
            }
            ACTION_RESTART -> {
                stopStreaming()
                startStreaming()
            }
            ACTION_LOCK_MODE -> {
                val enabled = intent.getBooleanExtra(EXTRA_KEEP_LOCKED, true)
                _keepAliveScreenLock.value = enabled
                updateWakeLock(enabled && _isStreaming.value)
            }
        }
        return START_NOT_STICKY
    }

    private fun startStreaming() {
        createNotificationChannel()
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        )
        mjpegServer.start()
        _isStreaming.value = true
        _streamUrl.value = "http://$$@@${NetworkUtils.getLocalIpAddress()}:8080"
        updateWakeLock(_keepAliveScreenLock.value)
        bindCamera()
    }

    private fun stopStreaming() {
        _isStreaming.value = false
        _streamUrl.value = "Not streaming"
        updateWakeLock(false)
        mjpegServer.stop()
        ProcessCameraProvider.getInstance(this).get().unbindAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateWakeLock(acquire: Boolean) {
        if (acquire) {
            if (wakeLock == null) {
                val pm = getSystemService(POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MjpegCam::StreamLock")
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire(4 * 60 * 60 * 1000L)
        } else {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    private fun bindCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val selector = if (_isBackCamera.value) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                CameraSelector.DEFAULT_FRONT_CAMERA
            }

            val imageAnalysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { image ->
                processFrame(image)
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, selector, imageAnalysis)
            } catch (_: Exception) { }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processFrame(image: ImageProxy) {
        try {
            val bitmap = image.toBitmap()
            val stream = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, stream)
            mjpegServer.broadcastFrame(stream.toByteArray())
        } finally {
            image.close()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MJPEG Camera Stream",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("MJPEG IP Camera Active")
            .setContentText("Streaming on ${_streamUrl.value}")
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        updateWakeLock(false)
        mjpegServer.stop()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}

package com.example.mjpegcam

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.mjpegcam.service.CameraStreamService
import com.example.mjpegcam.util.NetworkUtils

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StreamControlScreen(onQuitApp = {
                        sendServiceAction(CameraStreamService.ACTION_STOP)
                        finishAndRemoveTask()
                    })
                }
            }
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun sendServiceAction(
        action: String,
        keepLocked: Boolean? = null,
        previewEnabled: Boolean? = null
    ) {
        val intent = Intent(this, CameraStreamService::class.java).apply {
            this.action = action
            if (keepLocked != null) putExtra(CameraStreamService.EXTRA_KEEP_LOCKED, keepLocked)
            if (previewEnabled != null) putExtra(CameraStreamService.EXTRA_PREVIEW_ENABLED, previewEnabled)
        }
        if (action == CameraStreamService.ACTION_START || action == CameraStreamService.ACTION_RESTART) {
            ContextCompat.startForegroundService(this, intent)
        } else {
            startService(intent)
        }
    }
    @Composable
    fun StreamControlScreen(onQuitApp: () -> Unit) {
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val isStreaming by CameraStreamService.isStreaming.collectAsState()
        val streamUrl by CameraStreamService.streamUrl.collectAsState()
        val isBackCamera by CameraStreamService.isBackCamera.collectAsState()
        val keepLocked by CameraStreamService.keepAliveScreenLock.collectAsState()
        val isPreviewEnabled by CameraStreamService.isPreviewEnabled.collectAsState()
        val previewFrame by CameraStreamService.previewFrame.collectAsState()
        var statusWarning by remember { mutableStateOf<String?>(null) }

        val startIfReady = {
            if (!hasCameraPermission()) {
                statusWarning = "Camera permission required"
            } else if (!NetworkUtils.isWifiConnected(context)) {
                statusWarning = "Wi-Fi not connected!"
            } else {
                statusWarning = null
                Handler(Looper.getMainLooper()).post {
                    sendServiceAction(CameraStreamService.ACTION_START)
                }
            }
        }

        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { perms ->
            val cameraGranted = perms[Manifest.permission.CAMERA] == true || hasCameraPermission()
            if (cameraGranted) {
                startIfReady()
            } else {
                statusWarning = "Camera permission denied"
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "MJPEG IP Camera",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            // Compact Live Preview Box with Toggle Button
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0E1013)),
                    contentAlignment = Alignment.Center
                ) {
                    val frame = previewFrame
                    if (isStreaming && isPreviewEnabled && frame != null) {
                        Image(
                            bitmap = frame,
                            contentDescription = "Live Camera Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp))
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (isStreaming && !isPreviewEnabled) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.VideocamOff
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (isStreaming && !isPreviewEnabled) {
                                    "Preview paused (still streaming)"
                                } else {
                                    "Preview offline"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Top-right Toggle Preview Button
                    FilledTonalButton(
                        onClick = {
                            sendServiceAction(
                                action = CameraStreamService.ACTION_TOGGLE_PREVIEW,
                                previewEnabled = !isPreviewEnabled
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .height(34.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isPreviewEnabled) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isPreviewEnabled) "Hide" else "Show",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            // IP & Feed URL Card
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Wi-Fi Stream URL", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val displayText = if (!isStreaming && statusWarning != null) statusWarning!! else streamUrl
                        val isError = !isStreaming && statusWarning != null
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isStreaming) {
                            IconButton(onClick = { clipboard.setText(AnnotatedString(streamUrl)) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL")
                            }
                        }
                    }
                }
            }

            // Screen Lock Background Option
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Run While Screen Locked", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Holds partial wake lock in foreground service",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = keepLocked,
                        onCheckedChange = { sendServiceAction(CameraStreamService.ACTION_LOCK_MODE, it) }
                    )
                }
            }

            // Start / Stop Controls
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        if (hasCameraPermission()) {
                            startIfReady()
                        } else {
                            val perms = mutableListOf(Manifest.permission.CAMERA)
                            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                            permissionLauncher.launch(perms.toTypedArray())
                        }
                    },
                    enabled = !isStreaming,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }

                FilledTonalButton(
                    onClick = {
                        statusWarning = null
                        sendServiceAction(CameraStreamService.ACTION_STOP)
                    },
                    enabled = isStreaming,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            }

            // Flip Camera & Restart Stream
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { sendServiceAction(CameraStreamService.ACTION_FLIP) },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBackCamera) "Rear Cam" else "Front Cam")
                }

                OutlinedButton(
                    onClick = {
                        if (NetworkUtils.isWifiConnected(context)) {
                            statusWarning = null
                            sendServiceAction(CameraStreamService.ACTION_RESTART)
                        } else {
                            statusWarning = "Wi-Fi not connected!"
                        }
                    },
                    enabled = isStreaming,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Restart")
                }
            }

            // Quit App Button
            Button(
                onClick = onQuitApp,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Stop & Quit App")
            }
        }
    }
}

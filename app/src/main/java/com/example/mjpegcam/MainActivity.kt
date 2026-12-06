package com.example.mjpegcam

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    private fun sendServiceAction(action: String, keepLocked: Boolean? = null) {
        val intent = Intent(this, CameraStreamService::class.java).apply {
            this.action = action
            if (keepLocked != null) putExtra(CameraStreamService.EXTRA_KEEP_LOCKED, keepLocked)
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
        var wifiWarning by remember { mutableStateOf(false) }

        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { perms ->
            if (perms[Manifest.permission.CAMERA] == true) {
                if (NetworkUtils.isWifiConnected(context)) {
                    wifiWarning = false
                    sendServiceAction(CameraStreamService.ACTION_START)
                } else {
                    wifiWarning = true
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "MJPEG IP Camera",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            // IP & Feed URL Card
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Wi-Fi Stream URL", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (wifiWarning && !isStreaming) "Wi-Fi not connected!" else streamUrl,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (wifiWarning && !isStreaming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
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
                    modifier = Modifier.padding(16.dp),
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
                        val perms = mutableListOf(Manifest.permission.CAMERA)
                        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        permissionLauncher.launch(perms.toTypedArray())
                    },
                    enabled = !isStreaming,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }

                FilledTonalButton(
                    onClick = { sendServiceAction(CameraStreamService.ACTION_STOP) },
                    enabled = isStreaming,
                    modifier = Modifier.weight(1f).height(52.dp),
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
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBackCamera) "Rear Cam" else "Front Cam")
                }

                OutlinedButton(
                    onClick = {
                        if (NetworkUtils.isWifiConnected(context)) {
                            wifiWarning = false
                            sendServiceAction(CameraStreamService.ACTION_RESTART)
                        } else {
                            wifiWarning = true
                        }
                    },
                    enabled = isStreaming,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Restart")
                }
            }

            Spacer(Modifier.weight(1f))

            // Quit App Button
            Button(
                onClick = onQuitApp,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Stop & Quit App")
            }
        }
    }
}

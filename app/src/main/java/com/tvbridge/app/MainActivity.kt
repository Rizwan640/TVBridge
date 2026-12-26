package com.tvbridge.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Bg = Color(0xFF101010)
private val Panel = Color(0xFF1B1B1B)
private val Gold = Color(0xFFD6A84F)
private val Muted = Color(0xFF9A9A9A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestLanPermissionIfNeeded()
        LanTransferManager.start(this)
        setContent { TVBridgeApp() }
    }

    private fun requestLanPermissionIfNeeded() {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            else if (Build.VERSION.SDK_INT >= 23) add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT in 23..28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (permissions.isNotEmpty()) requestPermissions(permissions.toTypedArray(), 501)
    }

    override fun onDestroy() {
        // Keep the receiver active while this activity is alive; stop when the app is closed.
        if (isFinishing) LanTransferManager.stop()
        super.onDestroy()
    }
}

@Composable
fun TVBridgeApp() {
    val context = LocalContext.current
    val deviceId = remember { DeviceIdentity.getOrCreate().deviceId }
    val lan by LanTransferManager.state.collectAsState()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var selectedSize by remember { mutableLongStateOf(0L) }

    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            val info = queryFileInfo(context, uri)
            selectedName = info.first
            selectedSize = info.second
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold, background = Bg, surface = Panel,
            onPrimary = Color.Black, onBackground = Color.White, onSurface = Color.White
        )
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Bg)) {
            val wide = maxWidth >= 700.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (wide) 36.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tv, null, tint = Gold, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("TVBridge", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Same Wi-Fi file sharing", color = Muted, fontSize = 12.sp)
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("THIS DEVICE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("Your TVBridge address", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(deviceId, color = Gold, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Installation identity stored in Android Keystore.", color = Muted, fontSize = 12.sp)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        OutlinedButton(onClick = { clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TVBridge ID", deviceId)) }) {
                            Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(7.dp)); Text("Copy address")
                        }
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("NEARBY DEVICES", color = Gold, fontWeight = FontWeight.SemiBold)
                        Text(lan.status, color = Muted, fontSize = 12.sp)
                        if (lan.peers.isEmpty()) {
                            Text("No other TVBridge device found yet. Install and open TVBridge on another device connected to the same Wi-Fi.", color = Muted, fontSize = 13.sp)
                        } else {
                            lan.peers.forEach { peer ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(peer.name, fontWeight = FontWeight.Medium)
                                        Text(peer.host.hostAddress ?: "Local device", color = Muted, fontSize = 11.sp)
                                    }
                                    Button(enabled = !lan.busy, onClick = { filePicker.launch("*/*") }) {
                                        Text("Choose file")
                                    }
                                }
                                if (selectedUri != null) {
                                    Text("Selected: $selectedName", color = Muted, fontSize = 12.sp)
                                    Button(enabled = !lan.busy, onClick = {
                                        LanTransferManager.sendFile(peer, selectedUri!!, selectedName, selectedSize)
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Send to ${peer.name}") }
                                }
                            }
                        }
                    }
                }

                if (lan.incomingName != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("INCOMING FILE REQUEST", color = Gold, fontWeight = FontWeight.Bold)
                            Text(lan.incomingName!!, fontWeight = FontWeight.SemiBold)
                            Text(formatBytes(lan.incomingSize), color = Muted, fontSize = 12.sp)
                            Text("Accept this file from the nearby device?", color = Muted, fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { LanTransferManager.approveIncoming(true) }, modifier = Modifier.weight(1f)) { Text("Accept") }
                                OutlinedButton(onClick = { LanTransferManager.approveIncoming(false) }, modifier = Modifier.weight(1f)) { Text("Reject") }
                            }
                        }
                    }
                }

                if (lan.busy || lan.progress > 0) {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("TRANSFER PROGRESS", color = Gold, fontWeight = FontWeight.SemiBold)
                            Text("${lan.progress}%  •  ${formatBytes(lan.transferred)} / ${formatBytes(lan.total)}", fontWeight = FontWeight.Medium)
                            LinearProgressIndicator(progress = { lan.progress / 100f }, modifier = Modifier.fillMaxWidth(), color = Gold)
                            Text(
                                "Time remaining (estimate): ${lan.remainingSeconds?.let { formatDuration(it) } ?: "Calculating…"}",
                                color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Medium
                            )
                            if (lan.speedBytesPerSecond > 0) {
                                Text("Speed: ${formatBytes(lan.speedBytesPerSecond)}/s", color = Muted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Text("Files are saved to Downloads/TVBridge on Android 10+. Local transfers use a checksum to verify file integrity. Keep both devices awake and on the same Wi-Fi.", color = Muted, fontSize = 11.sp)
                Text("TVBridge • LAN transfer preview • v0.2.0", color = Muted, fontSize = 10.sp)
            }
        }
    }
}

private fun queryFileInfo(context: Context, uri: Uri): Pair<String, Long> {
    var name = "shared-file"
    var size = 0L
    val cursor: Cursor? = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
            if (nameIndex >= 0) name = it.getString(nameIndex) ?: name
            if (sizeIndex >= 0 && !it.isNull(sizeIndex)) size = it.getLong(sizeIndex)
        }
    }
    return name to size
}

private fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val secs = safe % 60L
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${secs}s"
        else -> "${secs}s"
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

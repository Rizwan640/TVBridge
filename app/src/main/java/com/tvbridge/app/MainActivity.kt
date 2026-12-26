package com.tvbridge.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private val Bg = Color(0xFF101010)
private val Panel = Color(0xFF1B1B1B)
private val Gold = Color(0xFFD6A84F)
private val Muted = Color(0xFF9A9A9A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TVBridgeApp() }
    }
}

private fun getOrCreateDeviceId(context: Context): String {
    val prefs = context.getSharedPreferences("tvbridge_identity", Context.MODE_PRIVATE)
    val saved = prefs.getString("device_id", null)
    if (saved != null) return saved
    val raw = UUID.randomUUID().toString().replace("-", "").uppercase()
    val id = "TVB-${raw.substring(0, 4)}-${raw.substring(4, 8)}"
    prefs.edit().putString("device_id", id).apply()
    return id
}

@Composable
fun TVBridgeApp() {
    val context = LocalContext.current
    val deviceId = remember { getOrCreateDeviceId(context) }
    var receiverAddress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Internet connection service is not configured yet.") }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold,
            background = Bg,
            surface = Panel,
            onPrimary = Color.Black,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Bg)) {
            val wide = maxWidth >= 700.dp
            Column(
                modifier = Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(if (wide) 40.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (wide) 24.dp else 18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tv, null, tint = Gold, modifier = Modifier.size(if (wide) 42.dp else 32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("TVBridge", fontSize = if (wide) 30.sp else 24.sp, fontWeight = FontWeight.Bold)
                        Text("Move your media. Across your screens.", color = Muted, fontSize = 13.sp)
                    }
                }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        DeviceCard(deviceId, Modifier.weight(1f))
                        ConnectCard(receiverAddress, { receiverAddress = it }, message, { message = it }, Modifier.weight(1f))
                    }
                } else {
                    DeviceCard(deviceId, Modifier.fillMaxWidth())
                    ConnectCard(receiverAddress, { receiverAddress = it }, message, { message = it }, Modifier.fillMaxWidth())
                }
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("How it will work", fontWeight = FontWeight.SemiBold, color = Gold)
                        Text("1. Install TVBridge on your phone and Android TV.")
                        Text("2. Copy the TV's permanent TVBridge ID.")
                        Text("3. Enter that ID on your phone and request a secure connection.")
                        Text("4. Select photos or videos and send them.")
                        Text("Large transfers will use resumable chunks; no fixed app-level file-size cap is planned.")
                    }
                }
                Text("TVBridge • Early development build • v0.1.0", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun DeviceCard(id: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("THIS DEVICE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Your TVBridge address", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(id, color = Gold, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Saved on this installation. It remains the same across normal app launches and updates.", color = Muted, fontSize = 12.sp)
            val context = LocalContext.current
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TVBridge ID", id))
            }) {
                Icon(Icons.Default.ContentCopy, null)
                Spacer(Modifier.width(8.dp))
                Text("Copy address")
            }
        }
    }
}

@Composable
private fun ConnectCard(
    address: String,
    onAddressChange: (String) -> Unit,
    message: String,
    onMessageChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("CONNECT TO A DEVICE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Enter receiver address", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = address,
                onValueChange = { onAddressChange(it.uppercase()) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("TVB-XXXX-XXXX") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                leadingIcon = { Icon(Icons.Default.Link, null) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold,
                    focusedLabelColor = Gold,
                    cursorColor = Gold
                )
            )
            Button(onClick = {
                onMessageChange(
                    if (address.matches(Regex("TVB-[A-Z0-9]{4}-[A-Z0-9]{4}")))
                        "Address format looks valid. Secure online connection service is the next implementation step."
                    else "Enter an address in the format TVB-XXXX-XXXX."
                )
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Link, null)
                Spacer(Modifier.width(8.dp))
                Text("Connect")
            }
            Text(message, color = Muted, fontSize = 12.sp)
        }
    }
}

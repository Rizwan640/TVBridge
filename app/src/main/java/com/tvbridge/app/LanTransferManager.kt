package com.tvbridge.app

import android.content.ContentValues
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class TvBridgePeer(val name: String, val host: InetAddress, val port: Int)
data class LanUiState(
    val peers: List<TvBridgePeer> = emptyList(),
    val status: String = "Starting local network service…",
    val incomingName: String? = null,
    val incomingSize: Long = 0,
    val progress: Int = 0,
    val transferred: Long = 0,
    val total: Long = 0,
    val speedBytesPerSecond: Long = 0,
    val remainingSeconds: Long? = null,
    val busy: Boolean = false
)

object LanTransferManager {
    private const val PORT = 45872
    private const val SERVICE_TYPE = "_tvbridge._tcp."
    private const val MAGIC = "TVB1"
    // Larger streaming windows reduce stop-and-wait round trips on fast LAN links.
    private const val CHUNK = 1024 * 1024
    private const val ACK_BATCH = 16L * 1024L * 1024L
    private const val SOCKET_BUFFER = 4 * 1024 * 1024
    private val executor = Executors.newCachedThreadPool()
    private val mutableState = MutableStateFlow(LanUiState())
    val state = mutableState.asStateFlow()
    @Volatile private var started = false
    @Volatile private var acceptIncoming: Boolean? = null
    private val decisionLock = Object()
    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private lateinit var appContext: Context

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        executor.execute {
            try {
                server = ServerSocket(PORT)
                registerService()
                mutableState.value = mutableState.value.copy(status = "Ready — searching for TVBridge devices on this Wi-Fi.")
                while (started) {
                    val socket = server?.accept() ?: break
                    executor.execute { receive(socket) }
                }
            } catch (e: Exception) {
                mutableState.value = mutableState.value.copy(status = "Local receiver unavailable: ${e.message ?: "network error"}")
            }
        }
        discoverServices()
    }

    @Synchronized
    fun stop() {
        started = false
        try { server?.close() } catch (_: Exception) {}
        try { discovery?.let { nsd?.stopServiceDiscovery(it) } } catch (_: Exception) {}
        try { registration?.let { nsd?.unregisterService(it) } } catch (_: Exception) {}
        mutableState.value = mutableState.value.copy(status = "Local sharing stopped.", peers = emptyList())
    }

    fun approveIncoming(approved: Boolean) {
        synchronized(decisionLock) {
            acceptIncoming = approved
            decisionLock.notifyAll()
        }
    }

    private fun registerService() {
        val info = NsdServiceInfo().apply {
            serviceName = "TVBridge-${Build.MODEL.take(18)}"
            serviceType = SERVICE_TYPE
            port = PORT
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                mutableState.value = mutableState.value.copy(status = "Visible on this Wi-Fi as ${serviceInfo.serviceName}.")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                mutableState.value = mutableState.value.copy(status = "Device discovery advertisement failed ($errorCode).")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registration = listener
        try { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) } catch (_: Exception) {}
    }

    private fun discoverServices() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (!info.serviceType.contains("_tvbridge._tcp")) return
                try {
                    nsd?.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            if (serviceInfo.port == PORT && serviceInfo.host != null) {
                                val peer = TvBridgePeer(serviceInfo.serviceName, serviceInfo.host, serviceInfo.port)
                                mutableState.value = mutableState.value.copy(peers =
                                    (mutableState.value.peers.filterNot { it.name == peer.name } + peer)
                                        .filterNot { it.host == localAddress() })
                            }
                        }
                    })
                } catch (_: Exception) {}
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                mutableState.value = mutableState.value.copy(peers = mutableState.value.peers.filterNot { it.name == info.serviceName })
            }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                mutableState.value = mutableState.value.copy(status = "Device search failed ($errorCode). Check Wi-Fi permissions.")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discovery = listener
        try { nsd?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) } catch (_: Exception) {}
    }

    private fun localAddress(): InetAddress? = try {
        Socket().use { it.connect(java.net.InetSocketAddress("8.8.8.8", 53), 150).let { } ; it.localAddress }
    } catch (_: Exception) { null }

    fun sendFile(peer: TvBridgePeer, uri: android.net.Uri, displayName: String, size: Long) {
        executor.execute {
            mutableState.value = mutableState.value.copy(status = "Connecting to ${peer.name}…", busy = true, progress = 0, transferred = 0, total = size)
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = false
                    socket.sendBufferSize = SOCKET_BUFFER
                    socket.receiveBufferSize = SOCKET_BUFFER
                    socket.connect(java.net.InetSocketAddress(peer.host, peer.port), 8000)
                    socket.soTimeout = 180_000
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream(), SOCKET_BUFFER))
                    val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), SOCKET_BUFFER))
                    output.writeUTF(MAGIC)
                    output.writeUTF(displayName.take(240))
                    output.writeLong(size)
                    output.flush()
                    val response = input.readUTF()
                    if (response != "ACCEPT") throw IllegalStateException(if (response == "REJECT") "Receiver rejected the transfer." else "Receiver did not accept the request.")
                    val source = appContext.contentResolver.openInputStream(uri) ?: error("Cannot read selected file.")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var sent = 0L
                    val transferStartedAt = System.currentTimeMillis()
                    source.use { stream ->
                        val buffer = ByteArray(CHUNK)
                        while (sent < size) {
                            var batchBytes = 0L
                            val batchTarget = minOf(ACK_BATCH, size - sent)
                            while (batchBytes < batchTarget) {
                                val wanted = minOf(buffer.size.toLong(), batchTarget - batchBytes).toInt()
                                val read = stream.read(buffer, 0, wanted)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                sent += read
                                batchBytes += read
                            }
                            if (batchBytes == 0L) break
                            output.flush()
                            val acknowledged = input.readLong()
                            mutableState.value = mutableState.value.copy(
                                status = "Sending to ${peer.name}",
                                transferred = acknowledged,
                                progress = if (size > 0) (acknowledged * 100 / size).toInt() else 0,
                                speedBytesPerSecond = averageSpeed(acknowledged, transferStartedAt),
                                remainingSeconds = estimateRemaining(size, acknowledged, transferStartedAt)
                            )
                        }
                    }
                    if (sent != size) error("The source file changed or could not be read completely.")
                    output.writeUTF(digest.digest().joinToString("") { "%02x".format(it) })
                    output.flush()
                    val result = input.readUTF()
                    if (result != "DONE") error("Receiver could not verify/save the file.")
                    mutableState.value = mutableState.value.copy(status = "Transfer complete — saved on receiver.", progress = 100, transferred = size, remainingSeconds = 0)
                }
            } catch (e: Exception) {
                mutableState.value = mutableState.value.copy(status = "Transfer failed: ${e.message ?: "connection error"}")
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private fun receive(socket: Socket) {
        socket.use {
            try {
                it.tcpNoDelay = false
                it.sendBufferSize = SOCKET_BUFFER
                it.receiveBufferSize = SOCKET_BUFFER
                it.soTimeout = 180_000
                val input = DataInputStream(BufferedInputStream(it.getInputStream(), SOCKET_BUFFER))
                val output = DataOutputStream(BufferedOutputStream(it.getOutputStream(), SOCKET_BUFFER))
                if (input.readUTF() != MAGIC) return
                val name = safeName(input.readUTF())
                val size = input.readLong()
                if (size < 0) return
                synchronized(decisionLock) {
                    acceptIncoming = null
                    mutableState.value = mutableState.value.copy(incomingName = name, incomingSize = size, status = "Incoming file request", busy = true, progress = 0, transferred = 0, total = size)
                    val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(60)
                    while (acceptIncoming == null && System.currentTimeMillis() < deadline) decisionLock.wait(500)
                    val approved = acceptIncoming == true
                    acceptIncoming = null
                    if (!approved) {
                        output.writeUTF("REJECT"); output.flush()
                        mutableState.value = mutableState.value.copy(incomingName = null, busy = false, status = "Incoming transfer declined or timed out.")
                        return
                    }
                }
                output.writeUTF("ACCEPT"); output.flush()
                val target = createDownload(name) ?: error("Could not create Downloads/TVBridge file.")
                val digest = MessageDigest.getInstance("SHA-256")
                var received = 0L
                val transferStartedAt = System.currentTimeMillis()
                try {
                    val destination = if (target.scheme == "file") FileOutputStream(File(target.path!!)) else appContext.contentResolver.openOutputStream(target, "w")
                    destination?.let { raw ->
                        BufferedOutputStream(raw, SOCKET_BUFFER).use { fileOut ->
                            val buffer = ByteArray(CHUNK)
                            while (received < size) {
                                var batchBytes = 0L
                                val batchTarget = minOf(ACK_BATCH, size - received)
                                while (batchBytes < batchTarget) {
                                    val wanted = minOf(buffer.size.toLong(), batchTarget - batchBytes).toInt()
                                    input.readFully(buffer, 0, wanted)
                                    fileOut.write(buffer, 0, wanted)
                                    digest.update(buffer, 0, wanted)
                                    received += wanted
                                    batchBytes += wanted
                                    mutableState.value = mutableState.value.copy(
                                        transferred = received,
                                        progress = if (size > 0) (received * 100 / size).toInt() else 100,
                                        speedBytesPerSecond = averageSpeed(received, transferStartedAt),
                                        remainingSeconds = estimateRemaining(size, received, transferStartedAt),
                                        status = "Receiving $name"
                                    )
                                }
                                fileOut.flush()
                                output.writeLong(received)
                                output.flush()
                            }
                        }
                    } ?: error("Cannot open Downloads file.")
                    val expected = input.readUTF()
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!expected.equals(actual, true)) error("File integrity check failed.")
                    output.writeUTF("DONE"); output.flush()
                    mutableState.value = mutableState.value.copy(status = "Received successfully — saved in Downloads/TVBridge.", progress = 100, transferred = size, speedBytesPerSecond = averageSpeed(size, transferStartedAt), remainingSeconds = 0, incomingName = null, busy = false)
                } catch (e: Exception) {
                    try { if (target.scheme == "file") File(target.path!!).delete() else appContext.contentResolver.delete(target, null, null) } catch (_: Exception) {}
                    throw e
                }
            } catch (e: Exception) {
                mutableState.value = mutableState.value.copy(status = "Receive failed: ${e.message ?: "connection error"}", incomingName = null, busy = false)
            }
        }
    }

    private fun createDownload(name: String): android.net.Uri? {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TVBridge")
        }
        return if (Build.VERSION.SDK_INT >= 29) resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        else {
            val dir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "TVBridge")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            android.net.Uri.fromFile(file)
        }
    }

    private fun averageSpeed(bytes: Long, startedAt: Long): Long {
        val elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        return bytes * 1000L / elapsedMs
    }

    private fun estimateRemaining(total: Long, transferred: Long, startedAt: Long): Long? {
        if (total <= 0L || transferred <= 0L) return null
        val speed = averageSpeed(transferred, startedAt)
        if (speed <= 0L) return null
        return ((total - transferred).coerceAtLeast(0L) / speed)
    }

    private fun safeName(value: String): String {
        val cleaned = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_").take(180).trim()
        return cleaned.ifBlank { "received-file" }
    }
}

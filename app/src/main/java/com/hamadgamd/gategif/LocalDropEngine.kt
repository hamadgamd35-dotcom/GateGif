package com.hamadgamd.gategif

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * الغرفة المشتركة (Local Wi-Fi Drop) لمشروع GateGif:
 * تتيح اكتشاف الأجهزة القريبة على نفس شبكة الواي فاي
 * وإرسال واستقبال الصور والملفات بينها مباشرة بدون إنترنت.
 */
class LocalDropEngine(private val context: Context) {

    data class NearbyDevice(
        val serviceName: String,
        val deviceTitle: String,
        val hostAddress: String,
        val port: Int
    )

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val serviceType = "_gitgifdrop._tcp."
    private val executor = Executors.newCachedThreadPool()

    private var serverSocket: ServerSocket? = null
    private var registeredServiceName: String? = null
    private var isServerRunning = false
    private var isDiscovering = false

    private val discoveredDevices = ConcurrentHashMap<String, NearbyDevice>()
    private var onFileReceivedCallback: ((File, String) -> Unit)? = null
    private var onDevicesUpdatedCallback: ((List<NearbyDevice>) -> Unit)? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun getReceivedFolder(): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "GitGif_SharedRoom"
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    @Suppress("DEPRECATION")
    fun getLocalWifiIpAddress(): String {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = wifiManager?.connectionInfo?.ipAddress ?: 0
            if (ipInt == 0) {
                "غير متصل بشبكة واي فاي"
            } else {
                String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
            }
        } catch (_: Exception) {
            "غير متاح"
        }
    }

    fun getListeningPort(): Int = serverSocket?.localPort ?: 0

    fun startSharedRoom(
        onFileReceived: (File, String) -> Unit,
        onDevicesUpdated: (List<NearbyDevice>) -> Unit
    ) {
        onFileReceivedCallback = onFileReceived
        onDevicesUpdatedCallback = onDevicesUpdated

        if (!isServerRunning) {
            startReceiverServer()
        }
        if (!isDiscovering) {
            startDiscovery()
        }
    }

    fun stopSharedRoom() {
        isServerRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null

        try {
            registrationListener?.let { nsdManager.unregisterService(it) }
        } catch (_: Exception) {
        }
        registrationListener = null

        if (isDiscovering) {
            try {
                discoveryListener?.let { nsdManager.stopServiceDiscovery(it) }
            } catch (_: Exception) {
            }
            discoveryListener = null
            isDiscovering = false
        }
        discoveredDevices.clear()
    }

    fun getCurrentDevices(): List<NearbyDevice> = discoveredDevices.values.toList()

    private fun startReceiverServer() {
        executor.execute {
            try {
                val server = ServerSocket(0)
                serverSocket = server
                isServerRunning = true
                val localPort = server.localPort
                registerNsdService(localPort)

                while (isServerRunning && !server.isClosed) {
                    val client = server.accept()
                    executor.execute { handleIncomingConnection(client) }
                }
            } catch (_: Exception) {
                isServerRunning = false
            }
        }
    }

    private fun handleIncomingConnection(socket: Socket) {
        try {
            socket.use { s ->
                val input = DataInputStream(s.getInputStream())
                val senderName = input.readUTF()
                val rawFileName = input.readUTF().replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
                val fileSize = input.readLong()

                if (fileSize <= 0L || fileSize > 500L * 1024L * 1024L) return

                val safeName = if (rawFileName.isBlank()) "file_${System.currentTimeMillis()}" else rawFileName
                val outFile = File(getReceivedFolder(), "${System.currentTimeMillis()}_$safeName")

                FileOutputStream(outFile).use { fos ->
                    val buffer = ByteArray(16 * 1024)
                    var remaining = fileSize
                    while (remaining > 0) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read == -1) break
                        fos.write(buffer, 0, read)
                        remaining -= read
                    }
                }
                onFileReceivedCallback?.invoke(outFile, senderName)
            }
        } catch (_: Exception) {
        }
    }

    fun sendFileToDevice(
        targetHost: String,
        targetPort: Int,
        fileUri: Uri,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        executor.execute {
            try {
                val fileName = resolveDisplayName(fileUri)
                val bytes = context.contentResolver.openInputStream(fileUri)?.use { it.readBytes() }
                if (bytes == null || bytes.isEmpty()) {
                    onError("تعذر قراءة الملف المختار للإرسال.")
                    return@execute
                }

                Socket(targetHost, targetPort).use { socket ->
                    socket.soTimeout = 20000
                    val out = DataOutputStream(socket.getOutputStream())
                    val myDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
                    out.writeUTF(myDeviceName)
                    out.writeUTF(fileName)
                    out.writeLong(bytes.size.toLong())
                    out.write(bytes)
                    out.flush()
                }
                onSuccess(fileName)
            } catch (e: Exception) {
                onError(e.message ?: "فشل الاتصال بالجهاز المستلم")
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        var name = "GitGif_${System.currentTimeMillis()}.png"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    val found = cursor.getString(nameIndex)
                    if (!found.isNullOrBlank()) name = found
                }
            }
        } catch (_: Exception) {
        }
        return name
    }

    private fun registerNsdService(port: Int) {
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "GitGif-${Build.MODEL}-${(100..999).random()}"
            serviceType = this@LocalDropEngine.serviceType
            setPort(port)
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        try {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun startDiscovery() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                isDiscovering = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != serviceType) return
                if (service.serviceName == registeredServiceName) return

                try {
                    nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            val host: InetAddress = serviceInfo.host ?: return
                            val ip = host.hostAddress ?: return
                            val port = serviceInfo.port
                            val cleanTitle = serviceInfo.serviceName.removePrefix("GitGif-")
                            val device = NearbyDevice(
                                serviceName = serviceInfo.serviceName,
                                deviceTitle = cleanTitle,
                                hostAddress = ip,
                                port = port
                            )
                            discoveredDevices[serviceInfo.serviceName] = device
                            onDevicesUpdatedCallback?.invoke(discoveredDevices.values.toList())
                        }
                    })
                } catch (_: Exception) {
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                discoveredDevices.remove(service.serviceName)
                onDevicesUpdatedCallback?.invoke(discoveredDevices.values.toList())
            }

            override fun onDiscoveryStopped(serviceType: String) {
                isDiscovering = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                isDiscovering = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                isDiscovering = false
            }
        }
        discoveryListener = listener
        try {
            nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }
}

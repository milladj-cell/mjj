package com.palazik.vpn.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.StrictMode
import android.provider.Settings
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.palazik.vpn.R
import com.palazik.vpn.data.model.AppSettings
import com.palazik.vpn.data.model.SplitTunnelMode
import com.palazik.vpn.data.model.VpnProfile
import com.palazik.vpn.data.model.Protocol
import com.palazik.vpn.palazikVPNApp
import com.palazik.vpn.ui.MainActivity
import go.Seq
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import libv2ray.ProcessFinder
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean

class palazikVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.palazik.vpn.START"
        const val ACTION_STOP = "com.palazik.vpn.STOP"
        const val EXTRA_PROFILE = "profile_id"
        const val NOTIFICATION_ID = 1001
        private const val TAG = "palazikVPN"
        private val coreEnvInitialized = AtomicBoolean(false)

        private val _connectionState = MutableStateFlow(ServiceState.STOPPED)
        val connectionState: StateFlow<ServiceState> = _connectionState
        private val _bytesIn = MutableStateFlow(0L)
        private val _bytesOut = MutableStateFlow(0L)
        private val _connectedSince = MutableStateFlow(0L)
        private val _diagnostics = MutableStateFlow<List<String>>(emptyList())
        private val _lastError = MutableStateFlow<String?>(null)

        val bytesIn: StateFlow<Long> = _bytesIn
        val bytesOut: StateFlow<Long> = _bytesOut
        val connectedSince: StateFlow<Long> = _connectedSince
        val diagnostics: StateFlow<List<String>> = _diagnostics
        val lastError: StateFlow<String?> = _lastError

        @Volatile var activeProfile: VpnProfile? = null

        // ⚠️ فقط این تابع اضافه شد
        fun clearDiagnostics() {
            _diagnostics.value = emptyList()
        }
    }

    enum class ServiceState { STOPPED, STARTING, RUNNING, STOPPING, ERROR }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var coreController: CoreController? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var statsJob: Job? = null
    private var logcatJob: Job? = null

    @Volatile private var isTearingDown = false

    private val connectivity by lazy { getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager }
    private val defaultNetworkRequest by lazy {
        NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
    }
    private val defaultNetworkCallback by lazy {
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { setUnderlyingNetworks(arrayOf(network)) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { setUnderlyingNetworks(arrayOf(network)) }
            override fun onLost(network: Network) { setUnderlyingNetworks(null) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val policy = StrictMode.ThreadPolicy.Builder().permitAll().build()
        StrictMode.setThreadPolicy(policy)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startVpn(intent.getStringExtra(EXTRA_PROFILE))
            ACTION_STOP -> stopVpn()
            null -> {
                addDiagnostic("Sticky restart ignored: missing start action")
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onRevoke() { stopVpn() }

    override fun onDestroy() {
        statsJob?.cancel()
        statsJob = null
        logcatJob?.cancel()
        logcatJob = null
        unregisterNetworkCallbackSafely()
        if (_connectionState.value != ServiceState.STOPPED && _connectionState.value != ServiceState.ERROR) {
            teardownCore()
            _connectionState.value = ServiceState.STOPPED
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun startVpn(profileId: String?) {
        if (_connectionState.value == ServiceState.STARTING || _connectionState.value == ServiceState.RUNNING) {
            addDiagnostic("Start ignored: VPN already starting/running")
            return
        }

        val profile = if (profileId != null) {
            loadProfileById(profileId) ?: activeProfile?.takeIf { it.id == profileId }
        } else {
            activeProfile ?: loadActiveProfile()
        } ?: run {
            _lastError.value = "No active profile selected"
            addDiagnostic("Start failed: no active profile")
            _connectionState.value = ServiceState.ERROR
            stopSelf()
            return
        }

        activeProfile = profile
        isTearingDown = false
        _connectionState.value = ServiceState.STARTING
        _lastError.value = null

        addDiagnostic("Starting ${profile.name}")
        startForeground(NOTIFICATION_ID, buildNotification("Connecting…"))

        scope.launch {
            try {
                prepareGeodata()
                initializeLibv2ray()
                val settings = loadAppSettings()
                val config = XrayConfigBuilder.build(profile, settings)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        connectivity.requestNetwork(defaultNetworkRequest, defaultNetworkCallback)
                    } catch (e: Exception) {
                        Log.w(TAG, "requestNetwork failed: ${e.message}")
                    }
                }

                val iface = buildVpnInterface(settings)
                vpnInterface = iface

                val controller = Libv2ray.newCoreController(V2RayCallback())
                controller.registerProcessFinder(object : ProcessFinder {
                    override fun findProcessByConnection(
                        network: String, src: String, srcPort: Long,
                        dst: String, dstPort: Long,
                    ): Long = 0L
                })
                coreController = controller

                controller.startLoop(config, iface.fd)
                _connectionState.value = ServiceState.RUNNING
                _connectedSince.value = System.currentTimeMillis()
                addDiagnostic("Connected: ${profile.name}")
                updateNotification("Connected — ${profile.name}")
                
                startStatsPolling()
                startLogcatReader() 

            } catch (e: Exception) {
                Log.e(TAG, "VPN start failed: ${e.message}", e)
                _lastError.value = e.message ?: e.javaClass.simpleName
                addDiagnostic("Start failed: ${e.message ?: e.javaClass.simpleName}")
                failVpn()
            }
        }
    }

    private fun stopVpn() {
        val s = _connectionState.value
        if (s == ServiceState.STOPPED || s == ServiceState.STOPPING) return
        _connectionState.value = ServiceState.STOPPING
        addDiagnostic("Stopping VPN")
        statsJob?.cancel()
        statsJob = null
        logcatJob?.cancel()
        logcatJob = null
        unregisterNetworkCallbackSafely()

        GlobalScope.launch(Dispatchers.IO) {
            teardownCore()

            withContext(Dispatchers.Main) {
                _connectionState.value = ServiceState.STOPPED
                _lastError.value = null
                _connectedSince.value = 0L
                _bytesIn.value = 0L
                _bytesOut.value = 0L
                addDiagnostic("Stopped")
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } catch (_: Exception) {}
            }
        }
    }

    // FIXED: To prevent freezing, stopLoop is called asynchronously, and the TUN interface is closed immediately.
    private fun teardownCore() {
        synchronized(this) {
            if (isTearingDown) return
            isTearingDown = true
        }
        
        val ctrl = coreController
        coreController = null

        // Run stopLoop in a separate background thread to avoid hanging the main service
        Thread {
            try { 
                ctrl?.stopLoop() 
            } catch (e: Throwable) { 
                Log.e(TAG, "stopLoop error: ${e.message}") 
            }
        }.start()

        // Close the VPN interface immediately so Android drops the VPN icon
        try { 
            vpnInterface?.close() 
        } catch (e: Throwable) { 
            Log.e(TAG, "iface close error: ${e.message}") 
        }
        vpnInterface = null
    }

    private fun failVpn() {
        if (_connectionState.value == ServiceState.STOPPED) {
            _connectionState.value = ServiceState.ERROR
            return
        }
        statsJob?.cancel()
        statsJob = null
        logcatJob?.cancel()
        logcatJob = null
        unregisterNetworkCallbackSafely()

        GlobalScope.launch(Dispatchers.IO) {
            teardownCore()
            withContext(Dispatchers.Main) {
                try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
                _bytesIn.value = 0L
                _bytesOut.value = 0L
                _connectedSince.value = 0L
                _connectionState.value = ServiceState.ERROR
                addDiagnostic("Service entered error state")
                stopSelf()
            }
        }
    }

    private fun unregisterNetworkCallbackSafely() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { connectivity.unregisterNetworkCallback(defaultNetworkCallback) } catch (_: Exception) {}
        }
    }

    private fun userAssetPath(): String {
        return (applicationContext.getExternalFilesDir("assets") ?: applicationContext.getDir("assets", 0)).absolutePath
    }

    private fun getDeviceIdForXUDPBaseKey(): String {
        val androidId = (Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "palazikVPN").toByteArray(Charsets.UTF_8)
        return Base64.encodeToString(androidId.copyOf(32), Base64.NO_PADDING or Base64.URL_SAFE)
    }

    private fun prepareGeodata() {
        val assets = applicationContext.assets
        val destDir = File(userAssetPath()).also { it.mkdirs() }

        listOf("geoip.dat", "geosite.dat").forEach { fileName ->
            val dest = File(destDir, fileName)
            if (!dest.exists() || dest.length() == 0L) {
                try {
                    assets.open(fileName).use { input -> FileOutputStream(dest).use { output -> input.copyTo(output) } }
                } catch (e: Exception) {
                    throw RuntimeException("Missing asset: $fileName", e)
                }
            }
        }
    }

    private fun initializeLibv2ray() {
        if (coreEnvInitialized.compareAndSet(false, true)) {
            try {
                Seq.setContext(applicationContext)
                Libv2ray.initCoreEnv(userAssetPath(), getDeviceIdForXUDPBaseKey())
            } catch (e: Exception) {
                coreEnvInitialized.set(false)
                throw e
            }
        }
    }

    private fun buildVpnInterface(settings: AppSettings): ParcelFileDescriptor {
        val builder = Builder()
            .setSession("palazikVPN")
            .setMtu(1500)
            .addAddress("10.10.14.1", 30)
            .addRoute("0.0.0.0", 0)

        runCatching {
            builder.addAddress("fd66:6ca7:14e7::1", 126)
            builder.addRoute("::", 0)
        }

        settings.dnsServers.forEach { dns ->
            runCatching { builder.addDnsServer(dns) }
        }

        val packages = settings.bypassPackages.filter { it != packageName }
        if (settings.splitTunnelMode == SplitTunnelMode.ONLY && packages.isNotEmpty()) {
            packages.forEach { pkg -> runCatching { builder.addAllowedApplication(pkg) } }
        } else {
            builder.addDisallowedApplication(packageName)
            packages.forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
        if (settings.lockdownMode) runCatching { builder.setBlocking(true) }

        return builder.establish() ?: throw IllegalStateException("establish() returned null")
    }

    private fun loadAppSettings(): AppSettings {
        val prefs = applicationContext.getSharedPreferences("palazik_profiles", Context.MODE_PRIVATE)
        return com.palazik.vpn.data.model.AppSettingsCodec.fromJson(prefs.getString("app_settings", null))
    }

    private fun loadActiveProfile(): VpnProfile? {
        val prefs = applicationContext.getSharedPreferences("palazik_profiles", Context.MODE_PRIVATE)
        val links = runCatching { JSONArray(prefs.getString("profiles_links", "[]")) }.getOrNull() ?: return null
        val meta = runCatching { JSONArray(prefs.getString("profiles_meta", "[]")) }.getOrNull() ?: return null

        for (i in 0 until meta.length()) {
            val item = meta.optJSONObject(i) ?: continue
            if (item.optBoolean("isActive", false)) return loadProfileById(item.optString("id"), links)
        }
        return null
    }

    private fun loadProfileById(id: String): VpnProfile? {
        val prefs = applicationContext.getSharedPreferences("palazik_profiles", Context.MODE_PRIVATE)
        val links = runCatching { JSONArray(prefs.getString("profiles_links", "[]")) }.getOrNull() ?: return null
        return loadProfileById(id, links)
    }

    private fun loadProfileById(id: String, links: JSONArray): VpnProfile? {
        for (i in 0 until links.length()) {
            val profile = com.palazik.vpn.data.codec.ProfileCodec.decode(links.optString(i))
            if (profile?.id == id) return profile
        }
        return null
    }

    private inner class V2RayCallback : CoreCallbackHandler {
        override fun onEmitStatus(level: Long, msg: String): Long {
            Log.d(TAG, "xray[$level]: $msg")
            addDiagnostic("xray[$level]: $msg")
            return 0L
        }

        override fun shutdown(): Long {
            Log.d(TAG, "xray: shutdown")
            addDiagnostic("xray requested shutdown")
            GlobalScope.launch(Dispatchers.Main) { stopVpn() }
            return 0L
        }

        override fun startup(): Long = 0L
    }

    private fun startLogcatReader() {
        logcatJob?.cancel()
        logcatJob = scope.launch {
            try {
                val process = Runtime.getRuntime().exec("logcat -v time -s Libv2ray GoLog")
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                var line: String? = reader.readLine()
                while (isActive && line != null) {
                    if (line.isNotEmpty() && !line.contains("---------")) {
                        val cleanLine = line.replace(Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d+\\s+\\d+\\s+\\d+\\s+[A-Z]\\s+"), "")
                        if (cleanLine.isNotEmpty()) {
                            addDiagnostic("[native] $cleanLine")
                        }
                    }
                    line = reader.readLine()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Logcat reader stopped: ${e.message}")
            }
        }
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                delay(1000)
                try {
                    val ctrl = coreController ?: break
                    val statsString = ctrl.queryAllOutboundTrafficStats()
                    if (statsString.isNotEmpty()) {
                        val entries = statsString.split(";")
                        for (entry in entries) {
                            val parts = entry.split(",")
                            if (parts.size == 3) {
                                val tag = parts[0]
                                val direction = parts[1]
                                val value = parts[2].toLongOrNull() ?: 0L
                                if (tag == "proxy") {
                                    if (direction == "downlink") {
                                        _bytesIn.value += value
                                    } else if (direction == "uplink") {
                                        _bytesOut.value += value
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun buildNotification(status: String): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopPi = PendingIntent.getService(this, 1, Intent(this, palazikVpnService::class.java).apply { action = ACTION_STOP }, PendingIntent.FLAG_IMMUTABLE)
        
        val builder = NotificationCompat.Builder(this, palazikVPNApp.CHANNEL_VPN)
            .setContentTitle("MJ")
            .setContentText(status)
            .setSmallIcon(R.drawable.ic_vpn_key)
            .setOngoing(true)
            .addAction(0, "Disconnect", stopPi)
            
        builder.setContentIntent(pi)
        return builder.build()
    }

    private fun updateNotification(status: String) {
        (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager).notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun addDiagnostic(message: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        _diagnostics.value = (_diagnostics.value + "$stamp $message").takeLast(500)
    }
}

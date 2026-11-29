package com.palazik.vpn.data.repository

import android.content.Context
import android.provider.Settings
import android.util.Base64
import android.util.Log
import com.palazik.vpn.data.codec.ProfileCodec
import com.palazik.vpn.data.model.AppSettings
import com.palazik.vpn.data.model.AppSettingsCodec
import com.palazik.vpn.data.model.PingMode
import com.palazik.vpn.data.model.ProfileValidator
import com.palazik.vpn.data.model.Subscription
import com.palazik.vpn.data.model.VpnProfile
import com.palazik.vpn.service.XrayConfigBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import go.Seq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class UpdateInfo(val version: String, val url: String)

@Singleton
class ProfileRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("direct") private val directClient: OkHttpClient,
    @Named("proxy")  private val proxyClient:  OkHttpClient,
) {
    private val prefs = context.getSharedPreferences("palazik_profiles", Context.MODE_PRIVATE)

    private val _profiles      = MutableStateFlow<List<VpnProfile>>(emptyList())
    val profiles: StateFlow<List<VpnProfile>> = _profiles.asStateFlow()

    private val _subscriptions = MutableStateFlow<List<Subscription>>(emptyList())
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _pingMode      = MutableStateFlow(PingMode.TCP)
    val pingMode: StateFlow<PingMode> = _pingMode.asStateFlow()

    private val _settings      = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val updateMutex = Mutex()

    private companion object {
        const val MAX_CONCURRENT_PINGS = 24
        var coreEnvInitialized = false
    }

    init { 
        runCatching { loadFromPrefs() }.onFailure { it.printStackTrace() }
    }

    fun addProfile(profile: VpnProfile) {
        var newProfile = profile
        if (_profiles.value.any { it.id == newProfile.id }) {
            newProfile = newProfile.copy(id = UUID.randomUUID().toString())
        }
        
        val shouldActivate = _profiles.value.none { it.isActive }
        _profiles.value = if (shouldActivate) {
            _profiles.value + newProfile.copy(isActive = true)
        } else {
            _profiles.value + newProfile.copy(isActive = false)
        }
        saveProfiles()
    }

    fun removeProfile(id: String) {
        _profiles.value = ensureActiveProfile(_profiles.value.filter { it.id != id })
        saveProfiles()
    }

    fun removeProfiles(ids: Set<String>) {
        _profiles.value = ensureActiveProfile(_profiles.value.filter { it.id !in ids })
        saveProfiles()
    }

    fun updateProfile(profile: VpnProfile) {
        _profiles.value = _profiles.value.map { if (it.id == profile.id) profile else it }
        saveProfiles()
    }

    fun getActiveProfile(): VpnProfile? = _profiles.value.firstOrNull { it.isActive }

    fun setActiveProfile(id: String) {
        _profiles.value = _profiles.value.map { it.copy(isActive = it.id == id) }
        saveProfiles()
    }

    fun addSubscription(sub: Subscription) {
        _subscriptions.value = _subscriptions.value + sub
        saveSubscriptions()
    }

    fun removeSubscription(id: String) {
        val newProfiles = ensureActiveProfile(_profiles.value.filter { it.subscriptionId != id })
        val newSubs     = _subscriptions.value.filter { it.id != id }
        _profiles.value      = newProfiles
        _subscriptions.value = newSubs
        saveProfiles()
        saveSubscriptions()
    }

    suspend fun updateSubscription(sub: Subscription): Result<Int> = withContext(Dispatchers.IO) {
        updateMutex.withLock {
            runCatching {
                val fetched = fetchSubscriptionBody(sub.url)
                val body = fetched.body
                val usage = parseUserInfo(fetched.userInfo)

                val freshProfiles = ProfileCodec.decodeSubscriptionBody(body)
                    .filter { ProfileValidator.validate(it).isEmpty() }
                    .map { 
                        var p = it.copy(subscriptionId = sub.id)
                        if (_profiles.value.any { existing -> existing.id == p.id }) {
                            p = p.copy(id = UUID.randomUUID().toString())
                        }
                        p
                    }
                    
                if (freshProfiles.isEmpty()) throw Exception("No valid profiles in subscription")

                val snapshot = _profiles.value
                
                fun VpnProfile.fingerprint() = listOf(
                    address, port, uuid, protocol.name, transport.name, path, host, security.name, sni,
                ).joinToString("|")

                val oldSubProfiles = snapshot.filter { it.subscriptionId == sub.id }
                val oldFingerprints = oldSubProfiles.map { it.fingerprint() }.toSet()

                val newProfiles = freshProfiles.filter { it.fingerprint() !in oldFingerprints }
                val mergedSubProfiles = oldSubProfiles + newProfiles
                
                val retained = snapshot.filter { it.subscriptionId != sub.id }
                val finalList = retained + mergedSubProfiles
                val finalProfiles = if (finalList.none { it.isActive } && finalList.isNotEmpty()) {
                    finalList.mapIndexed { index, p -> if (index == 0) p.copy(isActive = true) else p }
                } else {
                    finalList
                }

                _profiles.value = finalProfiles
                saveProfiles()

                val updated = sub.copy(
                    lastUpdated  = System.currentTimeMillis(),
                    profileCount = mergedSubProfiles.size,
                    uploadBytes    = usage?.upload ?: sub.uploadBytes,
                    downloadBytes  = usage?.download ?: sub.downloadBytes,
                    totalBytes     = usage?.total ?: sub.totalBytes,
                    expireEpochSec = usage?.expire ?: sub.expireEpochSec,
                )
                _subscriptions.value = _subscriptions.value.map { if (it.id == sub.id) updated else it }
                saveSubscriptions()

                newProfiles.size
            }
        }
    }

    suspend fun updateAllSubscriptions(): List<Result<Int>> =
        _subscriptions.value.map { updateSubscription(it) }

    suspend fun updateGeoFiles(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val targets = buildList {
                _settings.value.geoipUrl.trim().takeIf { it.isNotBlank() }?.let { add("geoip.dat" to it) }
                _settings.value.geositeUrl.trim().takeIf { it.isNotBlank() }?.let { add("geosite.dat" to it) }
            }
            if (targets.isEmpty()) throw Exception("No geo file URLs set")

            val dir = (context.getExternalFilesDir("assets") ?: context.getDir("assets", 0)).also { it.mkdirs() }

            targets.forEach { (fileName, url) ->
                val req = Request.Builder().url(url).build()
                directClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("$fileName: HTTP ${resp.code}")
                    val bytes = resp.body?.bytes()?.takeIf { it.isNotEmpty() }
                        ?: throw Exception("$fileName: empty response")
                    File(dir, fileName).writeBytes(bytes)
                }
            }
            targets.size
        }
    }

    suspend fun provisionWarp(): Result<Unit> = withContext(Dispatchers.IO) {
        com.palazik.vpn.data.warp.WarpProvisioner.register(directClient).map { addProfile(it) }
    }

    suspend fun checkForUpdate(currentVersion: String): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/palazik/palazikVPN/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .build()
            val body = directClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                resp.body?.string()?.takeIf { it.isNotBlank() } ?: throw Exception("Empty response")
            }
            val json = JSONObject(body)
            val tag  = json.optString("tag_name").takeIf { it.isNotBlank() } ?: return@runCatching null
            val url  = json.optString("html_url").ifBlank { "https://github.com/palazik/palazikVPN/releases" }
            if (isNewerVersion(tag, currentVersion)) UpdateInfo(tag.trimStart('v', 'V'), url) else null
        }
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(v: String) = v.trimStart('v', 'V').split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun setPingMode(mode: PingMode) {
        _pingMode.value = mode
        prefs.edit().putString("ping_mode", mode.name).apply()
    }

    suspend fun pingProfile(profile: VpnProfile): Long = withContext(Dispatchers.IO) {
        val latency = measureLatency(profile)
        updateProfile(profile.copy(latencyMs = latency, lastTested = System.currentTimeMillis()))
        latency
    }

    // ⚠️ برگرداندن کد اصلی و سریع (Parallel) به همراه قابلیت نمایش درصد پیشرفت
    suspend fun pingProfiles(profiles: List<VpnProfile>, onProgress: ((Int, Int) -> Unit)? = null): Unit = withContext(Dispatchers.IO) {
        if (profiles.isEmpty()) return@withContext
        val gate = Semaphore(MAX_CONCURRENT_PINGS)
        val total = profiles.size
        val completed = AtomicInteger(0)

        val results = profiles
            .map { p -> async { 
                gate.withPermit { 
                    val res = p.id to measureLatency(p)
                    val current = completed.incrementAndGet()
                    onProgress?.invoke(current, total)
                    res
                } 
            } }
            .awaitAll()
            .toMap()
            
        val now = System.currentTimeMillis()
        _profiles.value = _profiles.value.map { p ->
            results[p.id]?.let { p.copy(latencyMs = it, lastTested = now) } ?: p
        }
        saveProfiles()
    }

    private suspend fun measureLatency(profile: VpnProfile): Long = runCatching {
        when (_pingMode.value) {
            PingMode.TCP  -> tcpPing(profile)
            PingMode.HTTP -> httpPing(head = false)
            PingMode.REAL -> realPing(profile)
        }
    }.getOrElse { -1L }

    private fun tcpPing(profile: VpnProfile): Long {
        var best = -1L
        repeat(2) {
            val start = System.currentTimeMillis()
            runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(profile.address, profile.port), 3000)
                }
            }.onSuccess {
                val t = System.currentTimeMillis() - start
                if (best == -1L || t < best) best = t
            }
        }
        return best
    }

    private fun httpPing(head: Boolean): Long {
        val req = Request.Builder().url("https://cp.cloudflare.com/")
            .apply { if (head) head() else get() }
            .build()
        val start = System.currentTimeMillis()
        proxyClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 204) throw Exception("HTTP ${resp.code}")
        }
        return System.currentTimeMillis() - start
    }

    private fun realPing(profile: VpnProfile): Long {
        return runCatching {
            initLibv2ray()
            val config = XrayConfigBuilder.build(profile, _settings.value)
            val testUrl = "https://cp.cloudflare.com/"
            val delay = Libv2ray.measureOutboundDelay(config, testUrl)
            if (delay < 0) -1L else delay
        }.getOrElse { -1L }
    }

    private fun initLibv2ray() {
        if (coreEnvInitialized) return
        synchronized(this) {
            if (coreEnvInitialized) return
            try {
                Seq.setContext(context)
                val assetPath = (context.getExternalFilesDir("assets") ?: context.getDir("assets", 0)).absolutePath
                val destDir = File(assetPath).also { it.mkdirs() }
                listOf("geoip.dat", "geosite.dat").forEach { fileName ->
                    val dest = File(destDir, fileName)
                    if (!dest.exists() || dest.length() == 0L) {
                        context.assets.open(fileName).use { input -> FileOutputStream(dest).use { output -> input.copyTo(output) } }
                    }
                }
                
                val androidId = (Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "palazikVPN").toByteArray(Charsets.UTF_8)
                val baseKey = Base64.encodeToString(androidId.copyOf(32), Base64.NO_PADDING or Base64.URL_SAFE)
                Libv2ray.initCoreEnv(assetPath, baseKey)
                coreEnvInitialized = true
            } catch (e: Exception) {
                Log.e("ProfileRepository", "Failed to init libv2ray: ${e.message}")
            }
        }
    }

    fun exportProfilesText(): String =
        _profiles.value.joinToString("\n") { ProfileCodec.encodeMj(it) }

    fun importProfilesText(body: String): Int {
        val parsed = ProfileCodec.decodeSubscriptionBody(body)
            .filter { ProfileValidator.validate(it).isEmpty() }
        if (parsed.isEmpty()) return 0
        val existingIds = _profiles.value.map { it.id }.toSet()
        var hasActive = _profiles.value.any { it.isActive }
        val toAdd = parsed
            .filter { it.id !in existingIds }
            .map { p ->
                val activate = !hasActive
                if (activate) hasActive = true
                p.copy(isActive = activate)
            }
        if (toAdd.isEmpty()) return 0
        _profiles.value = _profiles.value + toAdd
        saveProfiles()
        return toAdd.size
    }

    private fun saveProfiles() {
        runCatching {
            val links = JSONArray()
            val meta  = JSONArray()
            _profiles.value.forEach { p ->
                runCatching { links.put(ProfileCodec.encodeMj(p)) }
                runCatching {
                    meta.put(JSONObject().apply {
                        put("id",         p.id)
                        put("isActive",   p.isActive)
                        put("latency",    p.latencyMs)
                        put("lastTested", p.lastTested)
                        put("subId",      p.subscriptionId ?: "")
                    })
                }
            }
            prefs.edit()
                .putString("profiles_links", links.toString())
                .putString("profiles_meta",  meta.toString())
                .apply()
        }.onFailure { it.printStackTrace() }
    }

    private fun ensureActiveProfile(profiles: List<VpnProfile>): List<VpnProfile> {
        if (profiles.isEmpty() || profiles.any { it.isActive }) return profiles
        return profiles.mapIndexed { index, profile -> profile.copy(isActive = index == 0) }
    }

    private fun saveSubscriptions() {
        runCatching {
            val arr = JSONArray()
            _subscriptions.value.forEach { sub ->
                runCatching {
                    arr.put(JSONObject().apply {
                        put("id",           sub.id)
                        put("name",         sub.name)
                        put("url",          sub.url)
                        put("lastUpdated",  sub.lastUpdated)
                        put("profileCount", sub.profileCount)
                        put("uploadBytes",    sub.uploadBytes)
                        put("downloadBytes",  sub.downloadBytes)
                        put("totalBytes",     sub.totalBytes)
                        put("expireEpochSec", sub.expireEpochSec)
                    })
                }
            }
            prefs.edit().putString("subscriptions_json", arr.toString()).apply()
        }.onFailure { it.printStackTrace() }
    }

    private fun loadFromPrefs() {
        val linksJson = prefs.getString("profiles_links", null)
        val metaJson  = prefs.getString("profiles_meta",  null)

        data class Meta(val isActive: Boolean, val latency: Long, val lastTested: Long, val subId: String?)
        val metaMap = mutableMapOf<String, Meta>()
        if (metaJson != null) runCatching {
            val arr = JSONArray(metaJson)
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    metaMap[o.getString("id")] = Meta(
                        isActive   = o.optBoolean("isActive", false),
                        latency    = o.optLong("latency", -1L),
                        lastTested = o.optLong("lastTested", 0L),
                        subId      = o.optString("subId").takeIf { it.isNotEmpty() },
                    )
                }
            }
        }

        if (linksJson != null) runCatching {
            val arr    = JSONArray(linksJson)
            val loaded = mutableListOf<VpnProfile>()
            for (i in 0 until arr.length()) {
                runCatching {
                    ProfileCodec.decode(arr.getString(i))?.let { profile ->
                        val m = metaMap[profile.id]
                        loaded.add(profile.copy(
                            isActive       = m?.isActive ?: false,
                            latencyMs      = m?.latency  ?: -1L,
                            lastTested     = m?.lastTested ?: 0L,
                            subscriptionId = m?.subId    ?: profile.subscriptionId,
                        ))
                    }
                }
            }
            _profiles.value = loaded.distinctBy { it.id }
        }

        val subsJson = prefs.getString("subscriptions_json", null)
        if (subsJson != null) runCatching {
            val arr    = JSONArray(subsJson)
            val loaded = mutableListOf<Subscription>()
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    loaded.add(Subscription(
                        id           = o.getString("id"),
                        name         = o.getString("name"),
                        url          = o.getString("url"),
                        lastUpdated  = o.optLong("lastUpdated", 0L),
                        profileCount = o.optInt("profileCount", 0),
                        uploadBytes    = o.optLong("uploadBytes", -1L),
                        downloadBytes  = o.optLong("downloadBytes", -1L),
                        totalBytes     = o.optLong("totalBytes", -1L),
                        expireEpochSec = o.optLong("expireEpochSec", -1L),
                    ))
                }
            }
            _subscriptions.value = loaded.distinctBy { it.id }
        }

        val saved = prefs.getString("ping_mode", PingMode.TCP.name)
        _pingMode.value = runCatching { PingMode.valueOf(saved ?: "") }.getOrElse {
            when (saved) {
                "PROXY_GET",  "HTTP_GET", "HTTP_HEAD" -> PingMode.HTTP
                "REAL" -> PingMode.REAL
                else   -> PingMode.TCP
            }
        }

        val settingsJson = prefs.getString(AppSettingsCodec.KEY, null)
        if (settingsJson != null) {
            runCatching { _settings.value = AppSettingsCodec.fromJson(settingsJson) }
        }
    }

    fun updateSettings(settings: AppSettings) {
        val normalized = settings.copy(
            dnsServers = settings.dnsServers.map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { AppSettings().dnsServers },
            remoteDns = settings.remoteDns.trim().ifBlank { AppSettings().remoteDns },
            directDns = settings.directDns.trim().ifBlank { AppSettings().directDns },
            bypassPackages = settings.bypassPackages.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            subscriptionUpdateIntervalHours = settings.subscriptionUpdateIntervalHours.coerceAtLeast(2L),
            subscriptionUserAgent = settings.subscriptionUserAgent.trim().ifBlank { AppSettings().subscriptionUserAgent },
            customDirectDomains = settings.customDirectDomains.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            customBlockedDomains = settings.customBlockedDomains.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        )
        _settings.value = normalized
        saveSettings()
    }

    private fun saveSettings() {
        prefs.edit().putString(AppSettingsCodec.KEY, AppSettingsCodec.toJson(_settings.value)).apply()
    }

    private fun fetchSubscriptionBody(url: String): SubscriptionFetch {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", _settings.value.subscriptionUserAgent.ifBlank { "v2rayNG/1.0" })
            .build()

        val proxyResult = runCatching {
            proxyClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: throw Exception("Empty body")
                SubscriptionFetch(body, resp.header("Subscription-Userinfo"))
            }
        }
        if (proxyResult.isSuccess) return proxyResult.getOrThrow()

        return directClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
            val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: throw Exception("Empty body from direct fetch")
            SubscriptionFetch(body, resp.header("Subscription-Userinfo"))
        }
    }

    private data class SubscriptionFetch(val body: String, val userInfo: String?)

    private data class Usage(val upload: Long, val download: Long, val total: Long, val expire: Long)

    private fun parseUserInfo(raw: String?): Usage? {
        if (raw.isNullOrBlank()) return null
        val map = raw.split(";")
            .mapNotNull { part ->
                val kv = part.split("=", limit = 2)
                if (kv.size == 2) kv[0].trim().lowercase() to (kv[1].trim().toLongOrNull() ?: return@mapNotNull null)
                else null
            }.toMap()
        if (map.isEmpty()) return null
        return Usage(
            upload   = map["upload"] ?: -1L,
            download = map["download"] ?: -1L,
            total    = map["total"] ?: -1L,
            expire   = map["expire"] ?: -1L,
        )
    }
}

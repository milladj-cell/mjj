package com.palazik.vpn.data.codec

import android.net.Uri
import android.util.Base64
import com.palazik.vpn.data.model.*
import org.json.JSONObject
import java.util.UUID

object ProfileCodec {

    fun decode(raw: String): VpnProfile? = runCatching {
        val trimmed = raw.trim()
        val scheme = trimmed.substringBefore("://", "").lowercase()
        when {
            scheme == "mjvpn"                   -> decodeMj(trimmed) 
            trimmed.startsWith("vmess://")      -> decodeVmess(trimmed)
            trimmed.startsWith("vless://")      -> decodeVless(trimmed)
            trimmed.startsWith("ss://")         -> decodeShadowsocks(trimmed)
            trimmed.startsWith("trojan://")     -> decodeTrojan(trimmed)
            trimmed.startsWith("hysteria2://")  -> decodeHysteria2(trimmed)
            trimmed.startsWith("wireguard://")  -> decodeWireguard(trimmed)
            trimmed.startsWith("socks5://")     -> decodeSocks5(trimmed)
            trimmed.startsWith("socks4://")     -> decodeSocks5(trimmed)
            trimmed.startsWith("http://")       -> decodeHttp(trimmed)
            trimmed.startsWith("https://")      -> decodeHttp(trimmed)
            trimmed.startsWith("httpproxy://")  -> decodeHttp(trimmed.replaceFirst("httpproxy://", "http://"))
            trimmed.startsWith("tuic://")       -> decodeTuic(trimmed)
            trimmed.startsWith("anytls://")     -> decodeAnyTls(trimmed)
            trimmed.startsWith("xhttp://")      -> decodeXhttp(trimmed)
            trimmed.startsWith("shadowtls://")  -> decodeShadowTls(trimmed)
            trimmed.startsWith("masque://")     -> decodeMasque(trimmed)
            else -> null
        }
    }.getOrNull()

    fun decodeSubscriptionBody(body: String): List<VpnProfile> {
        val trimmed = body.trim()
        val fromBase64 = listOf(Base64.DEFAULT, Base64.URL_SAFE).firstNotNullOfOrNull { flags ->
            runCatching { String(Base64.decode(trimmed, flags)) }.getOrNull()
                ?.lines()
                ?.mapNotNull { decode(it.trim()) }
                ?.takeIf { it.isNotEmpty() }
        }
        if (fromBase64 != null) return fromBase64
        return trimmed.lines().mapNotNull { decode(it.trim()) }
    }

    fun encodeNative(p: VpnProfile): String = when (p.protocol) {
        Protocol.VMESS       -> encodeVmess(p)
        Protocol.VLESS       -> encodeVless(p)
        Protocol.SHADOWSOCKS -> encodeShadowsocks(p)
        Protocol.TROJAN      -> encodeTrojan(p)
        Protocol.HYSTERIA2   -> encodeHysteria2(p)
        Protocol.WIREGUARD   -> encodeWireguard(p)
        Protocol.SOCKS5      -> encodeSocks5(p)
        Protocol.HTTP        -> encodeHttp(p)
        Protocol.TUIC        -> encodeTuic(p)
        Protocol.ANYTLS      -> encodeAnyTls(p)
        Protocol.SHADOWTLS   -> encodeShadowTls(p)
        Protocol.MASQUE      -> encodeMasque(p)
    }

    fun encodeMj(p: VpnProfile): String {
        val json = JSONObject().apply {
            put("v", 1)
            put("id", p.id)
            put("proto", p.protocol.name)
            put("addr", p.address)
            put("port", p.port)
            put("uuid", p.uuid)
            put("transport", p.transport.name)
            put("path", p.path)
            put("host", p.host)
            put("flow", p.flow)
            put("security", p.security.name)
            put("sni", p.sni)
            put("fp", p.fingerprint)
            put("pubkey", p.publicKey)
            put("shortId", p.shortId)
            put("spiderX", p.spiderX)
            put("allowInsecure", p.allowInsecure)
            if (p.pinnedPeerCertSha256.isNotBlank()) put("pcs", p.pinnedPeerCertSha256)
            put("vlessEncryption", p.vlessEncryption)
            put("xhttpMode", p.xhttpMode)
            put("xhttpExtra", p.xhttpExtra)
            put("vmessScy", p.vmessSecurity)
            put("vmessExperiments", p.vmessExperiments)
            put("ssMethod", p.ssMethod)
            put("ssPwd", p.ssPassword)
            put("ssUot", p.ssUot)
            put("ssUotVersion", p.ssUotVersion)
            put("shadowTlsPwd", p.shadowTlsPassword)
            put("shadowTlsVer", p.shadowTlsVersion)
            put("wgPriv", p.wgPrivateKey)
            put("wgPub", p.wgPeerPublicKey)
            put("wgPsk", p.wgPreSharedKey)
            put("wgEndp", p.wgEndpoint)
            put("wgDns", p.wgDns)
            put("wgMtu", p.wgMtu)
            put("wgReserved", p.wgReserved)
            put("masqueIp", p.masqueTunnelIp)
            put("hystPwd", p.hystPassword)
            put("hystObfs", p.hystObfs)
            put("hystObfsPwd", p.hystObfsPassword)
            put("muxEnabled", p.muxEnabled)
            put("fragmentEnabled", p.fragmentEnabled)
            put("name", p.name)
            if (p.echConfig.isNotBlank()) put("echConfig", p.echConfig)
        }.toString()
        val b64 = Base64.encodeToString(json.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        return "mjvpn://$b64#${Uri.encode(p.name)}"
    }

    private fun decodeMj(raw: String): VpnProfile {
        val b64 = raw.substringAfter("://").substringBefore("#")
        val json = JSONObject(String(Base64.decode(b64, Base64.URL_SAFE)))
        val protoStr = json.optString("proto", "VLESS")
        val protocol = runCatching { Protocol.valueOf(protoStr) }.getOrDefault(Protocol.VLESS)
        val transportStr = json.optString("transport", "TCP")
        val transport = runCatching { Transport.valueOf(transportStr) }.getOrDefault(Transport.TCP)
        val savedId = json.optString("id").takeIf { it.isNotEmpty() }
        return VpnProfile(
            id          = savedId ?: UUID.randomUUID().toString(),
            protocol    = protocol,
            address     = json.optString("addr"),
            port        = json.optInt("port", 443),
            uuid        = json.optString("uuid"),
            transport   = transport,
            path        = json.optString("path", "/"),
            host        = json.optString("host"),
            flow        = json.optString("flow", ""),
            security    = runCatching { Security.valueOf(json.optString("security", "TLS")) }.getOrDefault(Security.TLS),
            sni         = json.optString("sni"),
            fingerprint = json.optString("fp", "chrome"),
            publicKey   = json.optString("pubkey"),
            shortId     = json.optString("shortId"),
            spiderX     = json.optString("spiderX"),
            allowInsecure = json.optBoolean("allowInsecure", false),
            pinnedPeerCertSha256 = json.optString("pcs").ifBlank { json.optString("pinnedPeerCertSha256") },
            vlessEncryption = json.optString("vlessEncryption", "none").ifBlank { "none" },
            xhttpMode   = json.optString("xhttpMode", "auto"),
            xhttpExtra  = json.optString("xhttpExtra", ""),
            vmessSecurity = json.optString("vmessScy", "auto").ifBlank { "auto" },
            vmessExperiments = json.optString("vmessExperiments", ""),
            ssMethod    = json.optString("ssMethod", "chacha20-ietf-poly1305"),
            ssPassword  = json.optString("ssPwd"),
            ssUot       = json.optBoolean("ssUot", false),
            ssUotVersion = json.optInt("ssUotVersion", 2).coerceIn(1, 2),
            shadowTlsPassword = json.optString("shadowTlsPwd"), 
            shadowTlsVersion = json.optInt("shadowTlsVer", 3),  
            wgPrivateKey    = json.optString("wgPriv"),
            wgPeerPublicKey = json.optString("wgPub"),
            wgPreSharedKey  = json.optString("wgPsk"),
            wgEndpoint      = json.optString("wgEndp"),
            wgDns           = json.optString("wgDns", "1.1.1.1"),
            wgMtu           = json.optInt("wgMtu", 1280),
            wgReserved      = json.optString("wgReserved"),
            masqueTunnelIp  = json.optString("masqueIp", ""),
            hystPassword    = json.optString("hystPwd"),
            hystObfs        = json.optString("hystObfs"),
            hystObfsPassword = json.optString("hystObfsPwd"),
            muxEnabled  = json.optBoolean("muxEnabled", false), 
            fragmentEnabled = json.optBoolean("fragmentEnabled", false),
            name        = json.optString("name", "Imported"),
            echConfig   = json.optString("echConfig", ""),
        )
    }

    private fun decodeMasque(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }

        val serverAddress = uri.host ?: ""
        val serverPort = uri.port.takeIf { it > 0 } ?: 443

        var privKey = params["privateKey"] ?: params["privatekey"] ?: params["private_key"] ?: ""
        if (privKey.isEmpty() && !uri.userInfo.isNullOrBlank()) {
            privKey = uri.userInfo ?: ""
        }

        var pubKey = params["publicKey"] ?: params["publickey"] ?: params["public_key"] ?: ""
        if (pubKey.isEmpty() && privKey.isNotEmpty()) {
            pubKey = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEIaU7MToJm9NKp8YfGxR6r+/h4mcG7SxI8tsW8OR1A5tv/zCzVbCRRh2t87/kxnP6lAy0lkr7qYwu+ox+k3dr6w=="
        }

        var tunnelIp = params["ip"] ?: ""
        if (tunnelIp.isEmpty() && params["address"] != null) {
            tunnelIp = Uri.decode(params["address"]!!) // ⚠️ خواندن کامل IPv4 و IPv6
        }

        val dnsParam = params["dns"] ?: params["remoteDNS"] ?: "1.1.1.1, 8.8.8.8"
        val dnsList = dnsParam.split(",", " ")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")

        val sni = params["sni"] ?: "www.cloudflare.com"
        val transportParam = params["transport"] ?: params["alpn"] ?: params["type"] ?: "h2"
        val transport = if (transportParam.contains("h3")) Transport.QUIC else Transport.H2

        return VpnProfile(
            name            = Uri.decode(uri.fragment ?: "MASQUE"),
            protocol        = Protocol.MASQUE,
            address         = serverAddress,
            port            = serverPort,
            wgPrivateKey    = Uri.decode(privKey),
            wgPeerPublicKey = Uri.decode(pubKey),
            masqueTunnelIp  = tunnelIp, 
            wgDns           = dnsList,
            sni             = sni,
            fingerprint     = "chrome",
            security        = Security.TLS,
            transport       = transport,
        )
    }

    private fun encodeMasque(p: VpnProfile): String {
        val builder = Uri.Builder().scheme("masque")
            .authority("${p.address}:${p.port}")
            .appendQueryParameter("publicKey", p.wgPeerPublicKey)
            .appendQueryParameter("privateKey", p.wgPrivateKey)
            .appendQueryParameter("dns", p.wgDns)
            .appendQueryParameter("udp", "1")
            .appendQueryParameter("sni", p.sni)
        
        if (p.masqueTunnelIp.isNotBlank()) {
            builder.appendQueryParameter("ip", p.masqueTunnelIp)
        }
        
        if (p.transport == Transport.QUIC) {
            builder.appendQueryParameter("alpn", "h3")
        } else {
            builder.appendQueryParameter("alpn", "h2")
        }
        
        return builder.fragment(p.name).build().toString()
    }

    private fun decodeVmess(raw: String): VpnProfile {
        val b64  = raw.removePrefix("vmess://")
        val json = JSONObject(String(Base64.decode(b64, Base64.DEFAULT)))
        val transport = when (json.optString("net")) {
            "ws"          -> Transport.WS
            "grpc"        -> Transport.GRPC
            "h2"          -> Transport.H2
            "quic"        -> Transport.QUIC
            "xhttp"       -> Transport.XHTTP
            "kcp"         -> Transport.MKCP
            "httpupgrade" -> Transport.HTTPUPGRADE
            else          -> Transport.TCP
        }
        val security = when (json.optString("tls")) {
            "tls"    -> Security.TLS
            "xtls"   -> Security.XTLS
            "reality"-> Security.REALITY
            else     -> Security.NONE
        }
        return VpnProfile(
            name      = json.optString("ps", "VMess"),
            protocol  = Protocol.VMESS,
            address   = json.optString("add"),
            port      = json.optString("port").toIntOrNull() ?: 443,
            uuid      = json.optString("id"),
            transport = transport,
            path      = json.optString("path", "/"),
            host      = json.optString("host"),
            security  = security,
            sni       = json.optString("sni"),
            vmessSecurity = json.optString("scy", "auto").ifBlank { "auto" },
            vmessExperiments = json.optString("experiments", ""),
            allowInsecure = json.optString("allowInsecure") == "1" || json.optString("allowInsecure").equals("true", true),
            pinnedPeerCertSha256 = json.optString("pcs").ifBlank { json.optString("pinnedPeerCertSha256") },
        )
    }

    private fun decodeVless(raw: String): VpnProfile {
        val uri  = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val transport = Transport.values().firstOrNull { it.name.equals(params["type"], true) } ?: Transport.TCP
        
        val finalPath = if (transport == Transport.GRPC) {
            params["serviceName"] ?: params["path"] ?: ""
        } else {
            params["path"] ?: "/"
        }

        val security = when (params["security"]) {
            "tls"    -> Security.TLS
            "reality"-> Security.REALITY
            "xtls"   -> Security.XTLS
            else     -> Security.NONE
        }
        return VpnProfile(
            name        = Uri.decode(uri.fragment ?: "VLESS"),
            protocol    = Protocol.VLESS,
            address     = uri.host ?: "",
            port        = uri.port.takeIf { it > 0 } ?: 443,
            uuid        = uri.userInfo ?: "",
            transport   = transport,
            path        = finalPath,
            host        = params["host"] ?: "",
            flow        = params["flow"] ?: "", 
            security    = security,
            sni         = params["sni"] ?: "",
            fingerprint = params["fp"] ?: "chrome",
            publicKey   = params["pbk"] ?: "",
            shortId     = params["sid"] ?: "",
            spiderX     = params["spx"] ?: "", 
            vlessEncryption = params["encryption"]?.ifBlank { "none" } ?: "none",
            xhttpMode   = params["mode"] ?: "auto",
            xhttpExtra  = params["extra"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1" ||
                            params["allowInsecure"].equals("true", true) || params["insecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
            echConfig   = params["ech"] ?: "",
        )
    }

    private fun decodeShadowsocks(raw: String): VpnProfile {
        val fragment = raw.substringAfter("#", "Shadowsocks")
        val body     = raw.removePrefix("ss://").substringBefore("#")
        return try {
            val decodedWhole = if ("@" !in body) decodeBase64OrNull(body.substringBefore("?")) else null
            val uri = Uri.parse("ss://${decodedWhole ?: body}")
            val userInfo = uri.userInfo ?: decodedWhole?.substringBeforeLast("@").orEmpty()
            val methodPwd = if (userInfo.contains(":")) userInfo else decodeBase64(userInfo)
            val method  = methodPwd.substringBefore(":")
            val pwd     = methodPwd.substringAfter(":")
            val params  = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
            VpnProfile(
                name       = Uri.decode(fragment),
                protocol   = Protocol.SHADOWSOCKS,
                address    = uri.host ?: "",
                port       = uri.port.takeIf { it > 0 } ?: 8388,
                ssMethod   = method,
                ssPassword = pwd,
                ssUot      = params["uot"] == "1" || params["uot"].equals("true", true),
                ssUotVersion = params["uot-version"]?.toIntOrNull()?.coerceIn(1, 2) ?: 2,
                security   = Security.NONE,
                transport  = Transport.TCP,
            )
        } catch (_: Exception) {
            VpnProfile(name = Uri.decode(fragment), protocol = Protocol.SHADOWSOCKS)
        }
    }

    private fun decodeBase64(value: String): String =
        decodeBase64OrNull(value) ?: String(Base64.decode(value, Base64.DEFAULT))

    private fun decodeBase64OrNull(value: String): String? {
        val trimmed = value.trim()
        val normalized = trimmed.padEnd(trimmed.length + (4 - trimmed.length % 4) % 4, '=')
        return listOf(Base64.DEFAULT, Base64.URL_SAFE).firstNotNullOfOrNull { flags ->
            runCatching { String(Base64.decode(normalized, flags)) }.getOrNull()
        }
    }

    private fun decodeTrojan(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val transport = Transport.values().firstOrNull { it.name.equals(params["type"], true) } ?: Transport.TCP
        val finalPath = if (transport == Transport.GRPC) {
            params["serviceName"] ?: params["path"] ?: ""
        } else {
            params["path"] ?: "/"
        }
        val security = when (params["security"]?.lowercase()) {
            "none"    -> Security.NONE
            "reality" -> Security.REALITY
            "xtls"    -> Security.XTLS
            else      -> Security.TLS
        }
        return VpnProfile(
            name        = Uri.decode(uri.fragment ?: "Trojan"),
            protocol    = Protocol.TROJAN,
            address     = uri.host ?: "",
            port        = uri.port.takeIf { it > 0 } ?: 443,
            uuid        = uri.userInfo ?: "",
            transport   = transport,
            path        = finalPath,
            host        = params["host"] ?: "",
            flow        = params["flow"] ?: "",
            security    = security,
            sni         = params["sni"] ?: "",
            fingerprint = params["fp"]?.ifBlank { "chrome" } ?: "chrome",
            publicKey   = params["pbk"] ?: "",
            shortId     = params["sid"] ?: "",
            spiderX     = params["spx"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1" ||
                            params["allowInsecure"].equals("true", true) || params["insecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
        )
    }

    private fun decodeHysteria2(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        return VpnProfile(
            name         = Uri.decode(uri.fragment ?: "Hysteria2"),
            protocol     = Protocol.HYSTERIA2,
            address      = uri.host ?: "",
            port         = uri.port.takeIf { it > 0 } ?: 443,
            hystPassword = uri.userInfo ?: "",
            sni          = params["sni"] ?: "",
            hystObfs     = params["obfs"] ?: "",
            hystObfsPassword = params["obfs-password"] ?: "",
            allowInsecure = params["insecure"] == "1" || params["allowInsecure"] == "1" ||
                            params["insecure"].equals("true", true) || params["allowInsecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
        )
    }

    private fun decodeWireguard(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        
        val decodedPrivateKey = uri.userInfo?.let { Uri.decode(it) } ?: params["privatekey"] ?: params["privateKey"] ?: ""

        return VpnProfile(
            name            = Uri.decode(uri.fragment ?: "WireGuard"),
            protocol        = Protocol.WIREGUARD,
            address         = params["address"] ?: params["localaddress"] ?: params["localAddress"] ?: "10.0.0.2/32",
            port            = uri.port.takeIf { it > 0 } ?: 51820,
            wgPrivateKey    = decodedPrivateKey,
            wgPeerPublicKey = params["publickey"] ?: params["publicKey"] ?: "",
            wgPreSharedKey  = params["presharedkey"] ?: params["preSharedKey"] ?: "",
            wgEndpoint      = params["endpoint"] ?: params["peer"] ?: uri.host?.let { host -> "$host:${uri.port.takeIf { it > 0 } ?: 51820}" } ?: "",
            wgDns           = params["dns"] ?: "1.1.1.1",
            wgMtu           = params["mtu"]?.toIntOrNull() ?: 1280,
            wgReserved      = normalizeReserved(params["reserved"] ?: ""),
        )
    }

    private fun normalizeReserved(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if ("," in trimmed || " " in trimmed) {
            val ints = trimmed.split(",", " ").map { it.trim() }.filter { it.isNotEmpty() }
                .mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
            return if (ints.size == 3) ints.joinToString(",") else ""
        }
        val bytes = listOf(Base64.DEFAULT, Base64.URL_SAFE).firstNotNullOfOrNull { flags ->
            runCatching { Base64.decode(trimmed, flags) }.getOrNull()?.takeIf { it.size == 3 }
        }
        return bytes?.joinToString(",") { (it.toInt() and 0xFF).toString() } ?: ""
    }

    private fun decodeSocks5(raw: String): VpnProfile {
        val uri = Uri.parse(raw)
        return VpnProfile(
            name     = Uri.decode(uri.fragment ?: "SOCKS5"),
            protocol = Protocol.SOCKS5,
            address  = uri.host ?: "",
            port     = uri.port.takeIf { it > 0 } ?: 1080,
            uuid     = uri.userInfo ?: "",
        )
    }

    private fun decodeHttp(raw: String): VpnProfile {
        val uri = Uri.parse(raw)
        return VpnProfile(
            name      = Uri.decode(uri.fragment ?: "HTTP"),
            protocol  = Protocol.HTTP,
            address   = uri.host ?: "",
            port      = uri.port.takeIf { it > 0 } ?: 8080,
            uuid      = uri.userInfo ?: "",
            security  = Security.NONE,
            transport = Transport.TCP,
        )
    }

    private fun decodeTuic(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val userInfo = uri.userInfo ?: ""
        val uuid     = userInfo.substringBefore(":")
        val password = userInfo.substringAfter(":", "")
        return VpnProfile(
            name       = Uri.decode(uri.fragment ?: "TUIC"),
            protocol   = Protocol.TUIC,
            address    = uri.host ?: "",
            port       = uri.port.takeIf { it > 0 } ?: 443,
            uuid       = uuid,
            ssPassword = password.ifEmpty { params["password"] ?: "" },
            security   = Security.TLS,
            sni        = params["sni"] ?: "",
            allowInsecure = params["insecure"] == "1" || params["allowInsecure"] == "1" ||
                            params["insecure"].equals("true", true) || params["allowInsecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
        )
    }

    private fun decodeAnyTls(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val security = when (params["security"]?.lowercase()) {
            "none" -> Security.NONE
            else   -> Security.TLS
        }
        return VpnProfile(
            name        = Uri.decode(uri.fragment ?: "AnyTLS"),
            protocol    = Protocol.ANYTLS,
            address     = uri.host ?: "",
            port        = uri.port.takeIf { it > 0 } ?: 443,
            uuid        = uri.userInfo ?: "",
            transport   = Transport.TCP,
            security    = security,
            sni         = params["sni"] ?: "",
            fingerprint = params["fp"]?.ifBlank { "chrome" } ?: "chrome",
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1" || params["allowInsecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
        )
    }

    private fun decodeXhttp(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        return VpnProfile(
            name      = Uri.decode(uri.fragment ?: "XHTTP"),
            protocol  = Protocol.VLESS,
            address   = uri.host ?: "",
            port      = uri.port.takeIf { it > 0 } ?: 443,
            uuid      = uri.userInfo ?: "",
            transport = Transport.XHTTP,
            path      = params["path"] ?: "/",
            host      = params["host"] ?: "",
            flow      = params["flow"] ?: "",
            security  = when {
                params["security"].equals("tls", true) || params["tls"].equals("tls", true) -> Security.TLS
                params["security"].equals("reality", true) -> Security.REALITY
                params["security"].equals("xtls", true) -> Security.XTLS
                else -> Security.NONE
            },
            sni       = params["sni"] ?: "",
            fingerprint = params["fp"] ?: "chrome",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            spiderX = params["spx"] ?: "",
            vlessEncryption = params["encryption"]?.ifBlank { "none" } ?: "none",
            xhttpMode = params["mode"] ?: "auto",
            xhttpExtra = params["extra"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" || params["allowInsecure"].equals("true", true),
            pinnedPeerCertSha256 = params["pcs"] ?: params["pinnedPeerCertSha256"] ?: "",
        )
    }

    private fun decodeShadowTls(raw: String): VpnProfile {
        val uri    = Uri.parse(raw)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        return VpnProfile(
            name              = Uri.decode(uri.fragment ?: "ShadowTLS"),
            protocol          = Protocol.SHADOWTLS,
            address           = uri.host ?: "",
            port              = uri.port.takeIf { it > 0 } ?: 443,
            shadowTlsPassword = uri.userInfo ?: "",
            shadowTlsVersion  = params["version"]?.toIntOrNull() ?: 3,
            sni               = params["sni"] ?: "",
            fingerprint       = params["fp"] ?: "chrome",
            transport         = Transport.TCP,
            security          = Security.TLS,
        )
    }

    private fun encodeVmess(p: VpnProfile): String {
        val net = when (p.transport) {
            Transport.WS          -> "ws"
            Transport.GRPC        -> "grpc"
            Transport.H2          -> "h2"
            Transport.QUIC        -> "quic"
            Transport.XHTTP       -> "xhttp"
            Transport.MKCP        -> "kcp"
            Transport.HTTPUPGRADE -> "httpupgrade"
            else                  -> "tcp"
        }
        val tls = when (p.security) {
            Security.TLS    -> "tls"
            Security.XTLS   -> "xtls"
            Security.REALITY-> "reality"
            else            -> ""
        }
        val json = JSONObject().apply {
            put("v","2"); put("ps",p.name); put("add",p.address)
            put("port",p.port); put("id",p.uuid); put("aid",0)
            put("scy", p.vmessSecurity.ifBlank { "auto" })
            if (p.vmessExperiments.isNotBlank()) put("experiments", p.vmessExperiments)
            put("net",net); put("path",p.path); put("host",p.host)
            put("tls",tls); put("sni",p.sni)
            if (p.allowInsecure) put("allowInsecure", "1")
            if (p.pinnedPeerCertSha256.isNotBlank()) put("pcs", p.pinnedPeerCertSha256)
        }.toString()
        return "vmess://${Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP)}"
    }

    private fun encodeVless(p: VpnProfile): String {
        val b = Uri.Builder().scheme("vless")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.uuid))
            .appendQueryParameter("type", p.transport.name.lowercase())
            .appendQueryParameter("security", p.security.name.lowercase())
            .appendQueryParameter("sni", p.sni)
            .appendQueryParameter("fp", p.fingerprint)

        if (p.transport == Transport.GRPC) {
            if (p.path.isNotBlank() && p.path != "/") b.appendQueryParameter("serviceName", p.path)
        } else {
            b.appendQueryParameter("path", p.path)
            b.appendQueryParameter("host", p.host)
        }

        if (p.flow.isNotBlank()) b.appendQueryParameter("flow", p.flow)

        if (p.vlessEncryption.isNotBlank() && p.vlessEncryption != "none") {
            b.appendQueryParameter("encryption", p.vlessEncryption)
        }
        if (p.security == Security.REALITY) {
            b.appendQueryParameter("pbk", p.publicKey)
                .appendQueryParameter("sid", p.shortId)
            if (p.spiderX.isNotBlank()) b.appendQueryParameter("spx", p.spiderX)
        }
        if (p.allowInsecure) b.appendQueryParameter("allowInsecure", "1")
        if (p.pinnedPeerCertSha256.isNotBlank()) b.appendQueryParameter("pcs", p.pinnedPeerCertSha256)
        if (p.echConfig.isNotBlank()) b.appendQueryParameter("ech", p.echConfig)
        b.fragment(p.name)
        return b.build().toString()
    }

    private fun encodeShadowsocks(p: VpnProfile): String {
        val userInfo = Base64.encodeToString(
            "${p.ssMethod}:${p.ssPassword}".toByteArray(),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        val host = if (":" in p.address && !p.address.startsWith("[")) "[${p.address}]" else p.address
        val sb = StringBuilder("ss://$userInfo@$host:${p.port}")
        val query = buildList {
            if (p.ssUot) {
                add("uot=1")
                add("uot-version=${p.ssUotVersion.coerceIn(1, 2)}")
            }
        }.joinToString("&")
        if (query.isNotEmpty()) sb.append("?").append(query)
        sb.append("#").append(Uri.encode(p.name))
        return sb.toString()
    }

    private fun encodeTrojan(p: VpnProfile): String {
        val b = Uri.Builder().scheme("trojan")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.uuid))
            .appendQueryParameter("type", p.transport.name.lowercase())
            .appendQueryParameter("security", p.security.name.lowercase())
            .appendQueryParameter("sni", p.sni)
        if (p.transport == Transport.GRPC) {
            if (p.path.isNotBlank() && p.path != "/") b.appendQueryParameter("serviceName", p.path)
        } else {
            if (p.path.isNotBlank() && p.path != "/") b.appendQueryParameter("path", p.path)
            if (p.host.isNotBlank()) b.appendQueryParameter("host", p.host)
        }
        if (p.flow.isNotBlank()) b.appendQueryParameter("flow", p.flow)
        if (p.allowInsecure) b.appendQueryParameter("allowInsecure", "1")
        if (p.pinnedPeerCertSha256.isNotBlank()) b.appendQueryParameter("pcs", p.pinnedPeerCertSha256)
        return b.fragment(p.name).build().toString()
    }

    private fun encodeHysteria2(p: VpnProfile): String {
        val b = Uri.Builder().scheme("hysteria2")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.hystPassword))
            .appendQueryParameter("sni", p.sni)
        if (p.hystObfs.isNotEmpty()) {
            b.appendQueryParameter("obfs", p.hystObfs)
                .appendQueryParameter("obfs-password", p.hystObfsPassword)
        }
        if (p.allowInsecure) b.appendQueryParameter("insecure", "1")
        if (p.pinnedPeerCertSha256.isNotBlank()) b.appendQueryParameter("pcs", p.pinnedPeerCertSha256)
        return b.fragment(p.name).build().toString()
    }

    private fun encodeWireguard(p: VpnProfile): String {
        val endpoint = p.wgEndpoint.ifBlank { "${stripCidr(p.address)}:${p.port}" }
        val authority = "${Uri.encode(p.wgPrivateKey)}@$endpoint"
        val b = Uri.Builder().scheme("wireguard")
            .encodedAuthority(authority)
            .appendQueryParameter("address", p.address)
            .appendQueryParameter("publickey", p.wgPeerPublicKey)
        if (p.wgPreSharedKey.isNotBlank()) b.appendQueryParameter("presharedkey", p.wgPreSharedKey)
        b.appendQueryParameter("endpoint", endpoint)
            .appendQueryParameter("dns", p.wgDns)
            .appendQueryParameter("mtu", p.wgMtu.toString())
        if (p.wgReserved.isNotBlank()) b.appendQueryParameter("reserved", p.wgReserved)
        return b.fragment(p.name).build().toString()
    }

    private fun encodeSocks5(p: VpnProfile): String =
        Uri.Builder().scheme("socks5")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.uuid, keepColon = true))
            .fragment(p.name)
            .build()
            .toString()

    private fun encodeHttp(p: VpnProfile): String {
        return Uri.Builder().scheme("httpproxy")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.uuid, keepColon = true))
            .fragment(p.name)
            .build()
            .toString()
    }

    private fun encodeTuic(p: VpnProfile): String {
        val b = Uri.Builder().scheme("tuic")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, "${p.uuid}:${p.ssPassword}", keepColon = true))
            .appendQueryParameter("sni", p.sni)
        if (p.allowInsecure) b.appendQueryParameter("insecure", "1")
        if (p.pinnedPeerCertSha256.isNotBlank()) b.appendQueryParameter("pcs", p.pinnedPeerCertSha256)
        return b.fragment(p.name).build().toString()
    }

    private fun encodeAnyTls(p: VpnProfile): String {
        val b = Uri.Builder().scheme("anytls")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.uuid))
            .appendQueryParameter("security", p.security.name.lowercase())
            .appendQueryParameter("sni", p.sni)
            .appendQueryParameter("fp", p.fingerprint)
        if (p.allowInsecure) b.appendQueryParameter("allowInsecure", "1")
        if (p.pinnedPeerCertSha256.isNotBlank()) b.appendQueryParameter("pcs", p.pinnedPeerCertSha256)
        return b.fragment(p.name).build().toString()
    }

    private fun encodeShadowTls(p: VpnProfile): String {
        val b = Uri.Builder().scheme("shadowtls")
            .encodedAuthority(buildEncodedAuthority(p.address, p.port, p.shadowTlsPassword))
            .appendQueryParameter("version", p.shadowTlsVersion.toString())
            .appendQueryParameter("sni", p.sni)
            .appendQueryParameter("fp", p.fingerprint)
        return b.fragment(p.name).build().toString()
    }

    private fun buildEncodedAuthority(
        address: String,
        port: Int,
        userInfo: String = "",
        keepColon: Boolean = false,
    ): String {
        val host = if (":" in address && !address.startsWith("[")) "[$address]" else address
        val encodedUserInfo = userInfo.takeIf { it.isNotBlank() }?.let {
            val enc = if (keepColon) Uri.encode(it, ":") else Uri.encode(it)
            "$enc@"
        }.orEmpty()
        return "$encodedUserInfo$host:$port"
    }

    private fun stripCidr(address: String): String = address.substringBefore("/")
}

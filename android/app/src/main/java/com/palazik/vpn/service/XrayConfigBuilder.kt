package com.palazik.vpn.service

import com.palazik.vpn.data.model.*
import org.json.JSONArray
import org.json.JSONObject

object XrayConfigBuilder {

    fun build(profile: VpnProfile, settings: AppSettings = AppSettings()): String =
        JSONObject().apply {
            put("log",       buildLog())
            put("dns",       buildDns(settings))
            if (settings.enableFakeDns) {
                put("fakedns", JSONArray().apply {
                    put(JSONObject().apply {
                        put("ipPool",   "198.18.0.0/15")
                        put("poolSize", 65535)
                    })
                })
            }
            put("inbounds",  buildInbounds(settings))
            put("outbounds", buildOutbounds(profile, settings))
            put("routing",   buildRouting(settings))
            put("stats",     JSONObject())
            put("policy",    buildPolicy())
        }.toString(2)

    private fun buildLog() = JSONObject().apply {
        put("loglevel", "debug") 
    }

    private fun buildInbounds(settings: AppSettings) = JSONArray().apply {
        fun sniffing() = JSONObject().apply {
            put("enabled", true)
            put("destOverride", JSONArray().apply {
                if (settings.enableFakeDns) put("fakedns")
                put("http"); put("tls")
            })
        }
        put(JSONObject().apply {
            put("tag", "tun")
            put("protocol", "tun")
            put("settings", JSONObject().apply {
                put("name", "xray0")
                put("mtu", 1500)
                put("userLevel", 8)
            })
            put("sniffing", sniffing())
        })
        put(JSONObject().apply {
            put("tag", "socks")
            put("port", 10808)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("auth", "noauth")
                put("udp", true)
                put("userLevel", 8)
            })
            put("sniffing", sniffing())
        })
        put(JSONObject().apply {
            put("tag", "http")
            put("port", 10809)
            put("listen", "127.0.0.1")
            put("protocol", "http")
            put("settings", JSONObject().apply { put("userLevel", 8) })
        })
    }

    private fun buildOutbounds(profile: VpnProfile, settings: AppSettings) = JSONArray().apply {
        put(buildProxyOutbound(profile, settings))
        if (profile.fragmentEnabled) {
            put(JSONObject().apply {
                put("tag", "fragment")
                put("protocol", "freedom")
                put("settings", JSONObject().apply {
                    put("domainStrategy", "AsIs")
                    put("fragment", JSONObject().apply {
                        put("packets",  settings.fragmentPackets.ifBlank { "tlshello" })
                        put("length",   settings.fragmentLength.ifBlank { "100-200" })
                        put("interval", settings.fragmentInterval.ifBlank { "10-20" })
                    })
                })
                put("streamSettings", JSONObject().apply {
                    put("sockopt", JSONObject().apply { put("tcpNoDelay", true) })
                })
            })
        }
        put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", if (settings.enableIpv6) "UseIP" else "UseIPv4")
            })
        })
        put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
            put("settings", JSONObject().apply {
                put("response", JSONObject().apply { put("type", "http") })
            })
        })
        put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
        })
    }

    private fun buildProxyOutbound(profile: VpnProfile, settings: AppSettings) = JSONObject().apply {
        put("tag", "proxy")

        when (profile.protocol) {
            Protocol.VLESS       -> buildVless(this, profile)
            Protocol.VMESS       -> buildVmess(this, profile)
            Protocol.SHADOWSOCKS -> buildShadowsocks(this, profile)
            Protocol.TROJAN      -> buildTrojan(this, profile)
            Protocol.HYSTERIA2   -> buildHysteria2(this, profile)
            Protocol.WIREGUARD   -> buildWireguard(this, profile)
            Protocol.SOCKS5      -> buildSocksOut(this, profile)
            Protocol.HTTP        -> buildHttpOut(this, profile)
            Protocol.TUIC        -> buildTuic(this, profile)
            Protocol.ANYTLS      -> buildAnyTls(this, profile)
            Protocol.SHADOWTLS   -> buildShadowTls(this, profile)
            Protocol.MASQUE      -> buildMasque(this, profile)
        }

        val needsStream = profile.protocol !in listOf(
            Protocol.WIREGUARD, Protocol.SHADOWSOCKS, Protocol.HTTP, Protocol.SHADOWTLS, Protocol.MASQUE
        )
        if (needsStream) {
            val stream = buildStreamSettings(profile)
            val sockopt = JSONObject().apply { 
                put("domainStrategy", "AsIs") 
            }
            if (profile.fragmentEnabled && profile.transport != Transport.QUIC) {
                sockopt.put("dialerProxy", "fragment")
            }
            stream.put("sockopt", sockopt)
            put("streamSettings", stream)
        }

        val useMux = profile.muxEnabled && profile.protocol !in listOf(
            Protocol.SHADOWSOCKS, Protocol.TROJAN, Protocol.ANYTLS,
            Protocol.HYSTERIA2, Protocol.WIREGUARD, Protocol.TUIC, Protocol.SOCKS5, Protocol.HTTP, Protocol.SHADOWTLS, Protocol.MASQUE
        ) && profile.transport !in listOf(Transport.XHTTP, Transport.QUIC)
          && profile.security !in listOf(Security.REALITY, Security.XTLS)
        put("mux", JSONObject().apply {
            put("enabled", useMux)
            if (useMux) put("concurrency", 8)
        })
    }

    // ⚠️ تابع MASQUE (اصلاح نهایی و ۱۰۰٪ درست)
    private fun buildMasque(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "masque")
        
        val dnsArray = JSONArray().apply {
            p.wgDns.split(",", " ").map { it.trim() }.filter { it.isNotEmpty() }.forEach { put(it) }
        }

        obj.put("settings", JSONObject().apply {
            put("address", p.address)
            put("port", p.port)
            put("remoteDNS", dnsArray)
        })

        val rawIps = p.masqueTunnelIp.ifBlank { "172.16.0.2/32" }
        val ipArray = JSONArray()
        
        // جدا کردن دقیق آدرس‌ها بر اساس کاما (,) و حذف فاصله‌های اضافی
        rawIps.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { ip ->
            if (ip.contains("/")) {
                // اگر از قبل /32 یا /128 داشت، بدون تغییر اضافه میشه
                ipArray.put(ip) 
            } else if (ip.contains(":")) {
                // اگر IPv6 بود و پسوند نداشت
                ipArray.put("$ip/128") 
            } else {
                // اگر IPv4 بود و پسوند نداشت
                ipArray.put("$ip/32") 
            }
        }

        val alpn = if (p.transport == Transport.QUIC) "h3" else "h2"

        obj.put("streamSettings", JSONObject().apply {
            put("method", "masque")
            put("masqueSettings", JSONObject().apply {
                put("warp", JSONObject().apply {
                    put("privateKey", p.wgPrivateKey)
                    put("publicKey", p.wgPeerPublicKey)
                    put("address", ipArray) // آرایه تمیز و بدون خطا
                })
            })
            put("security", "tls")
            put("tlsSettings", JSONObject().apply {
                put("serverName", p.sni.ifEmpty { "www.cloudflare.com" })
                put("alpn", JSONArray().apply { put(alpn) })
            })
        })
    }

    private fun buildVless(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "vless")
        obj.put("settings", JSONObject().apply {
            put("vnext", JSONArray().apply {
                put(JSONObject().apply {
                    put("address", p.address)
                    put("port", p.port)
                    put("users", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", p.uuid)
                            put("encryption", p.vlessEncryption.ifBlank { "none" })
                            if (p.flow.isNotEmpty()) put("flow", p.flow)
                        })
                    })
                })
            })
        })
    }

    private fun buildVmess(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "vmess")
        obj.put("settings", JSONObject().apply {
            put("vnext", JSONArray().apply {
                put(JSONObject().apply {
                    put("address", p.address)
                    put("port", p.port)
                    put("users", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", p.uuid)
                            put("alterId", 0)
                            put("security", p.vmessSecurity.ifBlank { "auto" })
                            if (p.vmessExperiments.isNotBlank()) {
                                put("experiments", p.vmessExperiments)
                            }
                        })
                    })
                })
            })
        })
    }

    private fun buildShadowsocks(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "shadowsocks")
        obj.put("settings", JSONObject().apply {
            put("servers", JSONArray().apply {
                put(JSONObject().apply {
                    put("address",  p.address)
                    put("port",     p.port)
                    put("method",   p.ssMethod)
                    put("password", p.ssPassword)
                    if (p.ssUot) {
                        put("uot", true)
                        put("uotVersion", p.ssUotVersion.coerceIn(1, 2))
                    }
                })
            })
        })
    }

    private fun buildTrojan(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "trojan")
        obj.put("settings", JSONObject().apply {
            put("servers", JSONArray().apply {
                put(JSONObject().apply {
                    put("address",  p.address)
                    put("port",     p.port)
                    put("password", p.uuid)
                })
            })
        })
    }

    private fun buildHysteria2(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "hysteria")
        obj.put("settings", JSONObject().apply {
            put("version", 2) 
            put("address", p.address)
            put("port", p.port)
        })
    }

    private fun buildWireguard(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "wireguard")
        obj.put("settings", JSONObject().apply {
            put("secretKey", p.wgPrivateKey)
            put("address", JSONArray().apply { put(p.address.ifEmpty { "10.0.0.2/32" }) })
            put("peers", JSONArray().apply {
                put(JSONObject().apply {
                    put("publicKey",  p.wgPeerPublicKey)
                    put("allowedIPs", JSONArray().apply { put("0.0.0.0/0"); put("::/0") })
                    put("endpoint",   p.wgEndpoint.ifEmpty { "${p.address.substringBefore("/")}:${p.port}" })
                    if (p.wgPreSharedKey.isNotEmpty()) put("preSharedKey", p.wgPreSharedKey)
                    parseReserved(p.wgReserved)?.let { bytes ->
                        put("reserved", JSONArray().apply { bytes.forEach { put(it) } })
                    }
                })
            })
            put("mtu", p.wgMtu)
            put("domainStrategy", "ForceIPv4")
        })
    }

    private fun parseReserved(raw: String): List<Int>? {
        if (raw.isBlank()) return null
        val parts = raw.split(",", " ").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 3) return null
        val ints = parts.mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
        return ints.takeIf { it.size == 3 }
    }

    private fun buildSocksOut(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "socks")
        obj.put("settings", JSONObject().apply {
            put("servers", JSONArray().apply {
                put(JSONObject().apply {
                    put("address", p.address)
                    put("port",    p.port)
                    if (p.uuid.isNotEmpty() && p.uuid.contains(":")) {
                        put("users", JSONArray().apply {
                            put(JSONObject().apply {
                                put("user", p.uuid.substringBefore(":"))
                                put("pass", p.uuid.substringAfter(":"))
                            })
                        })
                    }
                })
            })
        })
    }

    private fun buildHttpOut(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "http")
        obj.put("settings", JSONObject().apply {
            put("servers", JSONArray().apply {
                put(JSONObject().apply {
                    put("address", p.address)
                    put("port", p.port)
                    if (p.uuid.isNotEmpty() && p.uuid.contains(":")) {
                        put("users", JSONArray().apply {
                            put(JSONObject().apply {
                                put("user", p.uuid.substringBefore(":"))
                                put("pass", p.uuid.substringAfter(":"))
                            })
                        })
                    }
                })
            })
        })
    }

    private fun buildTuic(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "tuic")
        obj.put("settings", JSONObject().apply {
            put("server",            p.address)
            put("port",              p.port)
            put("uuid",              p.uuid)
            put("password",          p.ssPassword)
            put("congestionControl", "bbr")
            put("udpRelayMode",      "native")
            put("zeroRttHandshake",  false)
        })
    }

    private fun buildAnyTls(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "anytls")
        obj.put("settings", JSONObject().apply {
            put("address",  p.address)
            put("port",     p.port)
            put("password", p.uuid)
        })
    }

    private fun buildShadowTls(obj: JSONObject, p: VpnProfile) {
        obj.put("protocol", "shadowtls")
        obj.put("settings", JSONObject().apply {
            put("version", p.shadowTlsVersion)
            put("password", p.shadowTlsPassword)
            put("address", p.address)
            put("port", p.port)
        })
    }

    private fun buildStreamSettings(p: VpnProfile) = JSONObject().apply {
        if (p.protocol == Protocol.HYSTERIA2) {
            put("network", "hysteria")
            put("security", "tls")
            put("tlsSettings", JSONObject().apply {
                put("serverName", p.sni.ifEmpty { p.address })
                if (p.pinnedPeerCertSha256.isNotBlank()) {
                    put("pinnedPeerCertSha256", p.pinnedPeerCertSha256.trim())
                }
                if (p.fingerprint.isNotEmpty()) put("fingerprint", p.fingerprint)
                put("alpn", JSONArray().apply { put("h3") })
            })
            put("hysteriaSettings", JSONObject().apply {
                put("version", 2)
                put("auth", p.hystPassword)
            })
            if (p.hystObfs.isNotEmpty() && p.hystObfsPassword.isNotEmpty()) {
                put("finalmask", JSONObject().apply {
                    put("quicParams", JSONObject())
                    put("udp", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", p.hystObfs)
                            put("settings", JSONObject().apply {
                                put("password", p.hystObfsPassword)
                            })
                        })
                    })
                })
            }
            return@apply
        }

        val network = when (p.transport) {
            Transport.TCP        -> "tcp"
            Transport.WS         -> "ws"
            Transport.GRPC       -> "grpc"
            Transport.XHTTP      -> "xhttp"
            Transport.H2         -> "http"
            Transport.QUIC       -> "quic"
            Transport.MKCP       -> "mkcp"
            Transport.HTTPUPGRADE -> "httpupgrade"
        }
        put("network", network)

        when (p.transport) {
            Transport.XHTTP -> put("xhttpSettings", JSONObject().apply {
                put("path", p.path.ifEmpty { "/" })
                if (p.host.isNotEmpty()) put("host", p.host)
                put("mode", p.xhttpMode.ifEmpty { "auto" })
                if (p.xhttpExtra.isNotBlank()) {
                    runCatching { put("extra", JSONObject(p.xhttpExtra)) }
                }
            })
            Transport.WS -> put("wsSettings", JSONObject().apply {
                put("path", p.path.ifEmpty { "/" })
                if (p.host.isNotEmpty()) put("headers", JSONObject().apply { put("Host", p.host) })
            })
            Transport.GRPC -> put("grpcSettings", JSONObject().apply {
                put("serviceName", p.path.ifEmpty { "" })
                put("multiMode", false)
            })
            Transport.H2 -> put("httpSettings", JSONObject().apply {
                put("path", p.path.ifEmpty { "/" })
                if (p.host.isNotEmpty()) put("host", JSONArray().apply { put(p.host) })
            })
            Transport.MKCP -> put("kcpSettings", JSONObject().apply {
                put("mtu", 1350)
                put("tti", 50)
                put("uplinkCapacity", 5)
                put("downlinkCapacity", 20)
            })
            Transport.HTTPUPGRADE -> put("httpupgradeSettings", JSONObject().apply {
                put("path", p.path.ifEmpty { "/" })
                if (p.host.isNotEmpty()) put("host", p.host)
            })
            Transport.TCP -> Unit
            else -> {}
        }

        when (p.security) {
            Security.TLS -> {
                put("security", "tls")
                put("tlsSettings", JSONObject().apply {
                    put("serverName", p.sni.ifEmpty { p.address })
                    if (p.pinnedPeerCertSha256.isNotBlank()) {
                        put("pinnedPeerCertSha256", p.pinnedPeerCertSha256.trim())
                    }
                    if (p.fingerprint.isNotEmpty()) put("fingerprint", p.fingerprint)
                    
                    if (p.echConfig.isNotBlank()) {
                        put("echConfig", p.echConfig.trim())
                    }
                    
                    if (p.transport in listOf(Transport.GRPC, Transport.XHTTP, Transport.H2)) {
                        put("alpn", JSONArray().apply { put("h2") })
                    }
                })
            }
            Security.REALITY -> {
                put("security", "reality")
                put("realitySettings", JSONObject().apply {
                    put("serverName",  p.sni.ifEmpty { p.address })
                    put("fingerprint", p.fingerprint.ifEmpty { "chrome" })
                    put("shortId",     p.shortId)
                    put("publicKey",   p.publicKey)
                    put("spiderX",     p.spiderX)
                })
            }
            Security.XTLS -> {
                put("security", "tls")
                put("tlsSettings", JSONObject().apply {
                    put("serverName", p.sni.ifEmpty { p.address })
                    if (p.pinnedPeerCertSha256.isNotBlank()) {
                        put("pinnedPeerCertSha256", p.pinnedPeerCertSha256.trim())
                    }
                    if (p.fingerprint.isNotEmpty()) put("fingerprint", p.fingerprint)
                    
                    if (p.echConfig.isNotBlank()) {
                        put("echConfig", p.echConfig.trim())
                    }
                })
            }
            Security.NONE -> put("security", "none")
        }
    }

    private fun buildDns(settings: AppSettings) = JSONObject().apply {
        put("tag", "dns-in")
        put("queryStrategy", "UseIPv4")
        put("hosts", JSONObject().apply {
            put("dns.google",          JSONArray().apply { put("8.8.8.8"); put("8.8.4.4") })
            put("one.one.one.one",     JSONArray().apply { put("1.1.1.1"); put("1.0.0.1") })
            put("cloudflare-dns.com",  JSONArray().apply { put("1.1.1.1"); put("1.0.0.1") })
            put("dns.cloudflare.com",  JSONArray().apply { put("1.1.1.1"); put("1.0.0.1") })
            put("dns.alidns.com",      JSONArray().apply { put("223.5.5.5"); put("223.6.6.6") })
            put("clients4.google.com", "clients.google.com")
        })
        put("servers", JSONArray().apply {
            if (settings.enableFakeDns) put("fakedns")
            put(JSONObject().apply {
                put("address", settings.remoteDns)
                put("domains", JSONArray().apply { put("geosite:geolocation-!cn") })
            })
            put(settings.directDns)
            put("localhost")
        })
    }

    private fun buildPolicy() = JSONObject().apply {
        put("levels", JSONObject().apply {
            put("8", JSONObject().apply {
                put("handshake",    4)
                put("connIdle",     300)
                put("uplinkOnly",   1)
                put("downlinkOnly", 1)
            })
        })
        put("system", JSONObject().apply {
            put("statsOutboundUplink",   true)
            put("statsOutboundDownlink", true)
        })
    }

    private fun buildRouting(settings: AppSettings) = JSONObject().apply {
        put("domainStrategy", settings.domainStrategy.name)
        put("domainMatcher",  "hybrid")
        val applyDirectRules = settings.routingMode == RoutingMode.RULE_BASED
        val applyChina       = settings.routingMode == RoutingMode.RULE_BASED && settings.bypassChina
        put("rules", JSONArray().apply {

            put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put("tun") })
                put("outboundTag", "dns-out")
                put("port", "53")
            })

            if (settings.customBlockedDomains.isNotEmpty()) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "block")
                    put("domain", JSONArray().apply { settings.customBlockedDomains.forEach { put(it) } })
                })
            }

            if (settings.blockAds) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "block")
                    put("domain", JSONArray().apply { put("geosite:category-ads-all") })
                })
            }

            if (applyDirectRules && settings.customDirectDomains.isNotEmpty()) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "direct")
                    put("domain", JSONArray().apply { settings.customDirectDomains.forEach { put(it) } })
                })
            }

            if (applyChina) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "direct")
                    put("domain", JSONArray().apply { put("geosite:cn") })
                })
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "direct")
                    put("ip", JSONArray().apply { put("geoip:cn") })
                })
            }

            if (settings.routingMode != RoutingMode.GLOBAL) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "direct")
                    put("ip", JSONArray().apply {
                        put("geoip:private")
                        put("127.0.0.0/8")
                        put("10.0.0.0/8")
                        put("172.16.0.0/12")
                        put("192.168.0.0/16")
                        put("169.254.0.0/16")
                        put("224.0.0.0/4")
                    })
                })
            }

            put(JSONObject().apply {
                put("type", "field")
                put("outboundTag", "proxy")
                put("network", "tcp,udp")
            })
        })
    }
}

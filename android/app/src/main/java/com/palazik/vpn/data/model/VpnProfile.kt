package com.palazik.vpn.data.model

import java.util.UUID

enum class Protocol {
    VMESS, VLESS, SHADOWSOCKS, TROJAN,
    HYSTERIA2, WIREGUARD, SOCKS5, HTTP,
    TUIC, ANYTLS, SHADOWTLS, MASQUE // ⚠️ MASQUE اضافه شد
}

enum class Transport { 
    TCP, WS, GRPC, XHTTP, H2, QUIC, 
    MKCP, HTTPUPGRADE 
}

enum class Security  { NONE, TLS, REALITY, XTLS }

data class VpnProfile(
    val id: String        = UUID.randomUUID().toString(),
    val name: String      = "Unnamed",
    val protocol: Protocol= Protocol.VMESS,

    // ── common ───────────────────────────────────────────────────────────────
    val address: String   = "",
    val port: Int         = 443,
    val uuid: String      = "",       

    // ── transport ────────────────────────────────────────────────────────────
    val transport: Transport = Transport.TCP,
    val path: String      = "/",
    val host: String      = "",
    val flow: String      = "", 
    
    // ── Advanced Transport (XHTTP) ───────────────────────────────────────────
    val xhttpMode: String = "auto",
    val xhttpExtra: String = "",

    // ── security ─────────────────────────────────────────────────────────────
    val security: Security   = Security.TLS,
    val sni: String       = "",
    val fingerprint: String = "chrome",
    val publicKey: String = "",       
    val shortId: String   = "",       
    val spiderX: String   = "", 
    val allowInsecure: Boolean = false, 
    val pinnedPeerCertSha256: String = "", 
    
    val echConfig: String = "",

    // ── VLESS ────────────────────────────────────────────────────────────────
    val vlessEncryption: String = "none",

    // ── VMess ────────────────────────────────────────────────────────────────
    val vmessSecurity: String = "auto",
    val vmessExperiments: String = "",

    // ── Shadowsocks ──────────────────────────────────────────────────────────
    val ssMethod: String  = "chacha20-ietf-poly1305",
    val ssPassword: String= "",
    val ssUot: Boolean = false,
    val ssUotVersion: Int = 2,

    // ── ShadowTLS ────────────────────────────────────────────────────────────
    val shadowTlsPassword: String = "",
    val shadowTlsVersion: Int = 3,

    // ── WireGuard ────────────────────────────────────────────────────────────
    val wgPrivateKey: String = "",
    val wgPeerPublicKey: String = "",
    val wgPreSharedKey: String = "",
    val wgEndpoint: String = "",
    val wgDns: String = "1.1.1.1",
    val wgMtu: Int = 1280,
    val wgReserved: String = "",      

    // ── MASQUE ───────────────────────────────────────────────────────────────
    val masqueTunnelIp: String = "", // ⚠️ حالا کاملاً خالی و داینامیک است

    // ── Hysteria2 ────────────────────────────────────────────────────────────
    val hystPassword: String = "",
    val hystObfs: String = "",
    val hystObfsPassword: String = "",

    // ── per-profile overrides ─────────────────────────────────────────────────
    val muxEnabled: Boolean = false,       
    val fragmentEnabled: Boolean = false,  

    // ── metadata ─────────────────────────────────────────────────────────────
    val subscriptionId: String? = null,
    val latencyMs: Long   = -1L,
    val lastTested: Long  = 0L,         
    val isActive: Boolean = false,
    val addedAt: Long     = System.currentTimeMillis(),
)

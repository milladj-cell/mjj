package com.palazik.vpn.data.model

object ProfileValidator {
    private val shadowsocksMethods = setOf(
        "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305", "chacha20-ietf-poly1305",
        "xchacha20-ietf-poly1305", "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm",
        "2022-blake3-chacha20-poly1305",
    )

    fun validate(profile: VpnProfile): List<String> {
        val errors = mutableListOf<String>()

        if (profile.name.isBlank()) errors += "Profile name is required"
        if (profile.address.isBlank()) errors += "Server address is required"
        if (profile.port !in 1..65535) errors += "Port must be between 1 and 65535"

        when (profile.protocol) {
            Protocol.VMESS, Protocol.VLESS -> {
                if (profile.uuid.isBlank()) errors += "${profile.protocol.name} requires an ID or UUID"
                
                if (profile.security == Security.REALITY && profile.publicKey.isBlank()) {
                    errors += "Reality requires a public key"
                }
            }
            Protocol.TROJAN -> {
                if (profile.uuid.isBlank()) errors += "Trojan password is required"
            }
            Protocol.SHADOWSOCKS -> {
                if (profile.ssMethod.isBlank()) errors += "Shadowsocks cipher is required"
                if (profile.ssPassword.isBlank()) errors += "Shadowsocks password is required"
                if (profile.ssMethod.isNotBlank() && profile.ssMethod !in shadowsocksMethods) {
                    errors += "Unsupported Shadowsocks cipher: ${profile.ssMethod}"
                }
            }
            Protocol.HYSTERIA2 -> {
                if (profile.hystPassword.isBlank()) errors += "Hysteria2 password is required"
            }
            Protocol.WIREGUARD -> {
                if (profile.wgPrivateKey.isBlank()) errors += "WireGuard private key is required"
                if (profile.wgPeerPublicKey.isBlank()) errors += "WireGuard peer public key is required"
                if (profile.wgEndpoint.isBlank() && profile.address.isBlank()) {
                    errors += "WireGuard endpoint is required"
                }
            }
            Protocol.SOCKS5 -> Unit
            Protocol.TUIC -> {
                if (profile.uuid.isBlank()) errors += "TUIC requires a valid UUID"
                if (profile.ssPassword.isBlank()) errors += "TUIC password is required"
            }
            Protocol.HTTP -> Unit
            Protocol.ANYTLS -> {
                if (profile.uuid.isBlank()) errors += "AnyTLS password is required"
            }
            Protocol.SHADOWTLS -> {
                if (profile.shadowTlsPassword.isBlank()) errors += "ShadowTLS password is required"
            }
            // ⚠️ این بخش برای MASQUE اضافه شد
            Protocol.MASQUE -> {
                if (profile.wgPrivateKey.isBlank()) errors += "MASQUE Private Key is required"
                if (profile.wgPeerPublicKey.isBlank()) errors += "MASQUE Public Key is required"
            }
        }

        return errors
    }
}

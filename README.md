# MJ VPN

A clean, fast, open-source proxy client for Android, iOS and Linux. Built on Xray with a Jetpack Compose UI (Compose for Desktop on Linux), MJ VPN imports your servers, manages subscriptions, and runs a full-device tunnel — through Android's VpnService, iOS's Network Extension, or tun2socks on Linux. No accounts, no telemetry — your configs stay on your device.

Bring your own servers, or generate a free Cloudflare WARP profile in one tap.

## Highlights

- **Material 3 Expressive UI** — with an optional Miuix-animations toggle for springy, Xiaomi-style list overscroll and animated theme transitions. Features a Cyberpunk dark-first aesthetic with dynamic capsule UI for subscription groups.
- **One-tap WARP** — generate a free Cloudflare WARP/WireGuard profile so a brand-new user can connect with zero setup (Android 13+).
- **Broad protocol support** — VLESS, VMess, Trojan, Shadowsocks (including UoT & 2022), Hysteria2, TUIC, WireGuard, ShadowTLS, SOCKS5, HTTP, plus REALITY/XTLS and the WS/gRPC/H2/QUIC/XHTTP/mKCP/HTTPUpgrade transports.
- **Smart Ping & Latency** — 3 ping modes: `TCP` (fast, works without VPN), `HTTP` (via proxy), and `REAL` (accurate Xray core testing, works without VPN). Failed pings are clearly marked with a `! -1` badge.
- **Bulk Management** — Copy all visible native links in a group with one tap, or sweep and delete all failed `-1` profiles instantly.
- **Subscriptions** — auto-update on a schedule, custom User-Agent, and live data-usage / expiry parsed from the Subscription-Userinfo header.
- **Split tunneling** — route specific apps around the tunnel, or route only selected apps through it.
- **Smart routing** — presets (rule-based / global / bypass-LAN), selectable domain strategy, ad blocking, China bypass, custom direct/blocked domain lists, and FakeDNS.
- **Anti-DPI** — per-profile TLS fragmentation with configurable packet sizes.
- **Privacy** — kill switch (lockdown), IPv6 leak protection, and a per-profile mux toggle.

## Features

### Connection
- Full-device VPN via Xray, with a Quick Settings tile, a home-screen widget, and a notification Disconnect action
- Live connection state, duration, and traffic counters
- Auto-connect on boot (when VPN permission is already granted)
- Kill switch that blocks traffic until the tunnel is ready
- In-app update checker against GitHub releases

### Profiles
- Import from share links, clipboard, QR (camera or image), or a subscription URL
- Import preview with parsed protocol/server/transport/security and validation warnings
- Manual editor with masked secrets, per-profile allowInsecure, mux toggle, and TLS-fragment toggle
- Duplicate, export as native link / MJ VPN link / generated JSON, share as QR
- Search, sort (name or latency), and grouping per subscription
- TCP / HTTP GET / REAL latency tests, run concurrently for "ping all" and "choose best"

### Subscriptions
- Add, refresh, update all, and pick the fastest server by latency
- Background auto-update on a configurable interval (WorkManager)
- Data usage and expiry shown per subscription

### Settings
- **Appearance:** dark mode, color themes (Cyber, Ocean, Forest, Sunset, Rose, Violet, AMOLED, Dynamic), a Miuix-animations toggle, and app language (English / Russian)
- **Routing & privacy:** presets, domain strategy, FakeDNS, ad block, China bypass, IPv6, kill switch, TLS-fragment params, custom domains
- **DNS:** VPN / remote / direct servers
- **Geo files:** override the bundled geoip.dat / geosite.dat from a URL
- **Subscriptions:** auto-update interval and fetch User-Agent
- Split tunneling, backup/restore, startup, diagnostics log (copy or save to file), and app info

### First run
A short onboarding flow that points new users at importing a config and granting VPN permission.

## Supported import schemes

`vmess://` · `vless://` · `ss://` · `trojan://` · `hysteria2://` · `tuic://` · `anytls://` · `shadowtls://` · `wireguard://` · `socks5://` · `xhttp://` (VLESS + XHTTP transport) · `httpproxy://` · `mjvpn://`

These open directly from a browser or file manager via deep links. Plain `http(s)://` links are treated as subscription URLs, not single profiles.

## Tech stack

Kotlin · Jetpack Compose · Material 3 Expressive (+ optional Miuix animations) · Navigation Compose · Hilt · WorkManager · OkHttp · ZXing · Android VpnService + Quick Settings tile + home-screen widget · Xray via libv2ray.aar.

## Repository layout

The repo is a monorepo:

- `android/` Kotlin / Jetpack Compose app (Gradle project)
- `ios/` Swift / SwiftUI app + NEPacketTunnelProvider (XcodeGen project)
- `linux/` Kotlin / Compose for Desktop app (Gradle project)
- `docs/` website (GitHub Pages)

## Building — Android

Some large runtime files are intentionally not committed and are fetched at build time:
- `android/app/libs/libv2ray.aar`
- `android/app/src/main/assets/geoip.dat`
- `android/app/src/main/assets/geosite.dat`

### GitHub Actions (recommended)

The Android CI workflow builds debug and release APKs from `android/` and uploads them to the `Releases` section (run it from the Actions tab → Android CI → Run workflow). Per-ABI APKs are delivered to Telegram when `TELEGRAM_BOT_TOKEN` / `TELEGRAM_CHAT_ID` are set.

To publish a GitHub Release, use the Release workflow instead: it builds Android, iOS and Linux in one run (Telegram delivery skipped) and attaches all artifacts to a release with your tag.

The workflow downloads the runtime files, then builds ABI-split APKs (`arm64-v8a`, `armeabi-v7a`) plus a universal APK.

### Local build

```bash
cd android
gradle wrapper --gradle-version=9.4.1
chmod +x gradlew
mkdir -p app/libs app/src/main/assets
curl -fL -o app/libs/libv2ray.aar \
  https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.10.31/libv2ray.aar
curl -fL -o app/src/main/assets/geoip.dat \
  https://github.com/v2fly/geoip/releases/latest/download/geoip.dat
curl -fL -o app/src/main/assets/geosite.dat \
  https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geosite.dat
./gradlew assembleDebug

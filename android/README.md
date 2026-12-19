# vpn-gui for Android

Standalone Jetpack Compose + Material 3 WireGuard switchboard using the
official `com.wireguard.android:tunnel` library (`GoBackend` over Android's
`VpnService` — **no root required**).

## Features

- **Country-grouped locations:** servers are grouped by country with a
  country-tinted bottom sheet, `Connect fastest` action, and live RTT ping
- **Country-reactive atmosphere:** smooth animated background, glow, and accent
  transitions for `CH`, `RO`, `DE`, `NL`, `FR`, `SE`, `IS`, `GB`, `US`, `JP`,
  and `SG`
- **Orbital Power Orb & live telemetry:** before → after IPv4 diff with
  `Changed` badge, active DNS + preset label, tunnel IP, MTU, session timer,
  RX/TX counters, and WireGuard handshake age with stale detection
- **One-tap Reconnect:** changing DNS, IPv6 blocking, app exclusions, or the
  active profile's MTU/DNS shows a `Reconnect` button directly in the status
  banner (atomic reload via `GoBackend.setState`)
- **Privacy & leak protection:**
  - **Disable IPv6 (anti-leak)** on by default: strips IPv6 `Address` & `DNS`
    from `[Interface]` and ensures `::/0` is in `[Peer] AllowedIPs` so
    `GoBackend` drops `allowFamily(AF_INET6)` and blackholes IPv6 inside `tun0`
  - **DNS presets:** Config default, Cloudflare, Quad9, AdGuard DNS, Mullvad
    DNS, Google, plus validated custom IPv4/IPv6 (global or per profile)
  - **Built-in leak self-test:** probes IPv4 exit, IPv6 egress, active system
    DNS resolvers, Android Private DNS override warnings, and full-tunnel
    WebRTC/STUN routing
  - **Always-on VPN & Kill switch:** registers `GoBackend.setAlwaysOnCallback`
    to reconnect the last-used profile, displays live OS status, and links to
    Android VPN settings
  - **Per-app split tunneling:** searchable app picker using `<queries>`
    `MAIN`/`LAUNCHER` (zero `QUERY_ALL_PACKAGES`), warns when OS Lockdown
    overrides exclusions, and filters uninstalled packages before connect
- **Auto-fallback:** optional toggle to switch to the next location on connect
  error or stale handshake
- **Quick Settings tile:** toggle your last-used tunnel straight from the shade

## Privacy & Permissions

Only two manifest permissions are requested: `INTERNET` and
`ACCESS_NETWORK_STATE`. No storage permissions, no `QUERY_ALL_PACKAGES`, no
analytics, no bundled configs.

- Configs are imported through Android's document picker (SAF)
- Config blobs are encrypted in device-only `noBackupFilesDir` via Android
  Keystore (`AES/GCM/NoPadding`)
- `allowBackup="false"`, extraction rules exclude all domains, and
  `usesCleartextTraffic="false"`
- Public IPv4/country lookup uses HTTPS (`https://ipv4.geojs.io/v1/ip/geo.json`)
- Endpoint RTT probes parse `[Peer] Endpoint` strictly in memory and never log
  or persist endpoint addresses

## Build & Test

Requires JDK 17+ and Android SDK 36 (`minSdk 24`, `targetSdk 36`).

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To run the instrumented Compose UI tests against an already-installed debug app
without clearing app data:

```sh
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w \
  io.github.workbydivyanshu.vpngui.debug.test/androidx.test.runner.AndroidJUnitRunner
adb uninstall io.github.workbydivyanshu.vpngui.debug.test
```

## Notes

- **External DNS & MTU:** some free VPN providers block third-party DNS inside
  the tunnel or drop large packets on restrictive networks. Switch DNS back to
  `Config default` or set an MTU override (e.g. `1240`) under **Edit profile**
  if a tunnel connects without passing traffic.
- **Lockdown vs split tunneling:** when Android's *Block connections without
  VPN* is enabled, the OS overrides excluded apps.
- **License:** MIT — see [`../LICENSE`](../LICENSE).

# vpn-gui

Desktop and Android WireGuard switchboard apps sharing one quiet graphite +
country-reactive design and one-tunnel-at-a-time semantics. No VPN configs,
keys, or endpoints are ever shipped in this repository.

![License](https://img.shields.io/badge/license-MIT-green)

| Platform | Location | Backend |
|----------|----------|---------|
| Linux desktop | root (`src/`) | Rust + egui (`eframe`) over NetworkManager (`nmcli`) |
| Android | [`android/`](android/) | Kotlin + Jetpack Compose over `com.wireguard.android:tunnel` (`GoBackend`, no root) |

## Desktop app (Linux)

- Discovers every WireGuard connection NetworkManager knows about
- Orbital Power Orb hero: concentric radar rings, sweeping connect arc,
  country-reactive crimson/cobalt/amber palettes, one-tap connect/disconnect
- Locations grouped by country with accordion server rows, search filter,
  `Connect fastest`, and live endpoint Ping (ICMP with TCP fallback)
- Live telemetry while connected: before → after public IPv4 diff, tunnel IP,
  DNS, MTU, session timer, RX/TX counters, handshake age
- Built-in privacy leak check (IPv4 exit, IPv6 egress, tunnel DNS, default
  routes for WebRTC/STUN) from the Privacy tile
- One-click Connect / Switch / Disconnect (previous tunnel goes down first)
- Generic country labels for country-prefixed ids (e.g. `de7` → `Germany 7`)
- Escalates through `pkexec` only if a direct `nmcli` call is refused

```sh
git clone https://github.com/workbydivyanshu/vpn-gui
cd vpn-gui
./install.sh
```

`install.sh` builds the release binary and installs user-level (no sudo):
`~/.local/bin/vpn-gui`, desktop entry, and icon. Launch **VPN** from your
application menu or run `vpn-gui`.

### Adding WireGuard profiles on Linux

```sh
nmcli connection import type wireguard file ~/path/to/profile.conf
```

> **Warning:** `nmcli connection import` sets `autoconnect=yes` and may
> activate the tunnel immediately. Import while disconnected, then run
> `nmcli connection modify "<profile>" connection.autoconnect no`.
> Safer still: write the keyfile directly into
> `/etc/NetworkManager/system-connections/` (`autoconnect=false`, mode `600`,
> owned by root) and register it with `nmcli connection load <file>`.

## Android app

See [`android/README.md`](android/README.md) for full details and build steps.

- Country-reactive atmospheric UI (grouped countries + expandable server sheet +
  orbital Power Orb hero)
- Strict IPv6 anti-leak blocking by default (strips IPv6 address & DNS, keeps
  `::/0` blackholed inside `tun0`)
- Top DNS presets (Config default, Cloudflare, Quad9, AdGuard DNS, Mullvad DNS,
  Google, plus custom IPv4/IPv6) with one-tap **Reconnect** when settings change
- Built-in DNS, IPv6, Private DNS, and WebRTC/STUN leak self-test
- Live handshake age, stale-tunnel warning, endpoint RTT ping, and optional
  auto-fallback
- OS-level Always-on VPN / Kill switch integration + per-app split tunneling
  (zero `QUERY_ALL_PACKAGES` permission)
- Quick Settings tile to toggle the last-used tunnel from the shade

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Privacy & Security

- Zero `.conf` files, keys, endpoints, or personal identifiers in this repo
- Desktop never reads or prints WireGuard private keys
- Android stores imported configs encrypted in `noBackupFilesDir` using Android
  Keystore (`AES/GCM/NoPadding`), disables backups and cleartext traffic, and
  requests zero storage permissions

## License

MIT — see [LICENSE](LICENSE).

# vpn-gui

A small desktop GUI for switching between WireGuard profiles managed by
NetworkManager — the graphical companion to a simple `vpn` terminal command.
One window: connection status at the top, your profiles as cards, one click
to connect. Only one tunnel is up at a time; connecting a new profile first
brings the current one down, exactly like the CLI.

![License](https://img.shields.io/badge/license-MIT-green)

## Features

- Discovers every WireGuard connection NetworkManager knows about
- Big status header (Connected / Not connected) with a live status dot
- Readout strip while connected: tunnel IP, DNS server, public IP + country
- Connect / Switch / Disconnect per profile, with busy and error states
- Friendly labels when a profile id looks like a country code (e.g. `de7`
  shows as "Germany 7"); anything else is shown as-is
- No key material is read, printed, or stored by the app — it only talks to
  `nmcli`

## Requirements

- Linux with NetworkManager and `nmcli` for actual tunnel switching
- Rust toolchain (recent stable) to build from source

The app builds on macOS and Windows too, but tunnel control is wired up for
Linux/NetworkManager only — elsewhere it opens with a designed
"unavailable" panel explaining that.

## Build & install

```sh
git clone https://github.com/workbydivyanshu/vpn-gui
cd vpn-gui
./install.sh
```

`install.sh` builds the release binary and installs it user-level (no sudo):

- binary → `~/.local/bin/vpn-gui`
- desktop entry → `~/.local/share/applications/vpn-gui.desktop`
- icon → `~/.local/share/icons/hicolor/scalable/apps/vpn-gui.svg`

Then launch **VPN** from your app menu, or just run `vpn-gui`.

## Adding WireGuard profiles

The app manages whatever NetworkManager already has — it does not ship or
store any VPN configs. To add a provider `.conf`:

```sh
nmcli connection import type wireguard file ~/path/to/profile.conf
```

> **Warning:** `nmcli connection import` enables autoconnect and NetworkManager
> may activate the tunnel immediately. If you are currently on a working
> tunnel, import while disconnected, then pin it off if you don't want it
> auto-connecting:
>
> ```sh
> nmcli connection modify "<profile name>" connection.autoconnect no
> ```

Safer still, write the keyfile directly into
`/etc/NetworkManager/system-connections/` (`autoconnect=false`, mode `600`,
owned by root) and register it with `nmcli connection load <file>`, which
never activates anything.

Keep provider config files private — they contain your VPN private key.
This repo intentionally contains no configs, keys, or personal endpoints.

## Usage notes

- **Connect / Switch** — one click; previous tunnel goes down first.
- **Disconnect** — on the active profile's card.
- **Refresh** — re-reads NetworkManager (it also polls every ~2 seconds).
- The first connect may pop a system password dialog (polkit) when
  NetworkManager requires authorization for system connections. The app
  tries a direct `nmcli` call first and only escalates when refused.
- Public IP/country comes from `ip-api.com` over plain HTTP. If that lookup
  fails, the readout shows `—` and nothing else is affected.
- Test hook (for automation): `VPN_GUI_TEST_CONNECT=<id>` auto-connects a
  profile on launch; `VPN_GUI_TEST_DISCONNECT=1` auto-disconnects.

## Development

```sh
cargo test        # parser/label/alias unit tests
cargo build --release
```

Layout: `src/model.rs` (pure parsing/labels), `src/backend.rs` (nmcli +
network calls, the only module that spawns processes), `src/theme.rs`
(all design tokens), `src/main.rs` (window).

## Android app

A standalone Android companion app lives in [`android/`](android/) using
Jetpack Compose + Material 3 and the official `com.wireguard.android:tunnel`
backend (`GoBackend` over Android `VpnService`, no root required).

- Country-reactive atmospheric UI (smoothly shifts palette for CH, RO, DE,
  NL, FR, SE, IS, GB, US, JP, SG) with before → after IP diff, DNS, tunnel IP,
  MTU, live session timer, and RX/TX counters
- Top DNS presets (Config default, Cloudflare, Quad9, AdGuard DNS, Mullvad DNS,
  Google, plus validated custom IPv4/IPv6) globally or per profile
- Always-on VPN & Kill switch integration (`GoBackend.setAlwaysOnCallback` +
  live status + deep link to Android VPN settings)
- Per-app split tunneling (exclude apps from VPN using `<queries>`
  `MAIN`/`LAUNCHER`, zero `QUERY_ALL_PACKAGES` permission)
- Quick Settings tile to toggle the last-used tunnel from the shade
- Zero bundled configs and zero storage permissions — import provider `.conf`
  files via Android's document picker
- Configs stored encrypted in device-only storage with Android Keystore
  (`AES/GCM/NoPadding`), backups disabled, cleartext traffic disabled
- Public IP/country lookup over HTTPS (`get.geojs.io`)
- Optional per-profile label and MTU override (e.g. `1240` on restrictive
  networks)

Build and install from `android/` (requires JDK 17+ and Android SDK 36):

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## License

MIT — see [LICENSE](LICENSE).

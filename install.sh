#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

cargo build --release

install -D target/release/vpn-gui "$HOME/.local/bin/vpn-gui"
install -D assets/vpn-gui.desktop "$HOME/.local/share/applications/vpn-gui.desktop"
install -D assets/vpn-gui.svg "$HOME/.local/share/icons/hicolor/scalable/apps/vpn-gui.svg"

echo "Installed: ~/.local/bin/vpn-gui"
echo "Launch it from your app menu (VPN) or run: vpn-gui"

#!/bin/sh
# Installs Lattice Wallet for the current user only (no root, no rpm-ostree layering), which is
# what you want on immutable systems like Bazzite, Silverblue or SteamOS.
#   ./install.sh            install or update
#   ./install.sh --remove   uninstall (your vault in ~/.local/share/lattice-wallet is kept)
set -eu
here=$(cd "$(dirname "$0")" && pwd)
opt="$HOME/.local/opt/lattice-wallet"
bin="$HOME/.local/bin"
apps="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
icons="${XDG_DATA_HOME:-$HOME/.local/share}/icons/hicolor/512x512/apps"

if [ "${1:-}" = "--remove" ]; then
  rm -rf "$opt" "$bin/lattice-wallet" "$apps/lattice-wallet.desktop" "$icons/lattice-wallet.png"
  echo "Lattice Wallet removed. Your vault is still in ${XDG_DATA_HOME:-$HOME/.local/share}/lattice-wallet"
  exit 0
fi

mkdir -p "$opt" "$bin" "$apps" "$icons"
rm -rf "$opt.new"
cp -a "$here/lattice-wallet" "$opt.new"
rm -rf "$opt"
mv "$opt.new" "$opt"
ln -sf "$opt/bin/lattice-wallet" "$bin/lattice-wallet"
cp "$here/lattice-wallet.png" "$icons/lattice-wallet.png"
sed "s|^Exec=.*|Exec=$opt/bin/lattice-wallet|" "$here/lattice-wallet.desktop" > "$apps/lattice-wallet.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$apps" >/dev/null 2>&1 || true
echo "Lattice Wallet installed. Find it in your app menu, or run: $opt/bin/lattice-wallet"

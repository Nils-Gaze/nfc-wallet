#!/bin/sh
# Builds the Linux downloads from the Compose distributable (which bundles its own Java runtime):
#   lattice-wallet-<version>-linux-x64.tar.gz   unpack and run ./install.sh (per-user, no root)
#   lattice-wallet-<version>-x86_64.AppImage     single file; on Bazzite open it with Gear Lever
# Usage: build-packages.sh <version> <output dir>   (run from the repo root after
#        ./gradlew -p desktop createReleaseDistributable)
set -eu
version="$1"; out="$2"
pkg=desktop/packaging/linux
dist=desktop/build/compose/binaries/main-release/app/lattice-wallet
test -x "$dist/bin/lattice-wallet" || { echo "Run ./gradlew -p desktop createReleaseDistributable first" >&2; exit 1; }
mkdir -p "$out"
work=$(mktemp -d)

# --- tar.gz
t="$work/lattice-wallet-$version"
mkdir -p "$t"
cp -a "$dist" "$t/lattice-wallet"
cp "$pkg/install.sh" "$pkg/lattice-wallet.desktop" "$t/"
cp desktop/src/main/resources/lattice.png "$t/lattice-wallet.png"
chmod +x "$t/install.sh"
tar -C "$work" -czf "$out/lattice-wallet-$version-linux-x64.tar.gz" "lattice-wallet-$version"

# --- AppImage
a="$work/AppDir"
mkdir -p "$a/usr/lib"
cp -a "$dist" "$a/usr/lib/lattice-wallet"
cp "$pkg/AppRun" "$a/AppRun"; chmod +x "$a/AppRun"
cp "$pkg/lattice-wallet.desktop" "$a/lattice-wallet.desktop"
cp desktop/src/main/resources/lattice.png "$a/lattice-wallet.png"
ln -s lattice-wallet.png "$a/.DirIcon"
if [ -n "${APPIMAGETOOL:-}" ]; then
  ARCH=x86_64 "$APPIMAGETOOL" --no-appstream "$a" "$out/lattice-wallet-$version-x86_64.AppImage"
else
  echo "APPIMAGETOOL not set; skipping the AppImage" >&2
fi
rm -rf "$work"
ls -l "$out"

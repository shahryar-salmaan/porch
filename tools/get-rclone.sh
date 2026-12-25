#!/usr/bin/env bash
# Installs rclone, which copies the files. The one that comes with GitHub's computers is too old for Cloudflare ("Not Implemented").
# This exact version, checked, so nothing else can slip in.
set -euo pipefail
V=1.72.0; SUM=f3757aa829828c0f3359301bea25eef4d4fd62de735c47546ee6866c5b5545e2
d=$(mktemp -d); trap 'rm -rf "$d"' EXIT
curl -sSfL --retry 3 -o "$d/rclone.zip" "https://downloads.rclone.org/v$V/rclone-v$V-linux-amd64.zip"
echo "$SUM  $d/rclone.zip" | sha256sum -c --quiet
unzip -qj "$d/rclone.zip" "rclone-v$V-linux-amd64/rclone" -d "$d"
${SUDO-sudo} install -m 755 "$d/rclone" "${1:-/usr/local/bin/rclone}"

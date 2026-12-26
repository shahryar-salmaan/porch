#!/usr/bin/env bash
# Porch packs WebRTC (voice calls) for real phones only, and the test phone is an x86 one. This makes a copy of the finished
# app with the x86 part put in, signed again with a throw-away key. Every other byte of code is the same.
#   bash calls.sh <app.apk> <out.apk>
set -euo pipefail
IN=$(realpath "$1"); OUT=$(realpath -m "$2"); HERE=$(cd "$(dirname "$0")" && pwd); W=$(mktemp -d); trap 'rm -rf "$W"' EXIT; cd "$W"
V=$(grep '^webrtc ' "$HERE/../../gradle/libs.versions.toml" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+')
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
AAR=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches" -name "android-$V.aar" 2> /dev/null | head -1)
[ -n "$AAR" ] || { echo "WebRTC $V isn't in Gradle's folder: build the app first."; exit 1; }
unzip -q "$AAR" 'jni/x86_64/libjingle_peerconnection_so.so'
mkdir -p lib/x86_64; mv jni/x86_64/*.so lib/x86_64/
cp "$IN" a.apk; zip -q -d a.apk 'META-INF/*.RSA' 'META-INF/*.SF' 'META-INF/MANIFEST.MF' > /dev/null 2>&1 || true
zip -q a.apk lib/x86_64/libjingle_peerconnection_so.so
"$BT/zipalign" -f -p 4 a.apk b.apk
keytool -genkeypair -keystore k -storetype pkcs12 -storepass only-a-test -alias k -keyalg RSA -validity 2 -dname CN=test 2> /dev/null
"$BT/apksigner" sign --ks k --ks-pass pass:only-a-test --out "$OUT" b.apk

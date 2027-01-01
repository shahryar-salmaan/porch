#!/usr/bin/env bash
# Starts a throw-away phone (Android 11, or the one in TEST_ANDROID) on GitHub's computer, for run.sh.
set -euo pipefail
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm; sleep 1
IMAGE="system-images;android-${TEST_ANDROID:-30};default;x86_64"; BIN="$ANDROID_HOME/cmdline-tools/latest/bin"
export ANDROID_AVD_HOME="$RUNNER_TEMP/avd"; mkdir -p "$ANDROID_AVD_HOME"   # the two tools don't agree on a folder by themselves
yes 2> /dev/null | "$BIN/sdkmanager" --licenses > /dev/null || true
"$BIN/sdkmanager" "platform-tools" "emulator" "$IMAGE" > /dev/null
echo no | "$BIN/avdmanager" create avd -f -n porch -k "$IMAGE" -d pixel_5 > /dev/null
echo "$ANDROID_HOME/platform-tools" >> "$GITHUB_PATH"
nohup "$ANDROID_HOME/emulator/emulator" -avd porch -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect -memory 3072 > "$RUNNER_TEMP/emulator.log" 2>&1 & PHONE=$!
for _ in $(seq 1 90); do
  [ "$(timeout 8 "$ANDROID_HOME/platform-tools/adb" shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ] && { echo "The phone is on."; exit 0; }
  kill -0 $PHONE 2> /dev/null || break   # it stopped: no use waiting
  sleep 3
done
tail -30 "$RUNNER_TEMP/emulator.log"; echo "::error::The test phone didn't start. Run the job again."; exit 1

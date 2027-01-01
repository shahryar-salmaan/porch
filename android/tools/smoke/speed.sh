# How fast the finished app is, in numbers. Read by run.sh when SPEED=1 (Porch checks -> Run workflow -> speed): signed in, on Home.
# The same app in three ways, twice each: as people get it from our own update, prepared with its small .dm file, and fully prepared.
# Only numbers from the same run may be compared: GitHub's computers aren't all the same.
DM="$(dirname "$APK")/baselineProfiles/$([ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 31 ] && echo 0 || echo 1)/app-release.dm"
adb push "$DM" $TMP/app.dm > /dev/null
put() { sh_ "I=\$(pm install-create -r | grep -oE '[0-9]+' | head -1); pm install-write -S \$(stat -c %s $TMP/app.apk) \$I base.apk $TMP/app.apk > /dev/null; [ -z '$1' ] || pm install-write -S \$(stat -c %s $TMP/app.dm) \$I base.dm $TMP/app.dm > /dev/null; pm install-commit \$I"; }
# work in ms: the main thread, Android translating code (JIT), everything
work() { sh_ "for t in /proc/\$(pidof $PKG)/task/*; do cat \$t/stat; done" 2> /dev/null | tr -d '\r' | sed -E 's/^([0-9]+) \((.*)\) /\1|\2|/' | awk -F'|' '{split($3,f," "); w=(f[12]+f[13])*10; t+=w; if ($2=="com.porch.app") m+=w; if ($2 ~ /Jit/) j+=w} END{print m+0, j+0, t+0}'; }
part() { # name, what to do
  local a b; sh_ dumpsys gfxinfo $PKG reset > /dev/null; a=$(work); eval "$2"; b=$(work)
  echo "  $1: main/jit/all ms $(echo "$a $b" | awk '{print $4-$1, $5-$2, $6-$3}') | $(sh_ dumpsys gfxinfo $PKG | grep -E 'Total frames|Janky frames:|(50|90|95|99)th percentile' | head -6 | sed 's/^ *//' | tr -d '\r' | tr '\n' ';')"
}
scrolls() { for _ in 1 2 3; do sh_ input swipe 540 1700 540 500 300; sleep 0.7; done; for _ in 1 2 3; do sh_ input swipe 540 500 540 1700 300; sleep 0.7; done; }
words > /dev/null
measure() {
  for n in 1 2 3 4; do sh_ am force-stop $PKG; sleep 2; echo "  start $n: $(sh_ am start -W -n $PKG/.MainActivity | grep TotalTime | tr -d '\r') | main/jit/all ms after 8 s: $(sleep 8; work)"; done
  part "first scroll" scrolls; part "second scroll" scrolls
  part "to chats and back" 'for _ in 1 2; do tap_at 500 910; sleep 1.5; tap_at 100 910; sleep 1.5; done'
  part "opening a chat" "sh_ am start -n $PKG/.MainActivity -a android.intent.action.VIEW -d porch://c/cccccccc-cccc-4ccc-8ccc-cccccccccccc > /dev/null; sleep 4"
}
for round in 1 2; do for way in plain dm full; do
  case $way in plain) put '';; dm) put dm;; full) sh_ cmd package compile -m speed -f $PKG;; esac > /dev/null
  echo "== $way ($round) $(adb shell dumpsys package dexopt | grep -F -A4 "[$PKG]" | grep -oE 'status=.*' | head -1 | tr -d '\r')"; measure
done; done
# what the main thread does, as people get it: read with the mapping file of the same build
put '' > /dev/null
sh_ am force-stop $PKG; sh_ am start -n $PKG/.MainActivity --start-profiler $TMP/start.trace --sampling 1000 > /dev/null; sleep 9; sh_ am profile stop $PKG; sleep 3; adb pull $TMP/start.trace "$OUT/start.trace" > /dev/null
sh_ am force-stop $PKG; sh_ am start -n $PKG/.MainActivity > /dev/null; sleep 6
sh_ am profile start --sampling 1000 $PKG $TMP/scroll.trace; scrolls; sh_ am profile stop $PKG; sleep 3; adb pull $TMP/scroll.trace "$OUT/scroll.trace" > /dev/null
adb exec-out screencap -p > "$OUT/speed-end.png"

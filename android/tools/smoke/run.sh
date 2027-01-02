#!/usr/bin/env bash
# Tries the FINISHED app (after R8 has shrunk it) on an emulator, before anyone gets it.
#   bash android/tools/smoke/run.sh <app.apk> [folder for the pictures]
# 1. Android itself reads every piece of code in the app. R8 can write code that Android refuses to run: 1.0.209 closed
#    on everyone's Home feed because of one such piece, and no test on the computer could see it (25 Dec 2026).
# 2. The app opens signed out, then signed in as a made-up person at a pretend server (server.mjs), and visits its screens.
# Needs a running emulator you may be root on (emulator.sh starts one), node and openssl. Never use it on a real phone.
set -euo pipefail
APK=$(realpath "$1"); OUT=${2:-smoke-out}; HERE=$(cd "$(dirname "$0")" && pwd)
HOST=${SUPABASE_URL:?the address the app was built with}; HOST=${HOST#https://}; HOST=${HOST%%/*}
PKG=com.porch.app; DATA=/data/data/$PKG; TMP=/data/local/tmp; PORT=${PORT:-8443}
SLOW=${SLOW:-1}   # an emulator without hardware help: SLOW=6
mkdir -p "$OUT"; OUT=$(cd "$OUT" && pwd); W=$(mktemp -d)
sh_() { timeout $((60 * SLOW)) adb shell "$@"; }
fail() { echo "::error::$1"; tail -5 "$W/server.log" 2>/dev/null || true; timeout 20 adb logcat -d 2>/dev/null | grep -iE "webrtc|jingle|jni_zero" | tail -15 || true; timeout 20 adb logcat -d -s Porch Supabase-Realtime 2>/dev/null | cut -c1-300 | tail -50 || true; echo "Accounts kept: $(timeout 20 adb shell cat $DATA/shared_prefs/porch_session.xml 2>/dev/null | grep -oE 'username&quot;:&quot;[a-z]+' | cut -d';' -f3 | tr '\n' ' ' || true)"; adb exec-out screencap -p > "$OUT/failed.png" 2>/dev/null || true; timeout 20 adb shell cat $TMP/ui.xml > "$OUT/failed.xml" 2>/dev/null || true; exit 1; }
SERVER=''
trap '[ -z "$SERVER" ] || kill "$SERVER" 2>/dev/null || true; rm -rf "$W"' EXIT

adb wait-for-device
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo "This isn't an emulator."; exit 1; }
# just switched on, it can refuse for a moment
for n in 1 2 3 4 5 6 7 8; do
  adb root > /dev/null 2>&1 || true; sleep 2; timeout 30 adb wait-for-device || true
  [ "$(timeout 10 adb shell id -u 2> /dev/null | tr -d '\r')" = 0 ] && break
  [ $n -lt 8 ] || fail "The test phone doesn't answer. Run the job again."; sleep 3
done
sh_ settings put global hide_error_dialogs 1

echo "== Android reads all the code"
adb push "$APK" $TMP/app.apk > /dev/null
ABI=$(sh_ getprop ro.product.cpu.abi | tr -d '\r'); case $ABI in arm64*) ABI=arm64;; esac
if ! timeout $((240 * SLOW)) adb shell "cd $TMP && logcat -c && dex2oat --dex-file=app.apk --oat-file=$TMP/app.odex --compiler-filter=verify --instruction-set=$ABI \
  --abort-on-hard-verifier-error --runtime-arg -Xms64m --runtime-arg -Xmx512m; r=\$?; rm -f app.odex app.vdex; exit \$r"; then
  sh_ "logcat -d" | grep -iE "verification error|failed to verify|rejected" | cut -c1-600 | tee "$OUT/refused-code.txt" | head -20
  fail "Android refuses to run some of this app's code, so it would close by itself. It must not be published."
fi

echo "== a pretend server"
cd "$W"
openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 2 -subj "/CN=Porch test" -addext "basicConstraints=critical,CA:TRUE" 2>/dev/null
NAMES="$HOST porch-photos.porch-bd.workers.dev porch.bd porch-alpha.vercel.app github.com"
openssl req -newkey rsa:2048 -nodes -keyout srv.key -out srv.csr -subj "/CN=porch-test" 2>/dev/null
{ printf 'subjectAltName='; for n in $NAMES; do printf 'DNS:%s,' "$n"; done | sed 's/,$//'; printf '\nextendedKeyUsage=serverAuth\n'; } > ext
openssl x509 -req -in srv.csr -CA ca.pem -CAkey ca.key -CAcreateserial -out srv.pem -days 2 -extfile ext 2>/dev/null
CA=$(openssl x509 -subject_hash_old -noout -in ca.pem).0
node "$HERE/server.mjs" "$PORT" "$W" > server.log 2>&1 & SERVER=$!
for _ in 1 2 3 4 5 6 7 8 9 10; do grep -q ready server.log && break; sleep 0.5; done
grep -q ready server.log || { cat server.log; fail "The pretend server didn't start."; }
adb reverse tcp:443 "tcp:$PORT" > /dev/null
# only this emulator, until it is switched off: it trusts the pretend server, and Porch's addresses lead there
adb push ca.pem "$TMP/$CA" > /dev/null
{ echo '127.0.0.1 localhost'; for n in $NAMES; do echo "127.0.0.1 $n"; done; } > hosts; adb push hosts $TMP/hosts > /dev/null
sh_ "C=/system/etc/security/cacerts; if [ ! -f $TMP/ca.done ] || ! mount | grep -q \$C; then mkdir -p $TMP/ca; cp \$C/* $TMP/ca/; mount -t tmpfs tmpfs \$C; cp $TMP/ca/* \$C/; touch $TMP/ca.done; fi
  cp $TMP/$CA \$C/; chmod 644 \$C/*; chcon u:object_r:system_file:s0 \$C \$C/*
  chmod 644 $TMP/hosts; chcon u:object_r:system_file:s0 $TMP/hosts; umount /system/etc/hosts 2>/dev/null; mount -o bind $TMP/hosts /system/etc/hosts" 2>&1 | grep -v SELinux || true

adb uninstall $PKG > /dev/null 2>&1 || true
timeout $((120 * SLOW)) adb install "$APK" > /dev/null || fail "The app can't be installed."
sh_ "logcat -b crash -c"

# what the screen says now (one line)
words() { sh_ "uiautomator dump $TMP/ui.xml > /dev/null 2>&1 && cat $TMP/ui.xml" 2>/dev/null | grep -oE '(text|content-desc)="[^"]+"' | cut -d'"' -f2 | tr '\n' '|' || true; }
# where the thing with these words is: left, top, right, bottom
# (Android sometimes says 0,0 for a picture on a button: then the button around it, the next line, is pressed)
place() { sh_ "cat $TMP/ui.xml" | tr '>' '\n' | grep -A1 -E "(text|content-desc)=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -v '"\[0,0\]\[0,0\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ' || true; }
# presses the button with these words
tap() {
  local at='' n
  for n in 1 2 3 4 5; do
    at=$(place "$1")
    [ -z "$at" ] || break
    sleep 1; case $(words) in *"Not now"*) sh_ input keyevent 4; sleep 1; words > /dev/null;; esac   # the welcome sheet can open at any moment
  done
  [ -n "$at" ] || { echo "    (no place for $1)"; return 0; }
  # shellcheck disable=SC2086
  set -- $at; sh_ input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)) || true
}
# presses a place on the screen, in thousandths of its width and height: over a web page Android says 0,0 for our own buttons
tap_at() {
  local size; size=$(sh_ wm size | tail -1 | grep -oE '[0-9]+x[0-9]+')
  sh_ input tap $((${size%x*} * $1 / 1000)) $((${size#*x} * $2 / 1000)) || true
}
crashed() { sh_ "logcat -d -b crash" > crash.txt 2>/dev/null || true; grep -qE "Process: $PKG|>>> $PKG" crash.txt; }
# look <name> <words that must be there>: waits for the screen, takes a picture; a crash ends everything
look() {
  local seen="" end=$((SECONDS + 40 * SLOW))
  while :; do
    if crashed; then grep -v '^-----' crash.txt | cut -c1-400 | head -40 | tee "$OUT/crash.txt"; fail "The finished app closes by itself ($1)."; fi
    seen=$(words)
    case $seen in *"Not now"*) sh_ input keyevent 4;; esac   # it offers notifications once
    case $seen in *"isn't responding"*) echo "    (a slow moment: ${seen%%|*})"; tap Wait;; esac   # the test phone itself can be slow
    grep -qF -- "$2" <<< "$seen" && break
    [ $SECONDS -lt $end ] || { echo "On the screen: $seen"; tail -20 "$W/requests.log" 2>/dev/null || echo "(Porch asked the server for nothing)"; fail "'$2' never showed ($1)."; }
    sleep 1
  done
  adb exec-out screencap -p > "$OUT/$1.png"
  case $(words) in *"Something went wrong"*) fail "It says that something went wrong ($1).";; esac
  echo "ok  $1"
}

echo "== signed out"
sh_ am start -n $PKG/.MainActivity > /dev/null
look signed-out "Sign in"

echo "== signed in"
sh_ am force-stop $PKG
node -e '
const b=(o)=>Buffer.from(JSON.stringify(o)).toString("base64url"),A="aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",exp=Math.floor(Date.now()/1000)+86400,t=(s)=>new Date(s*1000).toISOString();
const s={access_token:b({alg:"HS256",typ:"JWT"})+"."+b({sub:A,exp,role:"authenticated",aal:"aal1",session_id:A})+"."+b("signature"),refresh_token:"r",expires_in:86400,token_type:"bearer",type:"",expires_at:t(exp),
user:{id:A,aud:"authenticated",role:"authenticated",email:"test@example.com",created_at:t(exp-1e6),updated_at:t(exp-1e6),app_metadata:{},user_metadata:{},identities:[]}};
console.log(`<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="session">${JSON.stringify(s).replaceAll("&","&amp;").replaceAll("\"","&quot;")}</string></map>`)' > session.xml
adb push session.xml $TMP/session.xml > /dev/null
keep_session() {
  sh_ "U=\$(stat -c %u $DATA); mkdir -p $DATA/shared_prefs; cp $TMP/session.xml $DATA/shared_prefs/porch_session.xml; chown -R \$U:\$U $DATA/shared_prefs; chmod 771 $DATA/shared_prefs; chmod 660 $DATA/shared_prefs/porch_session.xml; restorecon -R $DATA/shared_prefs" 2>&1 | grep -v SELinux || true
}
keep_session
sh_ am start -n $PKG/.MainActivity > /dev/null
look home "Rain on the roof"
# shellcheck source=/dev/null
[ -z "${SPEED:-}" ] || { . "$HERE/speed.sh"; exit 0; }
go() { sh_ am start -n $PKG/.MainActivity -a android.intent.action.VIEW -d "porch://$2" > /dev/null 2>&1; look "$1" "$3"; }
go chat c/cccccccc-cccc-4ccc-8ccc-cccccccccccc "Bring the blue umbrella"
echo "== chat heads"
# up over the phone's home screen, opened, closed, held, dragged and put away
still_there() { sleep "$2"; adb exec-out screencap -p > "$OUT/$1.png"; ! crashed || { grep -v '^-----' crash.txt | cut -c1-400 | head -40 | tee "$OUT/crash.txt"; fail "The finished app closes by itself ($1)."; }; echo "ok  $1"; }
sh_ appops set $PKG SYSTEM_ALERT_WINDOW allow
D=$(sh_ wm density | tail -1 | grep -oE '[0-9]+$'); W_=$(sh_ wm size | tail -1 | grep -oE '[0-9]+x' | tr -d x); HX=$((W_ - 30 * D / 160)); HY=$((194 * D / 160))
go heads-chats chats "Open chat heads"; tap "Open chat heads"; sleep 2; sh_ input keyevent 3; still_there heads-up 2
sh_ input tap $HX $HY; look heads-list "Nadia Rahman"; tap "[^\"]*Bring the blue umbrella"; sleep 3; look heads-chat "Bring the blue umbrella"
sh_ input keyevent 4; sleep 1; sh_ input keyevent 4; still_there heads-closed 2
# filmed, to see frame by frame that the chat grows out of the head and nothing shines through it
sh_ screenrecord --time-limit 6 $TMP/heads.mp4 > /dev/null 2>&1 & FILM=$!; sleep 2
sh_ input tap $HX $HY; wait $FILM || true; adb pull $TMP/heads.mp4 "$OUT/heads-opening.mp4" > /dev/null 2>&1 || true; look heads-again "Bring the blue umbrella"; sh_ input keyevent 3; sleep 2
sh_ input swipe $HX $HY $HX $HY 2500 & sleep 1; still_there heads-held 0; wait $! || true
sh_ input keyevent 3; sleep 2; sh_ input swipe $HX $HY 120 $((HY + 700)) 900; still_there heads-moved 1
# Android draws a layer over other apps weaker when it lets touches through the plain way (since Android 12)
[ "$(sh_ getprop ro.build.version.sdk | tr -d '\r')" -lt 33 ] || ! sh_ logcat -d | grep -F "App $PKG has a system alert window" || fail "Android draws the chat heads' layer at 80%."
go heads-off chats "Close chat heads"; tap "Close chat heads"; sleep 1; sh_ appops set $PKG SYSTEM_ALERT_WINDOW default
[ "${TEST_ANDROID:-30}" = 30 ] || { echo "The chat heads work on Android $TEST_ANDROID."; exit 0; }
go chat-after-heads c/cccccccc-cccc-4ccc-8ccc-cccccccccccc "Bring the blue umbrella"
# files go through the helper: a chat's photo and voice message get their link there, a sticker is saved there
asked() { local end=$((SECONDS + ${PATIENCE:-25} * SLOW)); until grep -qE -- "$1" "$W/requests.log"; do [ $SECONDS -lt $end ] || { tail -20 "$W/requests.log"; if crashed; then grep -v '^-----' crash.txt | cut -c1-400 | head -40; fi; fail "The app never asked for this: $1"; }; sleep 1; done; echo "ok  $1"; }
asked "200 POST porch-photos[^ ]*/sign"; asked "200 GET porch-photos[^ ]*/object/sign/chat-media"
sleep 1; words > /dev/null   # the chat may still have been sliding in: where things are now
tap "Stickers and emoji"; look emoji "Show the keyboard"; tap Stickers; look stickers "mishti hi"
tap "mishti hi"; asked "200 POST porch-photos[^ ]*/file/photos/[^ ]*/stickers/"
# the phone's own photos, in the keyboard's place (read only on the phone)
sh_ pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
sh_ "mkdir -p /sdcard/Pictures; screencap -p /sdcard/Pictures/smoke.png; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/smoke.png" > /dev/null
go chat-again c/cccccccc-cccc-4ccc-8ccc-cccccccccccc "Bring the blue umbrella"; sleep 1; words > /dev/null
tap "Add photos or a video"; look gallery "Other apps"; sh_ input keyevent 4
go post p/1 "The light in this one"
sh_ input swipe 540 1300 540 900 400; look comments "3 reactions, see who"; tap "3 reactions, see who"; look who-reacted "All 3"; sh_ input keyevent 4; look post-again "The light in this one"
# the Send sheet (it closed the whole app until 1 Jan 2027)
# by its place: Android tells no name for the buttons under a post
tap_at 490 506; look send-sheet "Search"; sh_ input keyevent 4; sleep 1; look post-after-send "The light in this one"
tap Photo; look photo "1 of 3"
sh_ input swipe 900 1000 150 1000 200; look next-photo "2 of 3"
sh_ input keyevent 4
# a video plays
go post-video p/5 "The whole lane came out"
tap "Play video"; look video-in-place "Sound off"; tap "Photo"; look video "Close"; asked "200 GET porch-photos[^ ]*/videos/"
sleep 3; case $(words) in *"Couldn't play"*|*"not here any more"*) fail "The video doesn't play.";; esac
sh_ input keyevent 4
go profile u/nadia "@nadia"
go my-profile u/salma "@salma"
tap "Edit your About"; look edit-about "Pronouns"
tap "Tests"; look tests "Brain test"; tap "Brain test"; look brain "How sharp are you"; tap Start; look brain-ask "1 of 20"; tap Skip; look brain-next "What comes next"; tap Close; look brain-stop "Stop the test"; tap Stop; look tests-again "Personality test"
tap "Personality test"; look personality "What are you like"; tap Start; look personality-ask "1 of 32"; tap Mostly; look personality-next "2 of 32"; tap Close; look personality-stop "Stop the test"; tap Stop; look tests-after "Brain test"
sh_ input keyevent 4; look edit-again "Pronouns"; sh_ input keyevent 4; look my-profile-again "@salma"
tap More; look menu "View as"; tap "View as"; look view-as "connected to you sees"
sh_ input keyevent 4
go notifications notifications "Porch has a new look"
# what a comment says stands there, and Reply answers it
look notification-words "Save me some cha"; tap Reply; look notification-reply "Replying to Tanvir"; sh_ input keyevent 4; sh_ input keyevent 4
go friends friends "Friends"
go notes apps/notes "Notes"; tap "New note"; look new-note "Title"; sh_ input keyevent 4; sh_ input keyevent 4
go calendar apps/calendar "Calendar"
go wallet apps/wallet "Wallet"; look wallet-new "How much do you have"; tap Cash; sleep 2; sh_ input text 900; sleep 2; look wallet-typing "How much do you have"; sh_ input keyevent 4; sleep 1; look wallet-typed "How much do you have"; tap Start; look wallet-home "You have"; tap "Add money in or out"; look wallet-entry "Note"; tap 5; tap 0; tap 0; tap 0; tap Food; tap Save; look wallet-spent "spent"; tap Cash; look wallet-account "Set balance"; tap Edit; look wallet-edit "Edit account"; tap Close
# the note stands on the keyboard, what was chosen stays in sight
tap Money; look wallet-after "You have"; tap "Add money in or out"; look wallet-entry2 "Note"; tap 9; tap Food; tap Note; sleep 2; look wallet-note "What for"; look wallet-note-chosen "Today"; sh_ input text Tea; sleep 1; tap Save; look wallet-tea "Tea"
tap Calendar; look wallet-calendar "Went out"; tap Plans; look wallet-plans "Lent and borrowed"; tap Reports; look wallet-reports "Where it went"; tap Money; look wallet-money "You have"
tap More; look wallet-menu "Categories and budgets"; tap "Categories and budgets"; look wallet-categories "Health"; tap "New category"; look wallet-new-category "Or an emoji of your own"; tap Cancel; sleep 1; sh_ input keyevent 4
go games apps/games "Coin match"; tap Ludo; look how-to-play "Find a player"
go chess game/solo:chess "Your move"; tap "e2, white pawn"; tap e4; look chess-move "e4, white pawn"; tap "Turn sounds off"; look chess-quiet "Turn sounds on"
go snakes game/solo:snakes "Your turn, tap the dice"; tap "Roll the dice"; sleep 5; look snakes-rolled "Square "
go cards game/solo:cards "How to play"; look cards-deck "On the table: "; tap "How to play"; look cards-rules "Hide the rules"
# typed <box> <text> <button>: the button moves up with the keyboard, so look again where it is before pressing it
typed() { tap "$1"; sleep 2; sh_ input text "$2"; sleep 2; words > /dev/null; tap "$3"; }
# playing with someone new, a Coin match with them, and the chat over a game with a friend
go quick-match game/find:tictactoe "Make it a Coin match"; tap "Make it a Coin match"; look coin-match "You have 120 coins"; typed "Coins each" 20 "Ask Nadia[^\"]*"; asked "200 POST .*/rpc/coin_match$"; look coin-asked "You asked for a Coin match"
go coin-page game/coins "Find a player"; tap "Find a player"; look coin-most "At most"; typed "At most" 20 "Find a player"; asked "200 POST .*/rpc/coin_find$"
go friend-game game/77777777-7777-4777-8777-777777777777 "Coin match"; tap Chat; look game-chat "Bring the blue umbrella"; tap Message; sleep 3; look game-chat-typing "Bring the blue umbrella"; sh_ input keyevent 4; sleep 1; sh_ input keyevent 4
go shop apps/shop "Paper hat"; tap "Paper hat"; look shop-item "Give to a friend"; tap "Buy for [0-9,]+ coins"; sleep 1; words > /dev/null; tap "Yes, buy for [0-9,]+ coins"; look shop-bought "Paper hat is yours"; tap Done
go tasks apps/tasks "Tasks"
go prayer apps/prayer "Next: "
tap "Dhaka  ·  change"; look prayer-city "All countries"; tap Afghanistan; look prayer-country "Kabul"; tap Kabul; look prayer-kabul "Kabul  ·  change"
go streaks apps/streaks "Streaks"
go coins apps/coins "Collect 5"; tap "Collect 5"; look coins-collected "More tomorrow"; asked "200 POST .*/rpc/claim_quest$"
go trip apps/trip "Trip"
# a page is really made here (Android's web part), also when the test phone has no internet; then its panel and tools
go browser apps/browser "Search or address"
# the bar at the bottom: where it and its two outer buttons are, in thousandths (over a web page Android says 0,0 for them)
TALL=$(sh_ wm size | tail -1 | grep -oE '[0-9]+$' || echo 2340); WIDE=$(sh_ wm size | tail -1 | grep -oE '[0-9]+x' | tr -d x || echo 1080)
# shellcheck disable=SC2046
set -- $(place "Browser menu"); BAR=930; MENU=905; [ $# -lt 4 ] || { BAR=$((($2 + $4) * 500 / TALL)); MENU=$((($1 + $3) * 500 / WIDE)); }; echo "    (the Browser's bar is at $BAR, its panel's button at $MENU)"
tap Wikipedia; sleep 6; look browser-page "Browser menu"; tap_at $MENU $BAR; look browser-panel "Private tab"
# brings a part of the panel into sight when it is further down
down() { [ -n "$(place "$1")" ] || { sh_ input swipe 540 1700 540 900 300; sleep 1; words > /dev/null; }; }
down Settings; tap Settings; look browser-settings "The same on all your phones"
tap "The same on all your phones"; look browser-phones "Sign in once, on every phone"
# the tools: a page's source and log, saving it and reading what was saved
sh_ input keyevent 4; sleep 1
# tool <its name> <picture> <words that must come> [more: it stands behind "More"]
tool() {
  tap_at $MENU $BAR; look browser-tools "Reading"; [ -z "${4:-}" ] || { down More; tap More; look browser-tools-more "Behind the page"; }
  down "$1"; tap "$1"; look "browser-$2" "$3"
}
tool "Save page" save "Page saved"; tap Show; look browser-saved "Saved pages"
# shellcheck disable=SC2046
set -- $(place "Saved pages"); ROW=96; [ $# -lt 4 ] || ROW=$((($2 + $4) * 500 / TALL)); tap_at 400 $((ROW + 64)); sleep 3; look browser-saved-page "Open the page itself"
sh_ input keyevent 4; sleep 1; sh_ input keyevent 4; sleep 1
tool Source source "Search in the source" more; sh_ input keyevent 4; sleep 1
tool "Network log" log "things asked for" more; sh_ input keyevent 4; sleep 1
tool "Hide an ad" hide "Tap what you want to hide" more; tap_at 500 400; look browser-hide-picked "Take more"; sh_ input keyevent 4; sleep 1
# made small (the first button): the bubble floats over Porch, and goes back to the same page
tap_at $((1000 - MENU)) $BAR; look browser-small "Back to en.wikipedia.org"; sleep 5; look browser-circle "Back to en.wikipedia.org"; tap "Back to en.wikipedia.org"; sleep 2; look browser-again "Browser menu"
# and outside Porch: over the phone's home screen it opens the page in a window there, which gets small again with Home and with its first button
sh_ appops set $PKG SYSTEM_ALERT_WINDOW allow; BY=$(((48 + 32) * D / 160 + (TALL - 96 * D / 160) * 24 / 100))
tap_at $((1000 - MENU)) $BAR; look browser-small-again "Back to en.wikipedia.org"; sh_ input keyevent 3; still_there browser-outside 3
sh_ input tap $HX $BY; look browser-window "Browser menu"; sh_ input keyevent 3; still_there browser-outside-again 3
sh_ input tap $HX $BY; look browser-window-again "Browser menu"; tap_at $((1000 - MENU)) $BAR; still_there browser-outside-small 3
sh_ am start -n $PKG/.MainActivity > /dev/null; look browser-inside "Back to en.wikipedia.org"; tap "Back to en.wikipedia.org"; sleep 2; look browser-again "Browser menu"; sh_ appops set $PKG SYSTEM_ALERT_WINDOW default
# Back goes from the web page to the start page, never straight out of the Browser
sh_ input keyevent 4; look browser-back "Continue"
# "Continue" opens the page again, "Start" in the panel goes back to the start page
tap Continue; sleep 4; look browser-again "Browser menu"; tap_at $MENU $BAR; look browser-panel-again "Start"; tap Start; look browser-home "Search or address"
# the cross takes "Continue" away
tap "Take this away"; sleep 2; case $(words) in *"|Continue|"*) fail "\"Continue\" is still there after taking it away.";; esac
look browser-taken "Search or address"
echo "== another account, there and back"
sh_ am force-stop $PKG; sh_ am start -n $PKG/.MainActivity > /dev/null
# sliding between the main tabs, at the top, where there are no photos that slide themselves
# (not right after signing in: the offer to turn on notifications comes then and lies over everything)
slide() { sh_ input swipe "$1" 170 "$2" 170 250; sleep 3; }
look before-slide "Rain on the roof"
slide 950 130; look slide-friends "Suggested"; slide 950 130; look slide-chats "New chat"; slide 950 130; look slide-apps "Wallet"
slide 130 950; slide 130 950; slide 130 950; look slide-home "Rain on the roof"
# the back button on Home: further down it goes to the top; at the top it asks first, and only a second press leaves
left() { ! sh_ "dumpsys activity activities | grep ResumedActivity" | grep -F "$PKG" > /dev/null; }
sh_ input swipe 540 1500 540 500 300; sleep 1; sh_ input swipe 540 1500 540 500 300; sleep 2
case $(words) in *"What's new?"*) fail "The feed didn't scroll (back).";; esac
sh_ input keyevent 4; look back-top "What's new?"
sh_ input keyevent 4; sleep 4; left && fail "One press of back at the top left the app."
look back-asks "What's new?"
sh_ "input keyevent 4; sleep 0.4; input keyevent 4"; sleep 3; left || fail "Pressing back twice didn't leave the app."
echo "ok  back-leaves"; sh_ am start -n $PKG/.MainActivity > /dev/null
# a video from the phone is cut, made small and sent
bash "$HERE/gallery.sh" "$W/gallery.apk"; timeout $((120 * SLOW)) adb install "$W/gallery.apk" > /dev/null
sh_ pm disable-user com.android.documentsui > /dev/null || true   # only the little gallery answers "choose a video"
look home-again "What's new?"
# the comments of a post: two thirds of the screen, the box in sight; slid up they cover it; Back closes them
for n in 1 2 3 4; do sh_ input swipe 540 1500 540 900 500; sleep 2; words > /dev/null; [ -z "$(place '[^"]*Keep a cup for me')" ] || break; done
tap '[^"]*Keep a cup for me'; look comments-over-home "Add a comment"
still_there comments-sheet 2; sh_ input swipe 540 1500 540 700 300; still_there comments-full 2; look comments-slid "Add a comment"
sh_ input keyevent 4; sleep 2
for n in 1 2 3 4; do case $(words) in *"Add a photo"*) break;; esac; sh_ input swipe 540 900 540 1600 300; sleep 2; done
look home-once-more "What's new?"; tap "Add a photo"   # the photo sign on Home opens the photos straight away, not the keyboard
look editor "Trim"; sleep 5; tap "Use video"; look chosen "Remove video"; tap Post
PATIENCE=90 asked "200 POST porch-photos[^ ]*/file/videos/"; echo "ok  video-sent"   # made small and sent while you do other things
sh_ pm enable com.android.documentsui > /dev/null || true
sh_ am force-stop $PKG; sh_ am start -n $PKG/.MainActivity > /dev/null
me() { look "$1-home" "For You"; tap Profile; look "$1" "$2"; }   # after switching, Porch starts at Home again
me account-one "@salma"
tap "Switch profile or sign out"; look switch "Add another account"; tap "Add another account"; look add-account "Cancel"
tap Email; sleep 1; sh_ input text second@example.com; words > /dev/null; tap Password; sleep 1; sh_ input text rightpass1; sh_ input keyevent 66
# this account was made just now: the first minutes, each step skipped (the last one only when notifications are off)
look welcome "Welcome, Nadia"; tap Skip; look welcome-people "Invite a friend"; tap Skip; sleep 2
case $(words) in *"Turn on notifications"*) tap Skip;; esac
me account-two "@nadia"
# There and back more than once: one time in many the menu stayed open (25 Dec 2026). The one you left must still be kept each time.
for n in 1 2 3; do
  tap "Switch profile or sign out"; look "switch-back-$n" "Salma Khatun"; tap "Salma Khatun"
  me "account-one-again-$n" "@salma"
  tap "Switch profile or sign out"; look "both-kept-$n" "Nadia Rahman"; tap "Nadia Rahman"
  me "account-two-again-$n" "@nadia"
done
echo "== voice calls"
# (a copy of this app that has the test phone's part of WebRTC: calls.sh)
bash "$HERE/calls.sh" "$APK" "$W/calls.apk"
adb uninstall $PKG > /dev/null; timeout $((120 * SLOW)) adb install "$W/calls.apk" > /dev/null || fail "The copy for calls can't be installed."
touch "$W/live.on" "$W/they-answer"
keep_session
sh_ pm grant $PKG android.permission.RECORD_AUDIO
sh_ am start -n $PKG/.MainActivity > /dev/null
go chat-before-call c/cccccccc-cccc-4ccc-8ccc-cccccccccccc "Voice call"
tap "Voice call"; look calling "Mute"
asked "200 POST porch-photos[^ ]*/call"; asked "live offer thrifty"   # WebRTC works after R8: it described its voice, with little data
tap Mute; look muted "Unmute"; tap End; asked "200 POST .*/rpc/end_call"; asked "live bye"
look chat-after-call "Bring the blue umbrella"
rm "$W/they-answer"
asked "live joined realtime:porch-app"
# with the screen off: the phone wakes up and shows the call by itself
sh_ input keyevent 223; sleep 2
[ "$(curl -sk "https://127.0.0.1:$PORT/test/ring")" != 0 ] || fail "The app doesn't listen for calls."
end=$((SECONDS + 25 * SLOW)); until sh_ "dumpsys notification --noredact" | grep -qE "Voice call on Porch|Incoming call"; do [ $SECONDS -lt $end ] || { sh_ dumpsys notification --noredact | grep -A12 "pkg=$PKG" | head -40; tail -15 "$W/requests.log"; fail "An incoming call doesn't show."; }; sleep 1; done; echo "ok  rings"
look ringing "Decline"
tap Answer; look answered "Connecting"; asked "200 POST .*/rpc/answer_call"; asked "live ready"
tap End; sleep 2; sh_ input keyevent 224; sh_ wm dismiss-keyguard; look chat-after-answer "Bring the blue umbrella"
sleep 2; if crashed; then grep -v '^-----' crash.txt | head -40; fail "The finished app closes by itself (after a call)."; fi
echo "The finished app works."

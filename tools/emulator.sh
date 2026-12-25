#!/usr/bin/env bash
# Startet die Debug-App in einem Fernseher-großen Emulator und bedient sie nur mit Fernbedienungstasten.
#   demo  = Übungsmodus: apple.js und die ganze Oberfläche gegen einen nachgebauten Webplayer, ohne Konto
#   apple = echte Seite: kommt der Anmeldebildschirm, öffnet sich Apples Anmeldung?
# Bilder landen verkleinert als Text im Protokoll (Zeilen mit „BILD“).
set -uo pipefail
avd=$1; mode=$2
pkg=de.musictaste.tv.debug
fails=0
export ANDROID_AVD_HOME=$(dirname "$(find "$HOME" -name "$avd.ini" -path '*avd*' 2>/dev/null | head -1)")
nohup "$ANDROID_HOME/emulator/emulator" -avd "$avd" -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -camera-back none -memory 3072 > emulator.log 2>&1 &
trap 'adb emu kill > /dev/null 2>&1; sleep 8' EXIT
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done' || { tail -30 emulator.log; exit 1; }
adb shell wm size 1080x1920; adb shell wm density 320
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0; adb shell settings put secure immersive_mode_confirmations confirmed
sleep 15
adb install -r app/build/outputs/apk/debug/app-debug.apk | tail -1
adb logcat -c

shot() { sleep "${2:-1.5}"; adb exec-out screencap -p > s.png; convert s.png -resize 960x -quality 72 s.jpg; base64 -w 3000 s.jpg | sed "s/^/BILD $avd-$1 /"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.35; done; }
screen() { adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb exec-out cat /sdcard/u.xml; }
sees() { # sees "Text" [Sekunden]
  local end=$((SECONDS + ${2:-15}))
  while :; do
    if screen | grep -q -- "$1"; then echo "ok      sieht „$1“"; return 0; fi
    [ $SECONDS -ge $end ] && { echo "FEHLER  „$1“ fehlt"; fails=$((fails + 1)); return 1; }
    sleep 1
  done
}
db() { adb shell "run-as $pkg sqlite3 databases/musictaste.sqlite \"$1\"" | tr -d '\r'; }
is() { if [ "$2" = "$3" ]; then echo "ok      $1: $2"; else echo "FEHLER  $1: „$2“ statt „$3“"; fails=$((fails + 1)); fi; }
alive() { [ -n "$(adb shell pidof $pkg)" ] || { echo "FEHLER  App abgestürzt"; adb logcat -d -b crash | tail -40; fails=$((fails + 1)); }; }

UP=19 DOWN=20 LEFT=21 RIGHT=22 OK=23 BACK=4 MENU=82 PLAY=85 FF=90

if [ "$mode" = demo ]; then
  adb shell am start -W -n $pkg/de.musictaste.tv.MainActivity --ez demo true | grep -E 'Status|TotalTime'
  sees "Zuletzt gehört" 60; sees "Meine Playlists" 5; shot 01-start 4
  key $DOWN; shot 02-karte
  key $RIGHT $RIGHT $DOWN; shot 03-playlists
  key $DOWN; shot 04-alben
  key $BACK; shot 05-zurueck-oben
  key $RIGHT; sees "Mediathek"; shot 06-mediathek 3
  key $DOWN $DOWN $DOWN $RIGHT; shot 07-alben-raster 3
  key $OK; sees "Abspielen"; sees "Der Moment"; shot 08-album 3
  key $RIGHT $RIGHT $RIGHT $DOWN $DOWN; shot 09-songzeile
  adb shell input keyevent --longpress $OK; sees "Song bewerten"; shot 10-bewerten
  key $LEFT $LEFT $RIGHT $OK; sees "Abspielen"; shot 11-nach-bewerten
  key $OK; sleep 3
  key $MENU; sees "Song bewerten"; key $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $RIGHT $OK; sleep 1
  is "zehn Punkte gespeichert" "$(db 'SELECT rating FROM songs WHERE ratedAt > 1000 ORDER BY ratedAt DESC LIMIT 1')" 10
  key $BACK; key $BACK
  key $RIGHT; shot 12-laeuft-gerade-reiter
  key $OK; shot 13-player 4
  key $PLAY; sleep 1; shot 14-pause
  key $PLAY $FF; sleep 2; shot 15-naechster 2
  key $RIGHT $RIGHT $RIGHT $OK; shot 16-songtext 6
  key $BACK; key $BACK; key $BACK; sleep 2
  sees "Zuletzt gehört" 8
  key $RIGHT $RIGHT $RIGHT; sees "Techniktest"; shot 17-einstellungen 3
  key $DOWN $OK; sees "MusicTaste übernehmen"; shot 18-uebernehmen 3
  bash tools/import-test.sh $pkg || fails=$((fails + 1))
  shot 19-uebernommen 2
  key $OK
  echo "Läuft die Wiedergabe im Hintergrund weiter?"
  key $BACK; key $BACK; key $BACK; sleep 1
  is "im Hintergrund aktiv" "$(adb shell dumpsys media_session | grep -c 'state=PlaybackState {state=3')" 1
  adb shell input keyevent 127; sleep 3
  is "Pause-Taste außerhalb der App" "$(adb shell dumpsys media_session | grep -c 'state=PlaybackState {state=2')" 1
  adb shell input keyevent 126; sleep 3
  is "Play-Taste außerhalb der App" "$(adb shell dumpsys media_session | grep -c 'state=PlaybackState {state=3')" 1
  alive
  adb shell am force-stop $pkg
  adb shell am start -W -n $pkg/de.musictaste.tv.MainActivity --ez demo true --ez signedOut true > /dev/null
  sees "Bei Apple anmelden" 60; shot 20-anmelden 3
  is "Bewertung überlebt Neustart" "$(db 'SELECT COUNT(*) FROM songs WHERE rating = 10 AND ratedAt > 1000')" 1
else
  adb shell dumpsys webviewupdate | grep -i 'current webview'
  adb shell am start -W -n $pkg/de.musictaste.tv.MainActivity | grep -E 'Status|TotalTime'
  sees "Bei Apple anmelden" 110; shot 01-echt-start 2
  key $OK; shot 02-echt-anmeldung 25
  key $DOWN $DOWN $RIGHT; shot 03-echt-maus 2
  key $BACK; shot 04-echt-zurueck 3
  key $RIGHT $OK; shot 05-echt-webplayer 6
fi
alive
adb logcat -d -s MusicTaste:I AndroidRuntime:E chromium:E | tail -40
echo "Ergebnis: $fails Fehler"
exit $((fails > 0))

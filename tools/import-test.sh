#!/usr/bin/env bash
# Schickt eine kleine erfundene MusicTaste-Datei an die geöffnete Übernehmen-Seite, wie es der Browser am PC täte.
set -uo pipefail
pkg=$1
screen=$(adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb exec-out cat /sdcard/u.xml)
code=$(grep -oE 'text="[0-9]{4}"' <<< "$screen" | head -1 | tr -dc 0-9)
port=$(grep -oE 'http://[0-9.]+:[0-9]+' <<< "$screen" | head -1 | grep -oE '[0-9]+$')
[ -n "$code" ] && [ -n "$port" ] || { echo "FEHLER  Adresse oder Code nicht gefunden"; exit 1; }
adb forward "tcp:$port" "tcp:$port" > /dev/null
rm -f mt.sqlite mt.sqlite-*
sqlite3 mt.sqlite <<'SQL'
PRAGMA journal_mode = WAL;
CREATE TABLE albums(id TEXT PRIMARY KEY, name TEXT, artist_names TEXT);
CREATE TABLE tracks(id TEXT PRIMARY KEY, name TEXT, album_id TEXT, artist_names TEXT, match_key TEXT, rating INTEGER, rating_updated_at TEXT);
CREATE TABLE tags(id INTEGER PRIMARY KEY, name TEXT, color TEXT, kind TEXT);
CREATE TABLE track_tags(track_id TEXT, tag_id INTEGER);
CREATE TABLE scrobbles(ts INTEGER, key TEXT, artist TEXT, title TEXT, dup INTEGER DEFAULT 0, hidden INTEGER DEFAULT 0);
CREATE TABLE key_aliases(alias TEXT PRIMARY KEY, target TEXT);
INSERT INTO albums VALUES('a1','Importiert','Testband');
INSERT INTO tracks VALUES('t1','Erster Test','a1','Testband','testband|erster test',9,'2026-01-05 20:00:00'),('t2','Zweiter Test','a1','Testband','testband|zweiter test',NULL,NULL);
INSERT INTO tags VALUES(1,'Nachtfahrt','#8e5bff','user');
INSERT INTO track_tags VALUES('t1',1);
INSERT INTO key_aliases VALUES('testband|erster test live','testband|erster test');
INSERT INTO scrobbles VALUES(1,'testband|erster test','','',0,0),(2,'testband|erster test','','',0,0),(3,'testband|erster test live','','',0,0),(4,'testband|erster test','','',1,0),(5,'testband|zweiter test','','',0,1);
SQL
fail=0
expect() { if [ "$2" = "$3" ]; then echo "ok      $1"; else echo "FEHLER  $1: „$2“ statt „$3“"; fail=1; fi; }
db() { adb shell "run-as $pkg sqlite3 databases/musictaste.sqlite \"$1\"" | tr -d '\r'; }
expect "Webseite kommt" "$(curl -s "http://127.0.0.1:$port/" | grep -c 'MusicTaste auf den Fernseher')" 1
expect "falscher Code wird abgelehnt" "$(curl -s -o /dev/null -w '%{http_code}' -H 'X-Code: 0000' --data-binary @mt.sqlite "http://127.0.0.1:$port/datei")" 403
curl -s -H "X-Code: $code" --data-binary @mt.sqlite "http://127.0.0.1:$port/datei"; echo
expect "Bewertung, Wiedergaben (ohne Doppelte, mit Schreibweise)" "$(db "SELECT rating || '/' || importedPlays FROM songs WHERE title = 'Erster Test'")" "9/3"
expect "Tag übernommen" "$(db "SELECT name FROM song_tags WHERE songKey LIKE 'testband%'")" "Nachtfahrt"
expect "Datei wieder gelöscht" "$(adb shell run-as $pkg ls cache | grep musictaste-import | tr -d '\r')" ""
exit $fail

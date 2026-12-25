# MusicTaste TV

Apple Music auf dem Fire TV hören und bewerten, nur mit der Fernbedienung. Im Look von Apple TV, mit dem Chrom aus MusicTaste.

> Privates, inoffizielles Projekt. Nicht von Apple. Du brauchst ein eigenes Apple-Music-Abo.

## Auf dem Fire TV installieren

1. **Einstellungen → Mein Fire TV → Info**: siebenmal auf den Namen des Sticks drücken. Dann gibt es den Punkt **Entwickleroptionen**.
2. Im Appstore die App **Downloader** installieren.
3. **Entwickleroptionen → Unbekannte Apps installieren**: Downloader einschalten.
4. In Downloader diese Adresse öffnen und installieren:

```
https://github.com/xamarlvl123/AppleMusicTaste/releases/latest/download/musictaste-tv.apk
```

Updates kommen über dieselbe Adresse. Deine Bewertungen bleiben dabei erhalten.

## Erster Start

1. **Bei Apple anmelden** drücken. Es öffnet sich Apples eigene Anmeldeseite mit einem Mauszeiger: Steuerkreuz bewegt, OK klickt, am Bildrand wird gescrollt.
2. Danach erscheint deine Mediathek. Die Anmeldung bleibt gespeichert.
3. Einen Song abspielen und unter **Einstellungen → Techniktest** nachsehen: Bei „Ganze Songs über 30 s“ muss ein grüner Haken stehen.

Bleibt der Anmeldebildschirm stehen, obwohl du dich angemeldet hast: **Webplayer zeigen** drücken und dort oben auf „Anmelden“ klicken. Das ist Apples zweiter Weg zur selben Anmeldung.

## Fernbedienung

| Taste | Was passiert |
|---|---|
| Steuerkreuz | bewegen |
| OK | wählen, abspielen |
| OK gedrückt halten | Song bewerten (auf einem Cover: sofort abspielen) |
| Zurück | einen Schritt zurück, am Ende bleibt die Musik an |
| Menü (☰) | den laufenden Song bewerten: links/rechts wählt, OK speichert |
| Play/Pause | überall, auch außerhalb der App |
| ⏪ / ⏩ | voriger / nächster Song |

Farben: **10** Gold, **8–9** Grün, **5–7** Blau, **4** Gelb, **3** Orange, **1–2** Rot. Ein Album bekommt den Schnitt seiner Songs, außer du setzt selbst eine Zahl (Stern-Knopf auf der Albumseite).

## Wiedergaben und Tags aus MusicTaste

**Einstellungen → MusicTaste übernehmen** am Fernseher öffnen. Dort stehen eine Adresse und ein Code. Die Adresse am PC im Browser öffnen, `%APPDATA%\MusicTaste\musictaste.sqlite` auswählen, Code eingeben, senden. MusicTaste am PC vorher schließen, sonst fehlen die neuesten Einträge.

## Signaturschlüssel einrichten (einmalig)

**Warum?** Android vergleicht bei jedem Update die Unterschrift, wie eine Bank bei einer Überweisung. Passt sie nicht, musst du die App löschen und deine Bewertungen sind weg. Der Schlüssel darf deshalb nie verloren gehen und nie ins Repo.

1. Repo herunterladen: **Code → Download ZIP**, entpacken.
2. `tools\Schluessel erstellen.bat` doppelklicken. Das Fenster führt dich durch die zwei Secrets `KEYSTORE_BASE64` und `KEYSTORE_PASSWORD`.
3. Den Ordner `Dokumente\MusicTaste TV Schluessel` an einen zweiten Ort kopieren.

Danach baut jeder Push auf `main` ein neues Release.

## Wenn Apple seine Seite ändert

Alles, was Apples Webplayer betrifft, steht in **einer** Datei: [`app/src/main/assets/apple.js`](app/src/main/assets/apple.js). Oben steht, welcher Abschnitt zu welchem Fehler gehört.

## So ist es aufgebaut

```
app/src/main/
  assets/apple.js          einzige Stelle, die Apples Seite kennt
  java/…/web/              unsichtbarer Webplayer, Mauszeiger, Wiedergabe im Hintergrund
  java/…/data/             Datenbank (Room), Übernehmen aus MusicTaste
  java/…/logic/            Rechnen ohne Android: Song-Schlüssel, Schnitt, Farben, Chrom
  java/…/ui/               Bildschirme (Jetpack Compose)
app/src/debug/assets/demo  nachgebauter Webplayer zum Testen ohne Konto
tools/                     Emulator-Test, APK-Prüfung, Schlüssel-Helfer
```

Die App liest keine Apple-Tokens aus, umgeht keinen Kopierschutz und lädt nichts herunter. Du meldest dich auf Apples eigener Seite an. Wie bei jedem Browser speichert der Webplayer diese Anmeldung selbst.

Fremde Bausteine und Lizenzen: [`licenses/`](licenses/LIESMICH.md)

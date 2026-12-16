# nokia-s40-apps

> **Archiviert 16.12.2026, nicht mehr in Betrieb.** Server-Seite (Bridges) in [`bridges/`](bridges).

Small Java ME apps (CLDC 1.1 / MIDP 2.0) for a Nokia 6303i classic (Series 40) that talk to today's
world through their own bridge running in Home Assistant. The bridges live in
[Lord3n20/server-homeassistant](https://github.com/Lord3n20/server-homeassistant).
The apps themselves are in German.

| App | Folder | Bridge | What |
|---|---|---|---|
| 1 Signal | `signal/` | `nokia-signal-app` | Read and write Signal messages, view and send pictures, take photos with the camera. Encrypted (ChaCha20 + HMAC), because the phone cannot do modern TLS. |
| 2 Home Assistant | `homeassistant/` | `nokia-bridge-app` | A Home Assistant dashboard as text and small graphs. |
| 3 SchnellWeg | `schnellweg/` | `nokia-schnellweg-app` | Public transport connections with real time (and walking), details, departures at a stop, and a map picture rendered by the server that can be moved and zoomed with the keys. Start and destination come from search or the favourites. Encrypted like Signal. |

## Building

You need Java, `jar`, `openssl`, `curl` and the MIDP/CLDC libraries from
[MicroEmulator](https://github.com/barteo/microemu) (on Arch: AUR package `microemulator`; other
location via `MICROEMU_LIB=/path/to/lib`). The compiler (ecj 4.5.1) is downloaded from Maven
Central on the first build and checked by SHA-256.

    signal/build.sh          # → signal/dist/Signal.jar (+ optional Signal.jad)
    homeassistant/build.sh
    schnellweg/build.sh

`ecj -target cldc1.1` writes classes with StackMap, so no `preverify` step is needed.

## Your own data: `private/`

Everything personal goes into `private/`, which is excluded by `.gitignore`:

| File | Purpose |
|---|---|
| `signal-url.txt`, `signal-key.txt` | URL and key of the Signal bridge, baked in as `SG-Url` / `SG-Key` |
| `homeassistant-url.txt`, `homeassistant-key.txt` | the same for the Home Assistant bridge (`HA-Url` / `HA-Key`) |
| `schnellweg-url.txt`, `schnellweg-key.txt` | the same for the SchnellWeg bridge (`SW-Url` / `SW-Key`) |
| `gammu-bluetooth.rc` | gammu settings for uploading, template in `tools/gammu-bluetooth.rc.example` |

URL and key end up only in the JAR manifest, so the JAR alone is enough on the phone. The build
also writes an optional plain `.jad` (unsigned, no secrets). Without these files the apps still
build; URL and key are then typed into the settings on the phone.

## Getting it onto the phone

    ./upload.sh signal     # over Bluetooth with gammu, reads the files back to check

Close the app on the phone first. gammu's final "file does not exist" message is wrong on the 6303i.
Without Bluetooth: connect the phone over USB as mass storage and run `<app>/COPY.sh`.
Only the `.jar` has to go onto the card; copy it again after every build.

## Unsigned, and what the 6303i allows

The apps are unsigned. In the app's settings on the phone set network access to "Ask first time"
("Nur beim ersten Mal fragen"); then it asks once per start, not on every request.

Further limits:

- Java apps do not run in the background; `Nokia-MIDlet-No-Exit` is ignored.
- Auto start (PushRegistry alarm) and network access cannot both be set to "always allowed"
  (a MIDP 2 security rule), so waking the app up always shows a prompt.
- No access to the call log, the cell ID or the location.

That is why the Signal bridge notifies about new messages with a short SIP call (e.g. through an
IP phone on a FritzBox) and hangs up before anyone answers.

## License

Public domain ([Unlicense](LICENSE)): do whatever you want with it.

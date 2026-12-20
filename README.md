# Reminders

Android reminders with time and location triggers, recurring
series, and UnifiedPush delivery.

## What it does

Four list tabs plus Settings:

- **Upcoming** — pending reminders, fired ones first. A reminder
  fires at a set time, or when you arrive at or leave a saved place
  (a geofence with a radius). Tap one for its detail: the note
  rendered as markdown, Mark as Done, Snooze (20 minutes), Edit,
  Delete.
- **Recurring** — recurring series (daily, weekly, monthly, or
  yearly rules, with an optional end). Each occurrence materializes
  as a normal reminder; a series can be paused, edited, or deleted.
- **Past** — reminders done in the last 30 days, and skipped
  occurrences.
- **Places** — the saved geofence locations reminders trigger on.
- **Settings** — the API configuration (below).

Creating and editing work offline: changes apply to the local
cache immediately and queue for the server, syncing when a
connection is available.

## How delivery works

The app syncs with a reminders API server (state, creates, edits,
done/snooze reports). When a reminder fires, the server sends a
UnifiedPush message (any distributor app works; the app registers
its endpoint with the server). Push payloads are Ed25519-signed by
the server and single-use: the app verifies the signature and the
target device, refuses replays, posts a high-importance
notification showing only the reminder's title, and reports the
delivery outcome back to the server. Time-fired reminders the push
misses are still caught by the sync path.

## Data model

The server holds the reminders, series, and places. The app keeps
a full local cache (rendered offline) plus a queue of unsynced
mutations stamped with edit times; the server resolves conflicts
last-edit-wins, and stale edits are dropped on sync.

## Configuration

Nothing about a server is baked into the build. The API base URL
and the API token are entered once in **Settings** and stored only
on the device. Until both are set, the app works offline with the
cached list. The settings survive app updates.

## Settings import over ADB

The same settings bundle the in-app import takes (Settings > Import
settings) can be applied over adb, so a script or agent can bootstrap a
fresh install without touching the screen. Two surfaces, both explicit
component only (no intent filters):

```sh
# silent path (needs the one-time grant; result bundle + logcat):
adb shell content call --uri content://com.connor.reminders.adbimport \
    --method import --arg "$(cat settings-blob.json)"

# or the approval screen (field names only, one Import tap):
adb shell am start -n com.connor.reminders/.AdbImportActivity \
    --es content "$(cat settings-blob.json)"

adb logcat -d -s AdbSettingsImport
```

(The blob is passed as one device-side command with the JSON in single
quotes; `--es path /path/on/device` also works when the file is
somewhere the app can read — its own dirs only, on modern Android.)

How it stays safe:

- Only the adb shell (or root) can reach the silent path: a provider
  call carries the sender's Binder uid, and the provider refuses every
  other caller outright, so no other app on the device can trigger an
  import, silently or with a tap.
- The silent path additionally needs the one-time grant: "Allow future
  ADB imports without asking" on the approval screen (or Allow/Revoke
  in the import section), flipped in person once. Without it the
  provider refuses with `reason=needs_grant`, and the screen always
  shows the field-names-only summary and the same one approval tap as
  the in-app import — an activity cannot verify who started it, so
  the tap is the gate there.
- Values never reach the screen or the log: summaries name fields,
  results name sections plus the raw probe outcome (OK (HTTP 200) or
  the same error the section's own Test connection button shows).
  A malformed file's error is shown raw on screen; the logcat line
  carries the reason only.
- After applying, the filled sections are probed exactly like the
  in-app import and the raw outcomes are shown; the content call
  returns `result=applied|rejected`, `reason=…`, `fields=…` (sorted),
  and `test.<section>=ok|fail`, and logcat carries `RESULT APPLIED
  fields=…`, `TEST <section> ok|fail`, and `RESULT REJECTED reason=…`
  under the `AdbSettingsImport` tag for scripts to read.

Threat model, plainly: ADB access on an unlocked, authorized device is
already game over for anything on it, so the gate is not against adb
itself — it is against every other app on the device (which can never
reach this surface) and against a rogue adb host applying settings
silently (which needs the one-time grant, granted on the screen, in
person). Rotate a token, revoke the grant, and a stale host is back to
needing the tap.

## Building

Needs JDK 17 and an Android SDK (platform 35, build-tools 35.0.0;
the Gradle wrapper pins Gradle 8.11.1). With Nix, `nix-shell` in this
repo provides both:

```
nix-shell --run './gradlew :app:assembleDebug'
```

APK out: `app/build/outputs/apk/debug/app-debug.apk`. Unit tests:
`./gradlew :app:testDebugUnitTest`.

## End-to-end scenarios

`scripts/android-e2e/` carries the e2e harness: `lib.sh` is the
shared helper library and `reminders/` holds the scenarios (smoke,
tab swiping, rich text, theme, fold insets, icon, permission
handling). They drive the UI on a device or emulator through adb;
the tab scenario forces airplane mode so it runs deterministically
against the empty local cache.

## Releases

Releases are built on the maintainer's machines (the version is
assigned from the highest version already published, the APK is
signed with the same key as the deployed app, and both facts are
verified before upload) and published as GitHub Releases here,
with the APK attached.

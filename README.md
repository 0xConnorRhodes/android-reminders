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

# reminders (Android, Kotlin)

A reminders app: time and geofence triggers, recurring series,
markdown notes, offline-first sync against a reminders HTTP API,
and UnifiedPush delivery of fired reminders. `applicationId
com.connor.reminders` (the install identity; it must never change,
or installs stop being updates).

## Layout

```
app/src/main/java/com/connor/reminders/
  MainActivity.kt   # Compose UI: Upcoming / Recurring / Past /
                    # Places / Settings tabs, detail and editors
  Models.kt         # Reminder / Series / Place, AppState, the
                    # offline op queue types, view grouping
  LocalStore.kt     # SharedPreferences: cached state, op queue,
                    # push endpoint + device id, API configuration
  SyncEngine.kt     # cache mutations, queue flush, state refresh
  ApiClient.kt      # blocking JSON client for the API
  PushService.kt    # UnifiedPush service + endpoint registrar
  SignedPush.kt     # signed push payload verification
  Ed25519.kt        # Ed25519 verification for push payloads
  Geofence.kt       # geofence registration and transitions
  Notifier.kt       # the fired-reminder notification
  Markdown.kt       # the markdown parser for reminder notes
  MarkdownView.kt   # its Compose rendering
  ActionReceiver.kt # notification Done / Snooze actions
scripts/android-e2e/  # e2e scenarios; lib.sh is the shared helper
                      # library, reminders/ holds the scenarios
scripts/bin/run-checks # the push gate: a thin pointer to the
                      # central check suite
```

## Invariants worth keeping

- `applicationId com.connor.reminders` and the signing key are the
  install identity: changing either turns every update into a fresh
  install and wipes on-device data.
- The build bakes no server values. The API base URL and token are
  user-entered in the Settings tab and stored app-privately
  (LocalStore); anything that needs a server follows that pattern,
  never a BuildConfig field. ApiClient loads the values through
  `configure()` (called from MainActivity, the push service, and the
  SyncEngine funnels), and while unconfigured every request reports
  status 0: the offline contract the sync engine already handles.
- The local cache is the render source. Mutations apply to the
  cache and queue as ops with edit timestamps; creates use temp ids
  that the flush rewrites to server ids in the cache and the queue.
- Push messages are Ed25519-signed and single-use: SignedPush
  refuses unsigned, wrongly signed, wrong-device, and replayed
  payloads (LocalStore keeps the used message ids), silently.
- A reminder has exactly one trigger: a fire time XOR a place plus
  arrival/departure direction.
- Learnings about this app live in the maintainer's estate home
  repo (apps/android/learnings/), never here; learnings/** is
  gitignored and the gate audits it.

## Working on it

Builds run with JDK 17 (AGP 8.7.3, compileSdk 35):
`nix-shell --run './gradlew :app:assembleDebug'`. Unit tests:
`./gradlew :app:testDebugUnitTest` (in a bare nix shell, Robolectric
needs libstdc++ on LD_LIBRARY_PATH). The e2e scenarios run through
the shared harness on the build machine; see README.md.

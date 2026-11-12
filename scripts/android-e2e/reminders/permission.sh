#!/usr/bin/env bash
# Reminders v4 location permission flow (the v3 dead Grant button):
# Android's two-step model. From a fully revoked state:
#  (a) tap Grant -> the system FOREGROUND prompt must appear; granting
#      "while in use" must update the on-screen status to say background
#      is still needed, and the step-2 explanation must offer Settings;
#  (b) following it and choosing "Allow all the time" in Settings, then
#      returning, must show "Location: allowed all the time";
#  (c) deny path: denying the prompt, then tapping Grant again, must
#      still produce a visible result (the prompt again, and after a
#      permanent denial the app settings screen) — never a dead tap.
#
# Also captures the permission UI folded AND unfolded when run on the
# fold AVD:
#   scripts/bin/android-e2e reminders permission --avd forge-test-reminders-fold
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

PKG="$E2E_PKG"

tap_first_of() { # TEXT... — tap the first label that is on screen
    local t
    for t in "$@"; do
        if e2e_text_on_screen "$t"; then e2e_tap_text "$t"; return 0; fi
    done
    echo "e2e: none of [$*] on screen" >&2
    return 1
}

wait_first_of() { # TEXT... — wait until any label shows
    local waited=0
    while [ "$waited" -lt 25 ]; do
        local t
        for t in "$@"; do
            if e2e_text_on_screen "$t"; then echo "$t"; return 0; fi
        done
        sleep 1; waited=$((waited + 1))
    done
    echo "e2e: none of [$*] appeared" >&2
    return 1
}

posture() { adb_e shell cmd device_state print-state 2>/dev/null | head -1 | tr -dc '0-9'; }

capture_active() { # NAME — per-display screencap (fold AVD: display 0 is
    # stale/black while folded; dumpsys lists inner first, cover second)
    local ids idx=0 id
    ids=$(adb_e shell dumpsys SurfaceFlinger --display-id | grep -oE '[0-9]{10,}')
    if [ "$(posture)" = "0" ]; then idx=1; fi
    id=$(printf '%s\n' "$ids" | sed -n "$((idx + 1))p")
    [ -n "$id" ] || id=$(printf '%s\n' "$ids" | head -1)
    adb_e shell screencap -d "$id" -p /data/local/tmp/e2e_perm_cap.png >/dev/null
    adb_e pull /data/local/tmp/e2e_perm_cap.png "$E2E_OUT/$1.png" >/dev/null
}

goto_places() {
    e2e_wait_text "Places" 20
    e2e_tap_text "Places"
    e2e_wait_text "Grant location permission" 15 || e2e_assert_text "Location:"
}

# --- Reset to a fully revoked, never-asked state -------------------------
adb_e shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb_e shell pm clear "$PKG" >/dev/null
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do
    adb_e shell pm revoke "$PKG" "android.permission.$p" >/dev/null 2>&1 || true
done
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

e2e_launch "$PKG"
e2e_wait_text "Reminders" 30
goto_places
e2e_assert_text "Location: not granted"
e2e_screenshot "perm-01-not-granted"

# --- Folded + unfolded captures of the permission UI (fold AVD only) ----
if [ -n "$(posture)" ]; then
    adb_e emu fold >/dev/null 2>&1 || true
    sleep 2
    capture_active "perm-00-places-folded"
    adb_e emu unfold >/dev/null 2>&1 || true
    sleep 2
    capture_active "perm-00-places-unfolded"
    goto_places
fi

# --- (a) First Grant tap: the foreground system prompt must appear ------
e2e_tap_text "Grant location permission"
wait_first_of "While using the app" "Allow only while using the app" >/dev/null
e2e_screenshot "perm-02-foreground-prompt"
tap_first_of "While using the app" "Allow only while using the app"
# Foreground granted: the step-2 explanation follows on its own...
e2e_wait_text "Background location needed" 20
e2e_screenshot "perm-03-background-explanation"
e2e_tap_text "Not now"
# ...and the status line must now say background is still needed.
e2e_wait_text "Location: while in use only" 15
e2e_screenshot "perm-03b-while-in-use-status"

# --- (b) Second Grant tap -> explanation -> Settings -> all the time ----
e2e_tap_text "Grant location permission"
e2e_wait_text "Background location needed" 15
e2e_tap_text "Open settings"
e2e_wait_text "Permissions" 20
e2e_screenshot "perm-04-app-settings"
e2e_tap_text "Permissions"
e2e_wait_text "Location" 20
e2e_tap_text "Location"
wait_first_of "Allow all the time" >/dev/null
e2e_screenshot "perm-05-location-detail"
e2e_tap_text "Allow all the time"
# Back out of Settings (detail -> permissions list -> App info ->
# Reminders; the exact depth varies by build), stopping as soon as the
# app and its updated status are on screen.
for _ in 1 2 3 4; do
    if e2e_text_on_screen "Location: allowed all the time"; then break; fi
    adb_e shell input keyevent 4
    sleep 1
done
e2e_wait_text "Location: allowed all the time" 20
e2e_screenshot "perm-06-fully-granted"

# --- (c) Deny path: a tap after denial is never dead ----------------------
# Full reset (pm clear also wipes the app's asked-before flag and the
# permission grants), so the deny counting below is deterministic.
adb_e shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb_e shell pm clear "$PKG" >/dev/null
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do
    adb_e shell pm revoke "$PKG" "android.permission.$p" >/dev/null 2>&1 || true
done
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
e2e_launch "$PKG"
goto_places
e2e_assert_text "Location: not granted"
e2e_tap_text "Grant location permission"
wait_first_of "Don’t allow" "Don't allow" >/dev/null
e2e_screenshot "perm-07-deny-prompt"
tap_first_of "Don’t allow" "Don't allow"
sleep 1
# Denied once: status stays truthful, and another tap re-prompts.
e2e_assert_text "Location: not granted"
e2e_tap_text "Grant location permission"
wait_first_of "Don’t allow" "Don't allow" >/dev/null
tap_first_of "Don’t allow" "Don't allow"
sleep 1
# Denied twice on API 30+ = permanently denied: the next tap must open
# the app settings screen instead of silently doing nothing.
e2e_tap_text "Grant location permission"
e2e_wait_text "Permissions" 20
e2e_screenshot "perm-08-permanent-denial-settings"
for _ in 1 2 3; do
    if e2e_text_on_screen "Location: not granted"; then break; fi
    adb_e shell input keyevent 4
    sleep 1
done
e2e_wait_text "Location: not granted" 15
echo "permission scenario: all legs passed"

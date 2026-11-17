#!/usr/bin/env bash
# Reminders v3 fold/insets regression (the v2 unfolded status-bar bug):
# the "Reminders" header must sit fully below the status bar in BOTH
# postures, and its position must not drift across repeated fold/unfold
# cycles (insets are consumed declaratively; nothing may accumulate or
# vanish per configuration change).
#
# MUST run on a fold AVD (a plain AVD has no posture sensor):
#   scripts/bin/android-e2e reminders fold-insets --device-class fold
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

posture() { # 0 = folded (CLOSED), 2 = unfolded (OPENED)
    adb_e shell cmd device_state print-state 2>/dev/null | head -1 | tr -dc '0-9'
}

set_posture() { # fold|unfold — no-op when already there
    local want="$1" cur
    cur="$(posture)"
    if [ "$want" = fold ] && [ "$cur" != "0" ]; then adb_e emu fold >/dev/null; fi
    if [ "$want" = unfold ] && [ "$cur" != "2" ]; then adb_e emu unfold >/dev/null; fi
    local waited=0 target=0
    [ "$want" = unfold ] && target=2
    while [ "$(posture)" != "$target" ]; do
        if [ "$waited" -ge 25 ]; then
            echo "e2e: posture never became $want (still $(posture))" >&2
            return 1
        fi
        sleep 1; waited=$((waited + 1))
    done
    sleep 2 # let the activity recreate and insets settle
}

capture() { # NAME — per-display screencap: while folded, plain screencap
    # grabs the stale inner-display buffer, so pick the ACTIVE display
    # (dumpsys lists inner first, cover second).
    local ids idx=0
    ids=$(adb_e shell dumpsys SurfaceFlinger --display-id | grep -oE '[0-9]{10,}')
    if [ "$(posture)" = "0" ]; then idx=1; fi
    local id
    id=$(printf '%s\n' "$ids" | sed -n "$((idx + 1))p")
    if [ -z "$id" ]; then id=$(printf '%s\n' "$ids" | head -1); fi
    adb_e shell screencap -d "$id" -p /data/local/tmp/e2e_fold_cap.png >/dev/null
    adb_e pull /data/local/tmp/e2e_fold_cap.png "$E2E_OUT/$1.png" >/dev/null
}

folded_y=""
unfolded_y=""
check_header() { # fold|unfold NAME
    dismiss_anr
    e2e_wait_text "Reminders" 20
    e2e_assert_below_status_bar "Reminders"
    local bounds x1 y1 x2 y2
    bounds="$(e2e_node_bounds Reminders)"
    read -r x1 y1 x2 y2 <<< "$bounds"
    echo "$1 header bounds: $bounds (wm size: $(adb_e shell wm size | tail -1))" >> "$E2E_OUT/header-bounds.txt"
    if [ "$1" = fold ]; then
        if [ -n "$folded_y" ] && [ "$y1" != "$folded_y" ]; then
            echo "e2e: FAIL — folded header top drifted: $folded_y -> $y1" >&2
            return 1
        fi
        folded_y="$y1"
    else
        if [ -n "$unfolded_y" ] && [ "$y1" != "$unfolded_y" ]; then
            echo "e2e: FAIL — unfolded header top drifted: $unfolded_y -> $y1" >&2
            return 1
        fi
        unfolded_y="$y1"
    fi
    capture "$2"
    # Status bar ICONS must stay legible in every posture and cycle — the
    # bar appearance is posted per window, and a fold recreation that drops
    # it renders white-on-white pixels while every dump assertion passes.
    e2e_assert_status_bar_legible "$E2E_OUT/$2.png" "$1"
}

if [ -z "$(posture)" ]; then
    echo "e2e: no device posture reported — this scenario needs the fold AVD" >&2
    echo "     run: scripts/bin/android-e2e reminders fold-insets --avd forge-test-reminders-fold" >&2
    exit 1
fi

# Fresh AVDs: the POST_NOTIFICATIONS system prompt would cover the UI,
# and a freshly booted fold AVD under load can throw a "System UI isn't
# responding" dialog over everything (both seen on the first v3 run —
# the dump then contains only the dialog and every app assertion fails
# for an environment reason, not an app reason).
adb_e shell pm grant "$E2E_PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
dismiss_anr() {
    if e2e_text_on_screen "System UI isn't responding"; then
        echo "e2e: dismissing System UI ANR dialog (emulator environment)" >&2
        e2e_tap_text "Wait" || true
        sleep 2
    fi
}

# (1) Launch, fold: header below the status bar on the cover display.
e2e_launch "$E2E_PKG"
dismiss_anr
e2e_wait_text "Reminders" 30
set_posture fold
check_header fold "fold-01-folded"

# (2) Unfold: same check on the inner display.
set_posture unfold
check_header unfold "fold-02-unfolded"

# (3) Three more fold/unfold cycles: position must be identical every
# time the app returns to a posture — no inset drift.
for i in 1 2 3; do
    set_posture fold
    check_header fold "fold-cycle$i-folded"
    set_posture unfold
    check_header unfold "fold-cycle$i-unfolded"
done
e2e_screenshot "fold-final-unfolded-plain"

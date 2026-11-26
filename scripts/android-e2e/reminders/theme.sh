#!/usr/bin/env bash
# Reminders system theme: the app follows the system light / dark mode.
# For each mode: the main list background pixels are actually light or
# dark (a dump cannot see colors), the status bar icons pass the lib
# pixel contrast check, and Upcoming / Recurring / Past / Places plus
# the create form all render. A final leg flips the system mode while
# the app is running (no relaunch) and asserts it re-themes in place.
# On a fold AVD both postures are covered in both modes; on a phone AVD
# the same passes run in the single posture.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

PKG="$E2E_PKG"
fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

restore() {
    adb_e shell cmd uimode night auto >/dev/null 2>&1 || true
    adb_e shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true
}
trap restore EXIT

set_night() { # yes|no
    local want=$1 want_n=1 i mode=""
    [ "$want" = yes ] && want_n=2
    adb_e shell cmd uimode night "$want" >/dev/null 2>&1 || true
    for i in $(seq 1 15); do
        mode=$(adb_e shell dumpsys uimode 2>/dev/null | python3 -c '
import re, sys
m = re.search(r"mNightMode=(\d+)", sys.stdin.read())
print(m.group(1) if m else "")' || true)
        if [ "$mode" = "$want_n" ]; then sleep 2; return 0; fi
        sleep 1
    done
    fail "uimode night never became $want (mNightMode=$mode)"
}

posture() { adb_e shell cmd device_state print-state 2>/dev/null | head -1 | tr -dc '0-9'; }
foldable() { # phone AVDs also answer device_state (always folded), so a
    # posture value alone is not proof: a fold AVD has 2+ displays.
    local n
    n=$(adb_e shell dumpsys SurfaceFlinger --display-id 2>/dev/null | grep -oE '[0-9]{10,}' | wc -l)
    [ "$n" -ge 2 ]
}
set_posture() { # fold|unfold, no-op on non-fold AVDs
    foldable || return 0
    local want=$1 target=0 waited=0
    [ "$want" = unfold ] && target=2
    if [ "$want" = fold ]; then adb_e emu fold >/dev/null 2>&1 || true; else adb_e emu unfold >/dev/null 2>&1 || true; fi
    while [ "$(posture)" != "$target" ]; do
        [ "$waited" -ge 25 ] && fail "posture never became $want"
        sleep 1; waited=$((waited + 1))
    done
    sleep 2
}

assert_bg() { # PNG MODE - center of the empty list area is app background
    local wh w h x y rgb r g b lum
    wh=$(adb_e shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
    w=${wh%x*}; h=${wh#*x}; x=$((w / 2)); y=$((h * 62 / 100))
    rgb=$(e2e_pixel_rgb "$1" "$x" "$y") || fail "pixel read failed: $1"
    read -r r g b <<< "$rgb"
    lum=$(python3 -c "print(int(0.299*$r + 0.587*$g + 0.114*$b))")
    echo "theme bg ($1 @ $x,$y): rgb=$rgb lum=$lum want=$2"
    if [ "$2" = light ]; then [ "$lum" -gt 200 ] || fail "background not light in light mode (lum=$lum)"; fi
    if [ "$2" = dark ]; then [ "$lum" -lt 60 ] || fail "background not dark in dark mode (lum=$lum)"; fi
}

check_screen() { # LABEL MODE
    e2e_screenshot "$1"
    e2e_assert_status_bar_legible "$E2E_OUT/$1.png" "$1"
    assert_bg "$E2E_OUT/$1.png" "$2"
}

theme_pass() { # light|dark LABEL
    local mode=$1 label=$2 night=no
    [ "$mode" = dark ] && night=yes
    set_night "$night"
    adb_e shell am force-stop "$PKG" >/dev/null 2>&1 || true
    e2e_launch "$PKG"
    e2e_wait_text "Reminders" 30
    check_screen "theme-$label-main" "$mode"
    e2e_tap_text "Recurring"; e2e_wait_text "No recurring reminders" 15
    e2e_screenshot "theme-$label-recurring"
    e2e_tap_text "Past"; e2e_wait_text "Done in the last" 15
    e2e_screenshot "theme-$label-past"
    e2e_tap_text "Places"; e2e_wait_text "Add place" 15
    e2e_screenshot "theme-$label-places"
    e2e_tap_text "Upcoming"; e2e_wait_text "New reminder" 15
    e2e_tap_text "New reminder"; e2e_wait_text "At a time" 15
    e2e_assert_text "Repeat"
    e2e_screenshot "theme-$label-create"
    e2e_assert_status_bar_legible "$E2E_OUT/theme-$label-create.png" "theme-$label-create"
    adb_e shell input keyevent 4; sleep 1
    echo "theme pass $label ($mode): ok"
}

# Deterministic empty state, same as views/swipe-tabs: offline plus
# pm clear, so live server reminders cannot fill the lists.
adb_e shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb_e shell pm clear "$PKG" >/dev/null 2>&1 || true
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

if foldable; then
    set_posture fold
    theme_pass light light-folded
    theme_pass dark dark-folded
    set_posture unfold
    theme_pass light light-unfolded
    theme_pass dark dark-unfolded
else
    theme_pass light light
    theme_pass dark dark
fi

# Live toggle: app is running in dark from the last pass. Flip to light
# without relaunching; it must re-theme and stay on screen.
set_night no
e2e_wait_text "Reminders" 20
check_screen "theme-live-light-main" light
echo "theme live toggle dark->light: ok"

echo "PASS: theme (light + dark, status bar contrast, live toggle)"

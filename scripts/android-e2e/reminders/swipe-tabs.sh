#!/usr/bin/env bash
# Reminders v3: horizontal swipe moves between the five tab pages and the
# TabRow selection follows the swipe (the pager is the source of truth);
# tapping a tab still works. Pages scroll vertically inside the pager.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

swipe_pages() { # next|prev — mid-page horizontal swipe, clear of tab row
    local wh w h y
    wh=$(adb_e shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
    w=${wh%x*}; h=${wh#*x}; y=$((h * 55 / 100))
    if [ "$1" = next ]; then
        adb_e shell input swipe $((w * 85 / 100)) "$y" $((w * 15 / 100)) "$y" 300
    else
        adb_e shell input swipe $((w * 15 / 100)) "$y" $((w * 85 / 100)) "$y" 300
    fi
    sleep 1
}

# The selected flag lives on the Tab CONTAINER node (no text); the label
# is a child Text node that always reports selected=false. A tab counts
# as selected when the selected container's bounds contain the label's
# center point.
tab_is_selected() { # LABEL
    e2e_dump | E2E_TARGET="$1" python3 -c '
import os, re, sys
xml = sys.stdin.read()
target = os.environ["E2E_TARGET"]
nodes = [n.group(0) for n in re.finditer(r"<node [^>]*>", xml)]
def bounds(tag):
    m = re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", tag)
    return tuple(map(int, m.groups())) if m else None
label = None
for tag in nodes:
    tm = re.search(r"text=\"([^\"]*)\"", tag)
    if tm and tm.group(1) == target:
        label = bounds(tag)
        break
if label is None:
    sys.exit(1)
cx, cy = (label[0] + label[2]) // 2, (label[1] + label[3]) // 2
for tag in nodes:
    if "selected=\"true\"" not in tag:
        continue
    b = bounds(tag)
    if b and b[0] <= cx <= b[2] and b[1] <= cy <= b[3]:
        sys.exit(0)
sys.exit(1)
'
}

expect_tab() { # LABEL CONTENT_SUBSTRING
    e2e_wait_text "$2" 15
    tab_is_selected "$1" || {
        echo "e2e: tab '$1' is not selected after the swipe" >&2
        return 1
    }
}

# The app pulls REAL server state on launch when online (GET /reminders
# works with just the shared token — no registration needed), so on a
# networked AVD the Upcoming tab shows live reminders and the
# empty-state assertions below never hold (found 2026-11-18: "Take
# DayQuil" on the pristine AVD). Go offline: pristine AVD → empty cached
# state → the empty-state texts render deterministically. `svc wifi
# disable` is NOT enough — emulator eth0 stays up; airplane mode is.
# ALSO pm clear: earlier scenarios in a suite run (smoke, permission)
# launch the app ONLINE and cache real server state, which offline
# swipe-tabs would otherwise dutifully display. (No appop conflict —
# that trap is MANAGE_EXTERNAL_STORAGE-specific.) Re-grant after.
adb_e shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb_e shell pm clear "$E2E_PKG" >/dev/null 2>&1 || true
adb_e shell pm grant "$E2E_PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
e2e_launch "$E2E_PKG"
e2e_wait_text "Upcoming" 30
tab_is_selected "Upcoming"

swipe_pages next
expect_tab "Recurring" "No recurring reminders"
e2e_screenshot "swipe-02-recurring"

swipe_pages next
expect_tab "Past" "Done in the last"
e2e_screenshot "swipe-03-past"

swipe_pages next
expect_tab "Places" "Add place"
e2e_screenshot "swipe-04-places"

swipe_pages next
expect_tab "Settings" "API base URL"
e2e_screenshot "swipe-06-settings"

swipe_pages prev
expect_tab "Places" "Add place"

swipe_pages prev
expect_tab "Past" "Done in the last"

swipe_pages prev
expect_tab "Recurring" "No recurring reminders"

swipe_pages prev
expect_tab "Upcoming" "No upcoming reminders"
e2e_screenshot "swipe-01-upcoming-again"

# Tapping a tab still lands on the tapped page.
e2e_tap_text "Past"
e2e_wait_text "Done in the last" 15
tab_is_selected "Past"
e2e_screenshot "swipe-05-tap-past"

# Restore networking for whatever scenario runs after this one.
adb_e shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true

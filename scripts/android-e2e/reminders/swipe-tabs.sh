#!/usr/bin/env bash
# Reminders v3: horizontal swipe moves between the four tab pages and the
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

expect_tab() { # LABEL CONTENT_SUBSTRING
    e2e_wait_text "$2" 15
    [ "$(e2e_node_attr "$1" selected)" = "true" ] || {
        echo "e2e: tab '$1' is not selected after the swipe" >&2
        return 1
    }
}

e2e_launch "$E2E_PKG"
e2e_wait_text "Upcoming" 30
[ "$(e2e_node_attr Upcoming selected)" = "true" ]

swipe_pages next
expect_tab "Recurring" "No recurring reminders"
e2e_screenshot "swipe-02-recurring"

swipe_pages next
expect_tab "Past" "Done in the last"
e2e_screenshot "swipe-03-past"

swipe_pages next
expect_tab "Places" "Add place"
e2e_screenshot "swipe-04-places"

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
[ "$(e2e_node_attr Past selected)" = "true" ]
e2e_screenshot "swipe-05-tap-past"

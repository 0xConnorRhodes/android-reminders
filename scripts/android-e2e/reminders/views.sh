#!/usr/bin/env bash
# Reminders v2 views: each tab renders its section; the create form opens
# with the repeat picker.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
# pre-grant: the notification dialog covers the screen on a pristine AVD
# Offline like swipe-tabs: online, the app shows real server reminders
# and "No recurring reminders" holds only while Connor happens to have
# no active series. Airplane mode (not `svc wifi disable` — eth0 stays
# up on the emulator). Plus pm clear: earlier suite scenarios launch
# the app online and cache real server state. Re-grant after.
adb_e shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb_e shell pm clear "$E2E_PKG" >/dev/null 2>&1 || true
adb_e shell pm grant "$E2E_PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
e2e_launch "$E2E_PKG"
e2e_wait_text "Upcoming" 30

# Recurring tab
read -r x y <<< "$(e2e_node_center "Recurring")"
adb_e shell input tap "$x" "$y"
e2e_wait_text "No recurring reminders" 15
e2e_screenshot "reminders-recurring-empty"

# Past tab
read -r x y <<< "$(e2e_node_center "Past")"
adb_e shell input tap "$x" "$y"
e2e_wait_text "Done in the last" 15
e2e_screenshot "reminders-past"

# Places tab
read -r x y <<< "$(e2e_node_center "Places")"
adb_e shell input tap "$x" "$y"
e2e_wait_text "Add place" 15
e2e_screenshot "reminders-places"

# Back to Upcoming, open the create form, check the repeat picker.
read -r x y <<< "$(e2e_node_center "Upcoming")"
adb_e shell input tap "$x" "$y"
e2e_wait_text "New reminder" 15
read -r x y <<< "$(e2e_node_center "New reminder")"
adb_e shell input tap "$x" "$y"
e2e_wait_text "At a time" 15
e2e_assert_text "Repeat"
e2e_assert_text "No repeat"
e2e_assert_text "Daily"
e2e_screenshot "reminders-create-form"
adb_e shell input keyevent 4

# Restore networking for whatever scenario runs after this one.
adb_e shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true

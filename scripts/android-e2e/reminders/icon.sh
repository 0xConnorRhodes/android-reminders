#!/usr/bin/env bash
# Reminders v3 icon: the launcher/app drawer must show the ringing-bell
# icon (white bell + arcs on deep purple), not the old presentation-screen
# placeholder. The screenshot is the evidence — read it (rung 4).
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

# pre-grant: the notification dialog covers the screen on a pristine AVD
adb_e shell pm grant "$E2E_PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
e2e_launch "$E2E_PKG"
e2e_wait_text "Reminders" 30

adb_e shell input keyevent KEYCODE_HOME
sleep 1
# Swipe up to open the app drawer.
wh=$(adb_e shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
w=${wh%x*}; h=${wh#*x}
adb_e shell input swipe $((w / 2)) $((h * 80 / 100)) $((w / 2)) $((h * 30 / 100)) 300
sleep 1
if ! e2e_text_on_screen "Reminders"; then
    adb_e shell input swipe $((w / 2)) $((h * 80 / 100)) $((w / 2)) $((h * 30 / 100)) 300
    sleep 1
fi
e2e_wait_text "Reminders" 15
e2e_screenshot "icon-app-drawer"

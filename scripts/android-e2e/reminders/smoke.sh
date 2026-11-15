#!/usr/bin/env bash
# Reminders v2 smoke: app launches, the four views render.
# Pre-grant POST_NOTIFICATIONS (skill convention): on a pristine AVD —
# pooled -read-only instances start from the untouched base every run —
# the grant dialog covers the whole screen and fails every assertion.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
adb_e shell pm grant "$E2E_PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
e2e_launch "$E2E_PKG"
e2e_wait_text "Reminders" 30
e2e_assert_text "Upcoming"
e2e_assert_text "Recurring"
e2e_assert_text "Past"
e2e_assert_text "Places"
e2e_assert_text "New reminder"
e2e_screenshot "reminders-smoke"

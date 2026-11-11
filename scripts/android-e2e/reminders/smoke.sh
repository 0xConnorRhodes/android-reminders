#!/usr/bin/env bash
# Reminders v2 smoke: app launches, the four views render.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
e2e_launch "$E2E_PKG"
e2e_wait_text "Reminders" 30
e2e_assert_text "Upcoming"
e2e_assert_text "Recurring"
e2e_assert_text "Past"
e2e_assert_text "Places"
e2e_assert_text "New reminder"
e2e_screenshot "reminders-smoke"

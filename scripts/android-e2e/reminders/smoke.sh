#!/usr/bin/env bash
# Reminders smoke: app launches, status screen renders.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
e2e_launch "$E2E_PKG"
e2e_wait_text "Reminders" 30
e2e_assert_text "Received reminders"
e2e_screenshot "reminders-smoke"

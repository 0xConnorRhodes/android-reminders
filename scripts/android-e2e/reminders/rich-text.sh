#!/usr/bin/env bash
# Reminders rich text: a reminder with a markdown note shows an
# indicator + one-line preview in Upcoming, renders formatted in the
# detail view (numbered list, bold numbers, separate outcome blocks),
# and edits as monospace markdown with a live rendered preview below.
# A simple reminder with no note renders exactly as before.
# Seeded offline through the app's own SharedPreferences cache
# (state_cache_json), the same store the app renders from offline.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
PKG="${E2E_PKG:?}"
adb_e shell wm size reset >/dev/null 2>&1 || true
adb_e shell wm density reset >/dev/null 2>&1 || true
trap 'adb_e shell wm size reset >/dev/null 2>&1; adb_e shell wm density reset >/dev/null 2>&1; adb_e shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true' EXIT

adb_e shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb_e shell pm clear "$PKG" >/dev/null 2>&1 || true
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb_e shell am force-stop "$PKG" >/dev/null 2>&1 || true

python3 - "$E2E_OUT/seed_prefs.xml" <<'PY'
import json, sys, time
from xml.sax.saxutils import escape
body = '''The filter cycle should be finished by now (it runs about 2 hours and stops on its own).

1. Turn off the supply valve and open the housing.
2. Let the housing drain for 10 minutes before testing; measuring right away reads trapped pressure and gives a fake good result.
3. Fit the new cartridge and run the Flush cycle: standard media, pressure, 40.
4. Compare with the baseline numbers.

**Baseline numbers:** **8.4 psi**, flow **92%**, rating **A**, **1.2 L** per minute, **0.03 bar** drop

**If it worked:** pressure back near **12.0 psi** and flow up by a lot: reopen the supply valve and run the tap for a minute.

**If it didn't:** numbers about where they were: the flush did not clear it and the cartridge gets replaced.'''
fire = int(time.time() * 1000) + 3600_000
def rem(rid, title, body):
    return {"id": rid, "title": title, "body": body, "status": "pending",
            "trigger": {"type": "time", "fire_at_ms": fire}, "fire_at_ms": fire,
            "series_id": None, "occurrence_key_ms": None, "fired_at_ms": None,
            "done_at_ms": None, "updated_at_ms": fire}
state = {"reminders": [rem("rich-1", "Filter change finished: shut off, drain, and test", body),
                       rem("simple-1", "Water the plants", "")],
         "series": [], "places": [], "endpoints": 0}
xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"state_cache_json\">" + escape(json.dumps(state)) + "</string>\n</map>\n"
open(sys.argv[1], "w", encoding="utf-8").write(xml)
PY
adb_e push "$E2E_OUT/seed_prefs.xml" /data/local/tmp/e2e_reminders_seed.xml >/dev/null
adb_e shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/e2e_reminders_seed.xml shared_prefs/reminders.xml" >/dev/null

check_all() { # LABEL
    local label="$1"
    e2e_launch "$PKG"
    e2e_wait_text "Filter change finished" 30
    # (c) Upcoming list: rich reminder with indicator + one-line preview,
    # simple reminder next to it with neither.
    e2e_assert_text "Formatted note"
    e2e_assert_text "The filter cycle should be finished"
    e2e_assert_text "Water the plants"
    e2e_screenshot "rich-list-$label"
    e2e_assert_status_bar_legible "$E2E_OUT/rich-list-$label.png"
    # (a) Detail: formatted rendering.
    e2e_tap_text "Filter change finished: shut off, drain, and test"
    e2e_wait_text "Turn off the supply valve and open the housing." 15
    e2e_assert_text "Let the housing drain for 10 minutes"
    e2e_assert_text "Baseline numbers:"
    e2e_assert_text "8.4 psi"
    e2e_assert_text "If it worked:"
    e2e_screenshot "rich-detail-$label"
    # The note scrolls in the detail view (content, not chrome): swipe
    # the dialog up to bring the last outcome block on screen.
    local w h; read -r w h <<< "$(e2e_disp_size)"
    adb_e shell input swipe $((w / 2)) $((h * 55 / 100)) $((w / 2)) $((h * 28 / 100)) 300
    sleep 1
    adb_e shell input swipe $((w / 2)) $((h * 55 / 100)) $((w / 2)) $((h * 28 / 100)) 300
    sleep 1
    e2e_wait_text "If it didn't:" 10
    e2e_screenshot "rich-detail-bottom-$label"
    e2e_assert_text "Fires"
    e2e_assert_text "Mark as Done"
    e2e_assert_status_bar_legible "$E2E_OUT/rich-detail-$label.png"
    # (b) Edit: monospace markdown field + live rendered preview below.
    e2e_tap_text "Edit"
    e2e_wait_text "Note (markdown, optional)" 15
    # The markdown field holds the whole note; Preview sits below it in
    # the form's scroll view.
    local w2 h2; read -r w2 h2 <<< "$(e2e_disp_size)"
    for i in 1 2 3 4; do
        if e2e_text_on_screen "Preview"; then break; fi
        adb_e shell input swipe $((w2 / 2)) $((h2 * 70 / 100)) $((w2 / 2)) $((h2 * 35 / 100)) 300
        sleep 1
    done
    e2e_wait_text "Preview" 10
    e2e_assert_text "Note (markdown, optional)"
    e2e_assert_text "The filter cycle should be finished"
    e2e_screenshot "rich-edit-$label"
    e2e_assert_status_bar_legible "$E2E_OUT/rich-edit-$label.png"
    e2e_tap_text "Cancel"
}

check_all folded

# Unfolded pass: wm override (the fold-insets scenario covers the real
# fold AVD posture for this app); the activity recreates, re-navigate.
adb_e shell wm size 2076x2152 >/dev/null 2>&1 || true
adb_e shell wm density 480 >/dev/null 2>&1 || true
sleep 2
check_all unfolded
adb_e shell wm size reset >/dev/null 2>&1 || true
adb_e shell wm density reset >/dev/null 2>&1 || true
adb_e shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true

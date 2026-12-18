package com.connor.reminders

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import org.json.JSONArray
import org.json.JSONObject

/**
 * Host-side preview coverage for every main screen, dialog, form, and the
 * reminder row. Rendered with scripts/bin/android-preview (forge); the
 * matrix mirrors the e2e postures: folded (393x851dp, the phone AVD at
 * 1080x2340@440) and unfolded (692x717dp, the fold override at
 * 2076x2152@480), dark theme, 200% font scale, and the empty / long-text /
 * overdue states each screen has.
 *
 * Sample data is fake and self-contained: no network, no ViewModel, no
 * DI graph — layoutlib fails previews that need any of those. Times are
 * fixed epoch values, so rendered strings are deterministic (except the
 * Past tab rows, which must sit inside its rolling 30-day window and
 * therefore anchor to render time).
 */

/** Folded and unfolded window sizes, matching the e2e postures. */
@Preview(name = "1 folded 393x851dp", device = "spec:width=393dp,height=851dp", showBackground = true)
@Preview(name = "2 unfolded 692x717dp", device = "spec:width=692dp,height=717dp", showBackground = true)
annotation class FormFactors

/** The full posture matrix: both window sizes, dark theme, 200% font. */
@Preview(name = "1 folded", device = "spec:width=393dp,height=851dp", showBackground = true)
@Preview(name = "2 unfolded", device = "spec:width=692dp,height=717dp", showBackground = true)
@Preview(name = "3 dark", device = "spec:width=393dp,height=851dp", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "4 font 200%", device = "spec:width=393dp,height=851dp", showBackground = true, fontScale = 2f)
annotation class ScreenMatrix

/** The activity's setContent wrapper, minus the window SideEffect. */
@Composable
private fun PreviewTheme(content: @Composable () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}

// ---- sample data -------------------------------------------------------------

// Fixed epoch instants (early Feb 2026) so fmt() renders deterministic
// strings in every preview.
private const val T0 = 1_769_500_000_000L
private const val T1 = T0 + 86_400_000L * 2
private const val T2 = T0 + 86_400_000L * 9

private val homePlace = Place(id = "place-home", name = "Home", lat = 47.60, lng = -122.33, radiusM = 150, address = "12 Sample St")
private val studioPlace = Place(id = "place-studio", name = "Studio", lat = 47.61, lng = -122.34, radiusM = 200, address = "44 Example Ave")

private val pendingWaterPlants = Reminder(
    id = "sample-pending", title = "Water the plants", body = "",
    status = "pending", triggerType = "time", fireAtMs = T0,
)
private val overdueMedication = Reminder(
    id = "sample-overdue", title = "Take the morning medication", body = "",
    status = "fired", triggerType = "time", fireAtMs = T0, firedAtMs = T0,
)
private val doneCarUnloaded = Reminder(
    id = "sample-done", title = "Unload the car", body = "",
    status = "done", triggerType = "time", fireAtMs = T0, doneAtMs = T0,
)
private val arriveAtHome = Reminder(
    id = "sample-arrive", title = "Feed the cat", body = "",
    status = "pending", triggerType = "location",
    placeId = homePlace.id, direction = "arrive",
)
private val leaveStudio = Reminder(
    id = "sample-leave", title = "Grab the mail", body = "",
    status = "pending", triggerType = "location", direction = "leave",
)
private val formattedNoteBody = "## Watering steps\n1. **Fill** to the line\n2. Wait ten minutes\n- empty the tray"
private val formattedNote = Reminder(
    id = "sample-formatted", title = "Repot the fern", body = formattedNoteBody,
    status = "pending", triggerType = "time", fireAtMs = T1,
)
private val longTitle = "Deep clean the aquarium filter and replace the carbon media cartridge"
private val longBody =
    "Rinse the sponge media in tank water you set aside, never tap water, so the " +
    "bacteria survive. Replace the carbon cartridge, wipe the glass down inside " +
    "and out, top off what evaporated, and check the thermometer still reads " +
    "between 24 and 26 degrees before calling it done."
private val longText = Reminder(
    id = "sample-long", title = longTitle, body = longBody,
    status = "pending", triggerType = "time", fireAtMs = T1,
)

/** Upcoming mix: Overdue / Today / Later / By place, incl. long text and a
 *  formatted note. */
private val upcomingState = AppState(
    reminders = listOf(
        overdueMedication,
        pendingWaterPlants,
        longText,
        formattedNote,
        Reminder(
            id = "sample-later", title = "Book the dentist", body = "",
            status = "pending", triggerType = "time", fireAtMs = T2,
        ),
        arriveAtHome,
    ),
    places = listOf(homePlace),
)

private val seriesState = AppState(
    series = listOf(
        Series(
            id = "series-1", title = "Weekly trash out", body = "",
            rule = JSONObject().put("freq", "weekly"),
            paused = false, ruleSummary = "Every Mon, Thu at 19:00",
            nextFireAtMs = T0,
        ),
        Series(
            id = "series-2", title = "Monthly filter rinse", body = "",
            rule = JSONObject().put("freq", "monthly"),
            paused = true, ruleSummary = "Monthly on day 1 at 09:00",
            nextFireAtMs = null,
        ),
    ),
)

private val placesState = AppState(places = listOf(homePlace, studioPlace))

// Past rows must sit inside the rolling 30-day window, so they anchor to
// render time; their formatted strings vary per render, the layout does not.
private fun doneDaysAgo(id: String, title: String, days: Long) = Reminder(
    id = id, title = title, body = "",
    status = "done", triggerType = "time",
    fireAtMs = T0, doneAtMs = System.currentTimeMillis() - days * 86_400_000L,
)

private val pastState = AppState(
    reminders = listOf(
        doneDaysAgo("sample-past-1", "Pay the water bill", 2),
        doneDaysAgo("sample-past-2", "Return the library books", 9),
        doneDaysAgo("sample-past-3", "Reshelf the pantry jars", 21),
    ),
)

// ---- reminder row states -------------------------------------------------------

@Preview(name = "row: pending time", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowPendingTimePreview() {
    PreviewTheme { ReminderRow(pendingWaterPlants, null, {}) }
}

@Preview(name = "row: overdue fired", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowOverduePreview() {
    PreviewTheme { ReminderRow(overdueMedication, null, {}) }
}

@Preview(name = "row: done", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowDonePreview() {
    PreviewTheme { ReminderRow(doneCarUnloaded, null, {}) }
}

@Preview(name = "row: location arrive", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowLocationArrivePreview() {
    PreviewTheme { ReminderRow(arriveAtHome, homePlace.name, {}) }
}

@Preview(name = "row: location leave, no place", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowLocationLeaveNoPlacePreview() {
    PreviewTheme { ReminderRow(leaveStudio, null, {}) }
}

@Preview(name = "row: formatted note", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowFormattedNotePreview() {
    PreviewTheme { ReminderRow(formattedNote, null, {}) }
}

@Preview(name = "row: long text", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RowLongTextPreview() {
    PreviewTheme { ReminderRow(longText, null, {}) }
}

// ---- tabs ----------------------------------------------------------------------

@FormFactors
@Composable
fun UpcomingTabEmptyPreview() {
    PreviewTheme { UpcomingTab(AppState(), {}) }
}

@FormFactors
@Composable
fun UpcomingTabPopulatedPreview() {
    PreviewTheme { UpcomingTab(upcomingState, {}) }
}

@FormFactors
@Composable
fun RecurringTabPopulatedPreview() {
    PreviewTheme {
        RecurringTab(seriesState, onEdit = {}, onPause = { _, _ -> }, onDelete = {})
    }
}

@FormFactors
@Composable
fun RecurringTabEmptyPreview() {
    PreviewTheme {
        RecurringTab(AppState(), onEdit = {}, onPause = { _, _ -> }, onDelete = {})
    }
}

@FormFactors
@Composable
fun PastTabPopulatedPreview() {
    PreviewTheme { PastTab(pastState, {}) }
}

@FormFactors
@Composable
fun PastTabEmptyPreview() {
    PreviewTheme { PastTab(AppState(), {}) }
}

@FormFactors
@Composable
fun PlacesTabGrantedPreview() {
    PreviewTheme {
        PlacesTab(
            placesState,
            hasPermission = true, hasBackground = true,
            locationStatusText = "Location: allowed all the time. Location reminders are on.",
            onGrant = {}, onAdd = {}, onEdit = {}, onDelete = {},
        )
    }
}

@FormFactors
@Composable
fun PlacesTabDeniedPreview() {
    PreviewTheme {
        PlacesTab(
            AppState(),
            hasPermission = false, hasBackground = false,
            locationStatusText = "Location: not granted. Location reminders will not fire.",
            onGrant = {}, onAdd = {}, onEdit = {}, onDelete = {},
        )
    }
}

@FormFactors
@Composable
fun SettingsTabPreview() {
    PreviewTheme { SettingsTab() }
}

// ---- detail, forms, dialogs ------------------------------------------------------

@ScreenMatrix
@Composable
fun ReminderDetailPendingPreview() {
    PreviewTheme {
        ReminderDetail(
            reminder = Reminder(
                id = "sample-detail", title = "Read the gas meter", body = formattedNoteBody,
                status = "pending", triggerType = "time", fireAtMs = T1,
            ),
            placeName = null,
            onClose = {}, onDone = {}, onReopen = {}, onSnooze = {}, onSkip = {},
            onEdit = {}, onDelete = {},
        )
    }
}

@ScreenMatrix
@Composable
fun ReminderDetailDonePreview() {
    PreviewTheme {
        ReminderDetail(
            reminder = doneCarUnloaded.copy(doneAtMs = T0),
            placeName = null,
            onClose = {}, onDone = {}, onReopen = {}, onSnooze = {}, onSkip = {},
            onEdit = {}, onDelete = {},
        )
    }
}

@ScreenMatrix
@Composable
fun ReminderFormNewTimePreview() {
    PreviewTheme {
        ReminderForm(
            initial = null,
            places = listOf(homePlace, studioPlace),
            onClose = {}, onSaveReminder = { _, _ -> }, onSaveSeries = {},
        )
    }
}

@ScreenMatrix
@Composable
fun ReminderFormLocationPreview() {
    PreviewTheme {
        ReminderForm(
            // A location-triggered initial renders the place branch without
            // any interaction (the trigger chips are preview-inert state).
            initial = arriveAtHome,
            places = listOf(homePlace, studioPlace),
            onClose = {}, onSaveReminder = { _, _ -> }, onSaveSeries = {},
        )
    }
}

@FormFactors
@Composable
fun SeriesFormPreview() {
    PreviewTheme {
        SeriesForm(
            initial = Series(
                id = "series-1", title = "Weekly trash out",
                body = "Take the **blue** bin and the glass crate.",
                rule = JSONObject()
                    .put("freq", "weekly")
                    .put("time", "19:00")
                    .put("weekdays", JSONArray(listOf(1, 4)))
                    .put("start_at_ms", T0)
                    .put("end", JSONObject().put("type", "never")),
                paused = false,
            ),
            onClose = {}, onSave = {},
        )
    }
}

@FormFactors
@Composable
fun SnoozeDialogPreview() {
    PreviewTheme {
        SnoozeDialog(reminder = overdueMedication, onClose = {}, onPick = {})
    }
}

// ---- markdown rendering ------------------------------------------------------------

@Preview(name = "markdown blocks", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun MarkdownTextPreview() {
    PreviewTheme { MarkdownText(formattedNoteBody) }
}

// ---- the whole app screen -----------------------------------------------------------

@ScreenMatrix
@Composable
fun RemindersAppPreview() {
    PreviewTheme {
        RemindersApp(
            state = upcomingState.copy(series = seriesState.series, places = placesState.places),
            status = "Registered: reminders will arrive as notifications.",
            queueCount = 0,
            online = true,
            onReload = {},
            run = {},
            requestLocationPermission = {},
            locationStatusText = "Location: allowed all the time. Location reminders are on.",
            onGrantLocation = {},
            openReminderId = null,
            onOpenReminderHandled = {},
            showBackgroundHelp = false,
            onDismissBackgroundHelp = {},
            onOpenSettingsFromHelp = {},
        )
    }
}

@Preview(name = "offline + queued", device = "spec:width=393dp,height=851dp", showBackground = true)
@Composable
fun RemindersAppOfflinePreview() {
    PreviewTheme {
        RemindersApp(
            state = upcomingState,
            status = "Not registered yet. Waiting for the distributor to hand out an endpoint.",
            queueCount = 2,
            online = false,
            onReload = {},
            run = {},
            requestLocationPermission = {},
            locationStatusText = "Location: not granted. Location reminders will not fire.",
            onGrantLocation = {},
            openReminderId = null,
            onOpenReminderHandled = {},
            showBackgroundHelp = false,
            onDismissBackgroundHelp = {},
            onOpenSettingsFromHelp = {},
        )
    }
}

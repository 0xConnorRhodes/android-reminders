package com.connor.reminders

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.unifiedpush.android.connector.UnifiedPush
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Material 3 baseline purple schemes. Light and dark are both complete
// schemes (background, surface, variants, outline, containers), so every
// Material3 widget in this file picks its colors from the active scheme
// and no screen keeps a hardcoded single-theme color. Internal so the
// preview renderings in Previews.kt theme identically to the app.
internal val LightColors = lightColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFF4F378B),
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFEADDFF),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF21005D),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFE8DEF8),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF1D192B),
    background = androidx.compose.ui.graphics.Color(0xFFFEF7FF),
    onBackground = androidx.compose.ui.graphics.Color(0xFF1D1B20),
    surface = androidx.compose.ui.graphics.Color(0xFFFEF7FF),
    onSurface = androidx.compose.ui.graphics.Color(0xFF1D1B20),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE7E0EC),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF49454F),
    outline = androidx.compose.ui.graphics.Color(0xFF79747E),
)

internal val DarkColors = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFD0BCFF),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF381E72),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF4F378B),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFEADDFF),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF4A4458),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFE8DEF8),
    background = androidx.compose.ui.graphics.Color(0xFF141218),
    onBackground = androidx.compose.ui.graphics.Color(0xFFE6E0E9),
    surface = androidx.compose.ui.graphics.Color(0xFF141218),
    onSurface = androidx.compose.ui.graphics.Color(0xFFE6E0E9),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF49454F),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFCAC4D0),
    outline = androidx.compose.ui.graphics.Color(0xFF938F99),
)

class MainActivity : ComponentActivity() {
    private var appState by mutableStateOf(AppState())
    private var status by mutableStateOf("")
    private var queueCount by mutableIntStateOf(0)
    private var online by mutableStateOf(true)
    private val scope = CoroutineScope(Dispatchers.Main)

    /** Plain-words location permission state, recomputed on every reload
     *  (which onResume always triggers), so the Places tab can never show
     *  a stale grant state. */
    private var locationStatusText by mutableStateOf("")

    /** True while the "background location needs Settings" explanation
     *  dialog is up (step 2 of the grant flow). */
    private var showBackgroundHelp by mutableStateOf(false)

    /** Reminder id carried by a tapped notification; RemindersApp opens
     *  its detail (with the formatted note) as soon as it is in state. */
    private var openReminderId by mutableStateOf<String?>(null)

    /** A settings bundle (application/json) opened from outside (the
     * synced settings folder): the app lands on Settings with the file
     * preloaded for the one approval tap. */
    private var pendingImportUri by mutableStateOf<String?>(null)

    /** Step 1 of the location grant flow: FOREGROUND permissions only.
     *  Background must never ride along in this request (see
     *  onGrantLocation). The callback refreshes the visible status and,
     *  when foreground was just granted and background is still missing,
     *  continues straight to step 2's explanation. */
    private val foregroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        refreshLocationState()
        if (GeofenceManager.hasLocationPermission(this) &&
            !GeofenceManager.hasBackgroundPermission(this)
        ) {
            showBackgroundHelp = true
        }
        scope.launch(Dispatchers.IO) { GeofenceManager.sync(this@MainActivity) }
    }

    /** A settings bundle opened from the synced settings folder (a
     *  VIEW intent for a JSON file): park it for the Settings tab,
     *  which the app lands on for the one approval tap. */
    private fun captureImportIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.type == "application/json") {
            intent.data?.let { pendingImportUri = it.toString() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Status bar legibility on targetSdk 35: edge-to-edge is enforced,
        // so the app background runs up under the status bar. The bar
        // appearance must follow the SAME signal as the Compose scheme
        // below, the system dark setting: dark scheme -> SystemBarStyle.dark
        // (light icons), light scheme -> SystemBarStyle.light (dark icons).
        // Pinning .light was the v3 white-on-white fix when the app was
        // light-only; now that the scheme switches, pinning would recreate
        // the bug in dark mode. The activity has no configChanges entry, so
        // a system mode flip recreates it and this runs again with the new
        // mode; the SideEffect in setContent also reapplies it live.
        // Fold/unfold recreates too, so the appearance cannot be dropped
        // across posture changes; insets are consumed declaratively in
        // RemindersApp (windowInsetsPadding), never hardcoded.
        val systemDark = (resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        // SystemBarStyle.dark takes a single scrim; .light takes scrim+darkScrim.
        if (systemDark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            )
        }
        openReminderId = intent?.getStringExtra(Notifier.EXTRA_ID)
        captureImportIntent(intent)
        Notifier.ensureChannel(this)
        ApiClient.configure(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        PushRegistrar.register(this)
        refreshLocationState()
        appState = LocalStore.cache(this)
        scope.launch(Dispatchers.IO) {
            PushRegistrar.shipSavedEndpoint(this@MainActivity)
            SyncEngine.flush(this@MainActivity)
            val ok = SyncEngine.refresh(this@MainActivity)
            GeofenceManager.sync(this@MainActivity)
            withContext(Dispatchers.Main) { online = ok; reload() }
        }
        setContent {
            val darkTheme = isSystemInDarkTheme()
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !darkTheme
                    controller.isAppearanceLightNavigationBars = !darkTheme
                }
            }
            MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                RemindersApp(
                    state = appState, status = status, queueCount = queueCount, online = online,
                    pendingImportUri = pendingImportUri,
                    onReload = { reload() },
                    run = { block -> runSync(block) },
                    requestLocationPermission = { requestLocationPermissions() },
                    locationStatusText = locationStatusText,
                    onGrantLocation = { onGrantLocation() },
                    openReminderId = openReminderId,
                    onOpenReminderHandled = { openReminderId = null },
                    showBackgroundHelp = showBackgroundHelp,
                    onDismissBackgroundHelp = { showBackgroundHelp = false },
                    onOpenSettingsFromHelp = {
                        showBackgroundHelp = false
                        openAppSettings()
                    },
                )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openReminderId = intent.getStringExtra(Notifier.EXTRA_ID)
    }

    override fun onResume() {
        super.onResume()
        reload()
        scope.launch(Dispatchers.IO) {
            SyncEngine.flush(this@MainActivity)
            val ok = SyncEngine.refresh(this@MainActivity)
            GeofenceManager.sync(this@MainActivity)
            withContext(Dispatchers.Main) { online = ok; reload() }
        }
    }

    private fun reload() {
        refreshLocationState()
        appState = LocalStore.cache(this)
        queueCount = LocalStore.queue(this).size
        val hasDistributor = UnifiedPush.getDistributors(this).isNotEmpty()
        val endpoint = LocalStore.endpoint(this)
        status = when {
            !hasDistributor -> "No UnifiedPush distributor found. Install the ntfy app, then reopen Reminders."
            endpoint == null -> "Not registered yet. Waiting for the distributor to hand out an endpoint."
            LocalStore.isRegistered(this) -> "Registered: reminders will arrive as notifications."
            else -> "Endpoint saved, registration not confirmed yet. It retries on every open."
        }
    }

    private fun runSync(block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) {
            block()
            GeofenceManager.sync(this@MainActivity)
            withContext(Dispatchers.Main) { reload() }
        }
    }

    private fun refreshLocationState() {
        val fg = GeofenceManager.hasLocationPermission(this)
        val bg = GeofenceManager.hasBackgroundPermission(this)
        locationStatusText = when {
            fg && bg ->
                "Location: allowed all the time. Location reminders are on."
            fg ->
                "Location: while in use only. Background location is still needed, " +
                    "so crossings can fire while the app is closed."
            else ->
                "Location: not granted. Location reminders will not fire."
        }
    }

    /** The Places tab Grant button. Every tap MUST produce a visible
     *  result: a system permission prompt, the background explanation
     *  dialog, or the system settings screen. A silent no-op is the v3
     *  bug this replaces.
     *
     *  Why two steps (Android's model, API 30+): foreground location is
     *  granted from a prompt, but ACCESS_BACKGROUND_LOCATION can never
     *  be granted by a prompt, and bundling it into the foreground
     *  request makes the permission controller abort the WHOLE request
     *  with no dialog at all. The v3 code bundled them, so the grant
     *  activity opened and instantly closed, and the tap
     *  looked dead (logcat: GrantPermissionsViewModel, "background
     *  permissions must be requested alone after foreground permissions
     *  are already granted"). Background therefore goes through a short
     *  explanation plus the app's system settings screen, the only
     *  route the platform allows; onResume/reload re-checks the state
     *  when Connor returns. */
    fun onGrantLocation() {
        val fg = GeofenceManager.hasLocationPermission(this)
        val bg = GeofenceManager.hasBackgroundPermission(this)
        when {
            fg && bg -> refreshLocationState() // button hides in this state; stay truthful
            !fg -> {
                val prefs = getPreferences(MODE_PRIVATE)
                val askedBefore = prefs.getBoolean(PREF_LOCATION_ASKED, false)
                if (askedBefore &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(
                        this, Manifest.permission.ACCESS_FINE_LOCATION,
                    )
                ) {
                    // Permanently denied ("don't ask again"): a prompt
                    // would be auto-denied with no UI, so go to settings.
                    openAppSettings()
                } else {
                    prefs.edit().putBoolean(PREF_LOCATION_ASKED, true).apply()
                    foregroundLocationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            }
            else -> showBackgroundHelp = true // foreground granted; background is a settings change
        }
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            },
        )
    }

    /** Foreground-only request for callers that need just a one-off fix
     *  (the place form's "Use current location"). Routes through the
     *  same grant flow; it must never request background directly. */
    fun requestLocationPermissions() {
        if (!GeofenceManager.hasLocationPermission(this)) onGrantLocation()
    }

    private companion object {
        const val PREF_LOCATION_ASKED = "location_foreground_asked"
    }
}

private fun fmt(ms: Long?): String =
    if (ms == null) "" else DateFormat.getDateTimeInstance().format(Date(ms))

@Composable
fun RemindersApp(
    state: AppState,
    status: String,
    queueCount: Int,
    online: Boolean,
    onReload: () -> Unit,
    run: (suspend () -> Unit) -> Unit,
    requestLocationPermission: () -> Unit,
    locationStatusText: String,
    onGrantLocation: () -> Unit,
    openReminderId: String? = null,
    onOpenReminderHandled: () -> Unit = {},
    pendingImportUri: String? = null,
    showBackgroundHelp: Boolean,
    onDismissBackgroundHelp: () -> Unit,
    onOpenSettingsFromHelp: () -> Unit,
) {
    val ctx = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 5 })
    val pagerScope = rememberCoroutineScope()

    // A settings bundle opened from outside lands on the Settings tab
    // with the import section front and center.
    LaunchedEffect(pendingImportUri) {
        if (!pendingImportUri.isNullOrBlank()) {
            pagerScope.launch { pagerState.scrollToPage(4) }
        }
    }
    var detail by remember { mutableStateOf<Reminder?>(null) }
    var snoozeFor by remember { mutableStateOf<Reminder?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var editSeries by remember { mutableStateOf<Series?>(null) }
    var editReminder by remember { mutableStateOf<Reminder?>(null) }
    var editPlace by remember { mutableStateOf<Place?>(null) }
    var placeFormOpen by remember { mutableStateOf(false) }
    var placeBlockers by remember { mutableStateOf<List<Reminder>?>(null) }

    // A tapped notification carries a reminder id: open its detail
    // directly (no extra tap to reach the formatted note).
    LaunchedEffect(openReminderId, state) {
        val id = openReminderId ?: return@LaunchedEffect
        val target = state.reminders.firstOrNull { it.id == id } ?: return@LaunchedEffect
        detail = target
        onOpenReminderHandled()
    }

    // Edge-to-edge is enforced on targetSdk 35, so the window draws behind
    // the status and navigation bars. Consume the REAL system-bar insets
    // here, declaratively: the padding is recomputed from the current
    // insets on every layout (fold/unfold, rotation), never accumulated
    // and never a hardcoded status-bar height. Without this the header
    // renders up into the status bar (worst on the unfolded layout).
    Column(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Text("Reminders", style = MaterialTheme.typography.headlineMedium)
        Text(status, style = MaterialTheme.typography.bodySmall)
        if (!online) {
            Text(
                "Offline. Showing the cached list; changes queue and sync on reconnect.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (queueCount > 0) Text("$queueCount change(s) queued", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = pagerState.currentPage) {
            listOf("Upcoming", "Recurring", "Past", "Places", "Settings").forEachIndexed { i, label ->
                Tab(
                    selected = pagerState.currentPage == i,
                    onClick = { pagerScope.launch { pagerState.animateScrollToPage(i) } },
                    text = { Text(label) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Pages swipe horizontally; the pager is the single source of truth
        // for the selected tab, so the TabRow highlight/underline follows a
        // swipe and a tab tap animates the pager to the same page. Each
        // page scrolls vertically on its own (orthogonal nesting), so list
        // scrolling is unaffected.
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> UpcomingTab(state, onItem = { detail = it })
                1 -> RecurringTab(
                    state,
                    onEdit = { editSeries = it },
                    onPause = { s, paused -> run { SyncEngine.setSeriesPaused(ctx, s, paused) } },
                    onDelete = { s -> run { SyncEngine.deleteSeries(ctx, s) } },
                )
                2 -> PastTab(state, onItem = { detail = it })
                4 -> SettingsTab(pendingImportUri = pendingImportUri, onImported = onReload)
                else -> PlacesTab(
                    state,
                    hasPermission = GeofenceManager.hasLocationPermission(ctx),
                    hasBackground = GeofenceManager.hasBackgroundPermission(ctx),
                    locationStatusText = locationStatusText,
                    onGrant = onGrantLocation,
                    onAdd = { placeFormOpen = true },
                    onEdit = { editPlace = it },
                    onDelete = { place ->
                        run {
                            val blockers = SyncEngine.deletePlace(ctx, place)
                            withContext(Dispatchers.Main) {
                                when {
                                    blockers == null -> Toast.makeText(ctx, "Needs a connection to delete a place", Toast.LENGTH_LONG).show()
                                    blockers.isNotEmpty() -> placeBlockers = blockers
                                    else -> onReload()
                                }
                            }
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth()) {
            Text("New reminder")
        }
    }

    detail?.let { r ->
        ReminderDetail(
            reminder = r,
            placeName = state.places.firstOrNull { it.id == r.placeId }?.name,
            onClose = { detail = null },
            onDone = { run { SyncEngine.done(ctx, r) }; detail = null },
            onReopen = { run { SyncEngine.reopen(ctx, r) }; detail = null },
            onSnooze = { snoozeFor = r; detail = null },
            onSkip = { run { SyncEngine.skip(ctx, r) }; detail = null },
            onEdit = {
                detail = null
                if (r.seriesId != null) {
                    editSeries = state.series.firstOrNull { it.id == r.seriesId }
                } else {
                    editReminder = r
                }
            },
            onDelete = { run { SyncEngine.deleteReminder(ctx, r) }; detail = null },
        )
    }

    snoozeFor?.let { r ->
        SnoozeDialog(
            reminder = r,
            onClose = { snoozeFor = null },
            onPick = { minutes ->
                run { SyncEngine.snooze(ctx, r, minutes) }
                snoozeFor = null
            },
        )
    }

    if (showCreate || editReminder != null) {
        ReminderForm(
            initial = editReminder,
            places = state.places,
            onClose = { showCreate = false; editReminder = null },
            onSaveReminder = { r, isNew ->
                run { SyncEngine.saveReminder(ctx, r, isNew) }
                showCreate = false; editReminder = null
            },
            onSaveSeries = { s ->
                run { SyncEngine.saveSeries(ctx, s, isNew = true) }
                showCreate = false; editReminder = null
            },
        )
    }

    editSeries?.let { s ->
        SeriesForm(
            initial = s,
            onClose = { editSeries = null },
            onSave = { updated ->
                run { SyncEngine.saveSeries(ctx, updated, isNew = false) }
                editSeries = null
            },
        )
    }

    if (placeFormOpen || editPlace != null) {
        PlaceForm(
            initial = editPlace,
            onClose = { placeFormOpen = false; editPlace = null },
            onSave = { p, isNew ->
                run { SyncEngine.savePlace(ctx, p, isNew) }
                placeFormOpen = false; editPlace = null
            },
            requestLocationPermission = requestLocationPermission,
        )
    }

    placeBlockers?.let { blockers ->
        AlertDialog(
            onDismissRequest = { placeBlockers = null },
            title = { Text("Place is in use") },
            text = {
                Column {
                    Text("These active reminders use this place. Delete or reassign them first:")
                    blockers.forEach { Text("- ${it.title}") }
                }
            },
            confirmButton = { TextButton(onClick = { placeBlockers = null }) { Text("OK") } },
        )
    }

    // Step 2 of the location grant flow: background location cannot be
    // granted from a prompt, so explain where it lives and hand off to
    // the app's system settings screen. Returning to the app re-checks
    // the state (onResume -> reload).
    if (showBackgroundHelp) {
        AlertDialog(
            onDismissRequest = onDismissBackgroundHelp,
            title = { Text("Background location needed") },
            text = {
                Text(
                    "Location reminders fire when you arrive at or leave a place, " +
                        "even while this app is closed. Android allows that only when " +
                        "location is set to \"Allow all the time\", and that choice " +
                        "exists only in system settings, never in a prompt here. " +
                        "In Settings: Permissions, then Location, then \"Allow all the time\".",
                )
            },
            confirmButton = {
                TextButton(onClick = onOpenSettingsFromHelp) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = onDismissBackgroundHelp) { Text("Not now") }
            },
        )
    }
}

@Composable
fun UpcomingTab(state: AppState, onItem: (Reminder) -> Unit) {
    val groups = Views.upcomingGroups(state, System.currentTimeMillis())
    if (groups.isEmpty()) {
        Text("No upcoming reminders.")
        return
    }
    LazyColumn {
        for ((label, rows) in groups) {
            item { Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 6.dp)) }
            items(rows, key = { it.id }) { r ->
                ReminderRow(r, state.places.firstOrNull { it.id == r.placeId }?.name, onItem)
            }
        }
    }
}

@Composable
fun PastTab(state: AppState, onItem: (Reminder) -> Unit) {
    val rows = Views.past(state, System.currentTimeMillis())
    Column {
        Text("Done in the last ${Views.PAST_DAYS} days. Everything is kept on the backend.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text("Nothing here yet.")
        } else {
            LazyColumn {
                items(rows, key = { it.id }) { r ->
                    ReminderRow(r, state.places.firstOrNull { it.id == r.placeId }?.name, onItem)
                }
            }
        }
    }
}

@Composable
fun ReminderRow(r: Reminder, placeName: String?, onItem: (Reminder) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable { onItem(r) }.padding(vertical = 6.dp),
    ) {
        Text(
            (if (r.isActive) "● " else "") + r.title,
            style = MaterialTheme.typography.titleSmall,
        )
        val sub = when {
            r.triggerType == "location" -> "${if (r.direction == "leave") "When you leave" else "When you arrive at"} ${placeName ?: "a place"}"
            r.isDone -> "Done ${fmt(r.doneAtMs)}"
            r.isActive -> "Fired ${fmt(r.firedAtMs)}"
            else -> fmt(r.fireAtMs)
        }
        Text(sub, style = MaterialTheme.typography.bodySmall)
        if (r.body.isNotBlank() && r.body != r.title) {
            if (Markdown.isFormatted(r.body)) {
                // Formatted note: small indicator + one-line preview only.
                Text("Formatted note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(Markdown.preview(r.body), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(r.body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun RecurringTab(
    state: AppState,
    onEdit: (Series) -> Unit,
    onPause: (Series, Boolean) -> Unit,
    onDelete: (Series) -> Unit,
) {
    if (state.series.isEmpty()) {
        Text("No recurring reminders. Create one with New reminder and pick a repeat.")
        return
    }
    LazyColumn {
        items(state.series, key = { it.id }) { s ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall)
                    Switch(checked = !s.paused, onCheckedChange = { onPause(s, !it) })
                }
                Text(
                    s.ruleSummary.ifBlank { Views.ruleSummary(s.rule) },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    if (s.paused) "Paused" else "Next: ${fmt(s.nextFireAtMs)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row {
                    TextButton(onClick = { onEdit(s) }) { Text("Edit") }
                    TextButton(onClick = { onDelete(s) }) { Text("Delete series") }
                }
            }
        }
    }
}

@Composable
fun PlacesTab(
    state: AppState,
    hasPermission: Boolean,
    hasBackground: Boolean,
    locationStatusText: String,
    onGrant: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Place) -> Unit,
    onDelete: (Place) -> Unit,
) {
    Column {
        // The current permission state is ALWAYS shown in plain words,
        // granted or not, so this tab can never look dead: the status
        // line states exactly which leg is missing, and the Grant
        // button below always opens a prompt, an explanation, or the
        // system settings screen.
        Text(locationStatusText, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        if (!hasPermission || !hasBackground) {
            Text(
                "Location reminders need location access, including background (\"Allow all the time\"), so crossings fire while the app is closed.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onGrant) { Text("Grant location permission") }
            Spacer(Modifier.height(8.dp))
        }
        if (state.places.isEmpty()) {
            Text("No saved places yet.")
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(state.places, key = { it.id }) { p ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${p.address.ifBlank { "${p.lat}, ${p.lng}" }} · radius ${p.radiusM} m",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row {
                            TextButton(onClick = { onEdit(p) }) { Text("Edit") }
                            TextButton(onClick = { onDelete(p) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add place") }
    }
}

@Composable
fun ReminderDetail(
    reminder: Reminder,
    placeName: String?,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onReopen: () -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(reminder.title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (reminder.body.isNotBlank()) {
                    if (Markdown.isFormatted(reminder.body)) MarkdownText(reminder.body)
                    else Text(reminder.body)
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    when {
                        reminder.triggerType == "location" ->
                            "${if (reminder.direction == "leave") "Leave" else "Arrive at"} ${placeName ?: "?"} · ${reminder.status}"
                        reminder.isDone -> "Done ${fmt(reminder.doneAtMs)}"
                        reminder.isActive -> "Fired ${fmt(reminder.firedAtMs)}. Active until Done."
                        else -> "Fires ${fmt(reminder.fireAtMs)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Column {
                if (!reminder.isDone) {
                    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Mark as Done") }
                    if (reminder.triggerType == "time") {
                        OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth()) { Text("Snooze...") }
                    }
                    if (reminder.seriesId != null && reminder.isPending) {
                        OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Skip this occurrence") }
                    }
                    OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                        Text(if (reminder.seriesId != null) "Edit series" else "Edit")
                    }
                    OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) { Text("Delete") }
                } else {
                    Button(onClick = onReopen, modifier = Modifier.fillMaxWidth()) { Text("Reopen") }
                }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
            }
        },
    )
}

@Composable
fun SnoozeDialog(reminder: Reminder, onClose: () -> Unit, onPick: (Int) -> Unit) {
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Snooze \"${reminder.title}\"") },
        text = {
            Column {
                listOf(20 to "20 minutes", 60 to "1 hour", 240 to "4 hours", 720 to "12 hours")
                    .forEach { (mins, label) ->
                        OutlinedButton(onClick = { onPick(mins) }, modifier = Modifier.fillMaxWidth()) {
                            Text(label)
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it.filter(Char::isDigit) },
                    label = { Text("Custom minutes") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { custom.toIntOrNull()?.let(onPick) },
                enabled = custom.toIntOrNull() != null,
            ) { Text("Snooze custom") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Repeat-rule editor state shared by the create form and the series form. */
class RuleState(freqInit: String = "none") {
    var freq by mutableStateOf(freqInit)
    var time by mutableStateOf("09:00")
    var weekdays by mutableStateOf(setOf<Int>())
    var monthDay by mutableStateOf("1")
    var intervalN by mutableStateOf("1")
    var intervalUnit by mutableStateOf("hours")
    var endType by mutableStateOf("never")
    var endCount by mutableStateOf("5")
    var endAtMs by mutableLongStateOf(0L)

    fun toRule(startAtMs: Long): JSONObject {
        val rule = JSONObject().put("freq", freq).put("start_at_ms", startAtMs)
        when (freq) {
            "daily", "weekly", "monthly" -> rule.put("time", time)
        }
        if (freq == "weekly") rule.put("weekdays", JSONArray(weekdays.sorted()))
        if (freq == "monthly") rule.put("month_day", monthDay.toIntOrNull() ?: 1)
        if (freq == "interval") {
            rule.put("interval_n", intervalN.toIntOrNull() ?: 1)
            rule.put("interval_unit", intervalUnit)
        }
        val end = JSONObject().put("type", endType)
        if (endType == "count") end.put("count", endCount.toIntOrNull() ?: 1)
        if (endType == "date") end.put("end_at_ms", endAtMs)
        rule.put("end", end)
        return rule
    }

    companion object {
        fun from(rule: JSONObject): RuleState {
            val s = RuleState(rule.optString("freq", "daily"))
            s.time = rule.optString("time", "09:00")
            val days = rule.optJSONArray("weekdays")
            s.weekdays = (0 until (days?.length() ?: 0)).map { days!!.optInt(it) }.toSet()
            s.monthDay = rule.optInt("month_day", 1).toString()
            s.intervalN = rule.optInt("interval_n", 1).toString()
            s.intervalUnit = rule.optString("interval_unit", "hours")
            val end = rule.optJSONObject("end")
            s.endType = end?.optString("type", "never") ?: "never"
            s.endCount = (end?.optInt("count", 5) ?: 5).toString()
            s.endAtMs = end?.optLong("end_at_ms", 0L) ?: 0L
            return s
        }
    }
}

@Composable
fun RuleFields(state: RuleState, includeNone: Boolean) {
    val ctx = LocalContext.current
    val freqs = (if (includeNone) listOf("none") else emptyList()) +
        listOf("daily", "weekly", "monthly", "interval")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        freqs.forEach { f ->
            FilterChip(
                selected = state.freq == f, onClick = { state.freq = f },
                label = { Text(if (f == "none") "No repeat" else if (f == "interval") "Every N" else f.replaceFirstChar { it.uppercase() }) },
            )
        }
    }
    if (state.freq in listOf("daily", "weekly", "monthly")) {
        OutlinedButton(onClick = {
            val parts = state.time.split(":")
            TimePickerDialog(ctx, { _, h, m -> state.time = "%02d:%02d".format(h, m) },
                parts.getOrNull(0)?.toIntOrNull() ?: 9, parts.getOrNull(1)?.toIntOrNull() ?: 0, false).show()
        }, modifier = Modifier.fillMaxWidth()) { Text("Time of day: ${state.time}") }
    }
    if (state.freq == "weekly") {
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            names.forEachIndexed { i, n ->
                FilterChip(
                    selected = i in state.weekdays,
                    onClick = { state.weekdays = if (i in state.weekdays) state.weekdays - i else state.weekdays + i },
                    label = { Text(n) },
                )
            }
        }
    }
    if (state.freq == "monthly") {
        OutlinedTextField(state.monthDay, { state.monthDay = it.filter(Char::isDigit) },
            label = { Text("Day of month (clamped to last day)") }, modifier = Modifier.fillMaxWidth())
    }
    if (state.freq == "interval") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(state.intervalN, { state.intervalN = it.filter(Char::isDigit) },
                label = { Text("Every N") }, modifier = Modifier.weight(1f))
            listOf("hours", "days").forEach { u ->
                FilterChip(selected = state.intervalUnit == u, onClick = { state.intervalUnit = u },
                    label = { Text(u) })
            }
        }
    }
    if (state.freq != "none") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("never", "count", "date").forEach { e ->
                FilterChip(selected = state.endType == e, onClick = { state.endType = e },
                    label = { Text(if (e == "never") "Never ends" else if (e == "count") "After N times" else "Ends on date") })
            }
        }
        if (state.endType == "count") {
            OutlinedTextField(state.endCount, { state.endCount = it.filter(Char::isDigit) },
                label = { Text("Number of firings") }, modifier = Modifier.fillMaxWidth())
        }
        if (state.endType == "date") {
            OutlinedButton(onClick = {
                val c = Calendar.getInstance()
                DatePickerDialog(ctx, { _, y, mo, d ->
                    val cal = Calendar.getInstance().apply { set(y, mo, d, 23, 59, 0) }
                    state.endAtMs = cal.timeInMillis
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.endAtMs == 0L) "Pick end date" else "Ends ${fmt(state.endAtMs)}")
            }
        }
    }
}

@Composable
fun ReminderForm(
    initial: Reminder?,
    places: List<Place>,
    onClose: () -> Unit,
    onSaveReminder: (Reminder, Boolean) -> Unit,
    onSaveSeries: (Series) -> Unit,
) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var body by remember { mutableStateOf(initial?.body ?: "") }
    var trigger by remember { mutableStateOf(initial?.triggerType ?: "time") }
    var fireAtMs by remember { mutableLongStateOf(initial?.fireAtMs ?: (System.currentTimeMillis() + 3600_000)) }
    var placeId by remember { mutableStateOf(initial?.placeId ?: places.firstOrNull()?.id) }
    var direction by remember { mutableStateOf(initial?.direction ?: "arrive") }
    val rule = remember { RuleState(if (initial == null) "none" else "none") }
    val isNew = initial == null

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (isNew) "New reminder" else "Edit reminder") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text("Note (markdown, optional)") }, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), minLines = 4)
                if (body.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Preview", style = MaterialTheme.typography.titleSmall)
                    MarkdownText(body)
                }
                Spacer(Modifier.height(8.dp))
                if (initial?.seriesId == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("time", "location").forEach { t ->
                            FilterChip(selected = trigger == t, onClick = { trigger = t },
                                label = { Text(if (t == "time") "At a time" else "At a place") })
                        }
                    }
                }
                if (trigger == "time") {
                    Text("Fires: ${fmt(fireAtMs)}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            val c = Calendar.getInstance().apply { timeInMillis = fireAtMs }
                            DatePickerDialog(ctx, { _, y, mo, d ->
                                val cal = Calendar.getInstance().apply { timeInMillis = fireAtMs; set(y, mo, d) }
                                fireAtMs = cal.timeInMillis
                            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                        }) { Text("Date") }
                        OutlinedButton(onClick = {
                            val c = Calendar.getInstance().apply { timeInMillis = fireAtMs }
                            TimePickerDialog(ctx, { _, h, m ->
                                val cal = Calendar.getInstance().apply { timeInMillis = fireAtMs; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
                                fireAtMs = cal.timeInMillis
                            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
                        }) { Text("Time") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { fireAtMs = System.currentTimeMillis() + 60_000 }) { Text("In 1 min") }
                        TextButton(onClick = { fireAtMs = System.currentTimeMillis() + 3600_000 }) { Text("In 1 hour") }
                    }
                    if (isNew) {
                        Spacer(Modifier.height(6.dp))
                        Text("Repeat", style = MaterialTheme.typography.titleSmall)
                        RuleFields(rule, includeNone = true)
                    }
                } else {
                    if (places.isEmpty()) {
                        Text("No saved places yet. Add one in the Places tab first.")
                    } else {
                        places.forEach { p ->
                            FilterChip(selected = placeId == p.id, onClick = { placeId = p.id },
                                label = { Text(p.name) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("arrive", "leave").forEach { d ->
                                FilterChip(selected = direction == d, onClick = { direction = d },
                                    label = { Text(if (d == "arrive") "When I arrive" else "When I leave") })
                            }
                        }
                        Text(
                            "One time only. It fires on your next real crossing, not if you are already there.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && (trigger == "time" || placeId != null),
                onClick = {
                    if (trigger == "time" && isNew && rule.freq != "none") {
                        val startAt = if (rule.freq == "interval") fireAtMs else fireMillisForRule(rule, fireAtMs)
                        onSaveSeries(
                            Series(
                                id = SyncEngine.tempId(), title = title, body = body,
                                rule = rule.toRule(startAt), paused = false,
                            ),
                        )
                    } else {
                        onSaveReminder(
                            Reminder(
                                id = initial?.id ?: SyncEngine.tempId(),
                                title = title, body = body,
                                status = initial?.status ?: "pending",
                                triggerType = trigger,
                                fireAtMs = if (trigger == "time") fireAtMs else null,
                                placeId = if (trigger == "location") placeId else null,
                                direction = if (trigger == "location") direction else null,
                                firedAtMs = initial?.firedAtMs, doneAtMs = initial?.doneAtMs,
                            ),
                            isNew,
                        )
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

private fun fireMillisForRule(rule: RuleState, pickedMs: Long): Long {
    // Calendar series anchor: the picked date at the rule's time of day.
    val parts = rule.time.split(":")
    val c = Calendar.getInstance().apply {
        timeInMillis = pickedMs
        set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 9)
        set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 0)
        set(Calendar.SECOND, 0)
    }
    return c.timeInMillis
}

@Composable
fun SeriesForm(initial: Series, onClose: () -> Unit, onSave: (Series) -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var body by remember { mutableStateOf(initial.body) }
    val rule = remember { RuleState.from(initial.rule) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Edit series") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text("Note (markdown, optional)") }, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), minLines = 4)
                if (body.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Preview", style = MaterialTheme.typography.titleSmall)
                    MarkdownText(body)
                }
                Spacer(Modifier.height(6.dp))
                RuleFields(rule, includeNone = false)
                Text(
                    "Edits apply to the whole series. A single occurrence can only be marked Done, snoozed, or skipped.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val startAt = initial.rule.optLong("start_at_ms", System.currentTimeMillis())
                onSave(initial.copy(title = title, body = body, rule = rule.toRule(startAt)))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
fun PlaceForm(
    initial: Place?,
    onClose: () -> Unit,
    onSave: (Place, Boolean) -> Unit,
    requestLocationPermission: () -> Unit,
) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var lat by remember { mutableStateOf(initial?.lat?.toString() ?: "") }
    var lng by remember { mutableStateOf(initial?.lng?.toString() ?: "") }
    var radius by remember { mutableStateOf((initial?.radiusM ?: 200).toString()) }
    val scope = remember { CoroutineScope(Dispatchers.Main) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (initial == null) "Add place" else "Edit place") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name (e.g. Home)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(lat, { lat = it }, label = { Text("Latitude") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(lng, { lng = it }, label = { Text("Longitude") }, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(radius, { radius = it.filter(Char::isDigit) },
                    label = { Text("Radius in meters") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            val found = runCatching {
                                @Suppress("DEPRECATION")
                                Geocoder(ctx, Locale.US).getFromLocationName(address, 1)?.firstOrNull()
                            }.getOrNull()
                            withContext(Dispatchers.Main) {
                                if (found != null) {
                                    lat = found.latitude.toString()
                                    lng = found.longitude.toString()
                                } else {
                                    Toast.makeText(ctx, "Could not find that address", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }) { Text("Find from address") }
                    OutlinedButton(onClick = {
                        if (!GeofenceManager.hasLocationPermission(ctx)) {
                            requestLocationPermission()
                        } else {
                            scope.launch(Dispatchers.IO) {
                                runCatching {
                                    com.google.android.gms.location.LocationServices
                                        .getFusedLocationProviderClient(ctx).lastLocation
                                        .addOnSuccessListener { loc ->
                                            if (loc != null) {
                                                lat = loc.latitude.toString()
                                                lng = loc.longitude.toString()
                                            }
                                        }
                                }
                            }
                        }
                    }) { Text("Use current location") }
                }
            }
        },
        confirmButton = {
            val la = lat.toDoubleOrNull()
            val lo = lng.toDoubleOrNull()
            TextButton(
                enabled = name.isNotBlank() && la != null && lo != null,
                onClick = {
                    onSave(
                        Place(
                            id = initial?.id ?: "local-place-${java.util.UUID.randomUUID()}",
                            name = name, lat = la!!, lng = lo!!,
                            radiusM = radius.toIntOrNull() ?: 200, address = address,
                        ),
                        initial == null,
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Settings: the API configuration. The base URL and token are entered
 *  once here and stored only on this device (LocalStore); the build
 *  bakes neither. Until both are set, every request reports the
 *  offline status and the app runs on its cached list. Saving applies
 *  the values immediately and kicks a sync. Test connection probes
 *  the values as typed, before saving, and shows the raw result. */
@Composable
fun SettingsTab(pendingImportUri: String? = null, onImported: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf(LocalStore.apiBase(ctx) ?: "") }
    var token by remember { mutableStateOf(LocalStore.apiToken(ctx) ?: "") }
    var saved by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ImportSection(pendingUri = pendingImportUri, onImported = onImported)
        Spacer(Modifier.height(16.dp))
        Text("API configuration", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "The app syncs with a reminders API server. Enter its base URL " +
                "and the API token; both are stored only on this device. " +
                "Until they are set, the app works offline with the cached list. " +
                "Test connection checks the values as typed, before saving.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = base,
            onValueChange = { base = it; saved = false; testResult = null },
            label = { Text("API base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; saved = false; testResult = null },
            label = { Text("API token") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                LocalStore.saveApiConfig(ctx, base, token)
                ApiClient.configure(ctx)
                saved = true
                scope.launch(Dispatchers.IO) {
                    SyncEngine.flush(ctx)
                    SyncEngine.refresh(ctx)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save") }
        if (saved) {
            Spacer(Modifier.height(8.dp))
            Text("Saved.", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                testing = true
                testResult = null
                scope.launch {
                    testResult = ConnectionTest.reminders(base, token)
                    testing = false
                }
            },
            enabled = !testing,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (testing) "Testing..." else "Test connection") }
        testResult?.let { result ->
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    result,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

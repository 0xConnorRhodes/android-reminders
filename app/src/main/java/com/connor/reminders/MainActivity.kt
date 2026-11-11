package com.connor.reminders

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.UnifiedPush
import java.text.DateFormat
import java.util.Date
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("")
    private var received by mutableStateOf<List<ReminderItem>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // UnifiedPush registration is idempotent; re-ship the saved endpoint
        // on every open so a registration that raced server deployment heals.
        PushRegistrar.register(this)
        CoroutineScope(Dispatchers.IO).launch { PushRegistrar.shipSavedEndpoint(this@MainActivity) }
        refresh()
        setContent { MaterialTheme { RemindersScreen(status, received, ::onReregister, ::onTest) } }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val hasDistributor = UnifiedPush.getDistributors(this).isNotEmpty()
        val endpoint = ReminderStore.endpoint(this)
        status = when {
            !hasDistributor -> "No UnifiedPush distributor found. Install the ntfy app, then reopen Reminders."
            endpoint == null -> "Not registered yet. Waiting for the distributor to hand out an endpoint."
            ReminderStore.isRegistered(this) -> "Registered: reminders will arrive as notifications."
            else -> "Endpoint saved, registration not confirmed yet. It retries on every open."
        }
        received = ReminderStore.items(this)
    }

    private fun onReregister() {
        PushRegistrar.register(this)
        CoroutineScope(Dispatchers.IO).launch {
            PushRegistrar.shipSavedEndpoint(this@MainActivity)
            launch(Dispatchers.Main) { refresh() }
        }
    }

    private fun onTest() {
        val item = ReminderItem(
            id = UUID.randomUUID().toString(),
            title = "Test reminder",
            body = "This is a local test notification from the Reminders app.",
            receivedAtMs = System.currentTimeMillis(),
        )
        ReminderStore.addItem(this, item)
        Notifier.post(this, item)
        refresh()
    }
}

@Composable
fun RemindersScreen(
    status: String,
    received: List<ReminderItem>,
    onReregister: () -> Unit,
    onTest: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Reminders", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(status)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onReregister) { Text("Re-register") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onTest) { Text("Test local notification") }
        Spacer(Modifier.height(16.dp))
        Text("Received reminders", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (received.isEmpty()) {
            Text("No reminders received yet.")
        } else {
            LazyColumn {
                items(received, key = { it.id + it.receivedAtMs }) { item ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        if (item.body.isNotBlank() && item.body != item.title) Text(item.body)
                        Text(
                            DateFormat.getDateTimeInstance().format(Date(item.receivedAtMs)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

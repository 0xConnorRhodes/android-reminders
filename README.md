# Reminders

Connor's custom reminders app. Reminders are created through the API
(`POST /reminders` on api.example.com); the backend scheduler fans the
reminder out over UnifiedPush (ntfy app as distributor) when it fires, and
this app posts it as a high-importance notification. Built to fix reminders
getting buried in a chat thread.

- Registration follows the clock/door pattern: the endpoint is persisted in
  SharedPreferences the moment `onNewEndpoint` fires, and re-shipped to
  `POST /reminders/push/register` on every app open.
- No foreground service, no persistent notification.
- Received reminders are persisted locally and listed in the app.

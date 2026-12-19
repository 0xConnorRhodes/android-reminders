package com.connor.reminders

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The settings bundle: parse (format, app-id rejection, scalar
 * coercion), apply through the same store the settings page uses,
 * and the field-to-section map the summary and the post-import probe
 * are driven from.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsImportTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun bundle(fields: String, appId: String = SettingsImport.APP_ID) = """
        {"appId": "$appId", "formatVersion": 1, "fields": {$fields}}
    """.trimIndent()

    @Test
    fun parseValidBundle() {
        val parsed = SettingsImport.parse(
            bundle("\"apiBaseUrl\": \"https://api.example.com\", \"apiToken\": \"tok-1\"")
        )
        assertEquals(SettingsImport.APP_ID, parsed.appId)
        assertEquals(1, parsed.formatVersion)
        assertEquals("https://api.example.com", parsed.fields["apiBaseUrl"])
        assertEquals("tok-1", parsed.fields["apiToken"])
    }

    @Test
    fun wrongAppIsRejectedByName() {
        try {
            SettingsImport.parse(
                bundle("\"apiBaseUrl\": \"x\"", appId = "com.connor.notes")
            )
            fail("expected WrongAppException")
        } catch (e: WrongAppException) {
            assertEquals("com.connor.notes", e.bundleAppId)
            assertTrue(e.message!!.contains("com.connor.notes"))
        }
    }

    @Test
    fun malformedAndUnversionedFilesAreRefused() {
        for (text in listOf(
            "not json at all",
            "{\"fields\": {}}",
            "{\"appId\": \"${SettingsImport.APP_ID}\"}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 2, \"fields\": {}}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 1}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 1, " +
                "\"fields\": {\"apiToken\": [1, 2]}}",
        )) {
            try {
                SettingsImport.parse(text)
                fail("expected InvalidBundleException for: $text")
            } catch (expected: InvalidBundleException) {
                // one of the six malformed shapes above
            } catch (wrong: WrongAppException) {
                fail("wrong-app rejection must not fire for: $text")
            }
        }
    }

    @Test
    fun scalarCoercion() {
        val parsed = SettingsImport.parse(bundle("\"futureFlag\": true, \"futureCount\": 3"))
        assertEquals("true", parsed.fields["futureFlag"])
        assertEquals("3", parsed.fields["futureCount"])
    }

    @Test
    fun applyWritesTheSameStoreTheSettingsPageUsesAndConfiguresTheClient() {
        val parsed = SettingsImport.parse(
            bundle("\"apiBaseUrl\": \"https://api.example.com\", \"apiToken\": \"tok-1\"")
        )
        val applied = SettingsImport.apply(parsed, context)
        assertEquals(listOf("apiBaseUrl", "apiToken"), applied)
        assertEquals("https://api.example.com", LocalStore.apiBase(context))
        assertEquals("tok-1", LocalStore.apiToken(context))
        assertTrue(LocalStore.isConfigured(context))
        assertTrue(ApiClient.isConfigured())
    }

    @Test
    fun unknownFieldsAreSkippedAndReported() {
        val parsed = SettingsImport.parse(
            bundle("\"apiToken\": \"tok-1\", \"futureField\": \"ignored\"")
        )
        val applied = SettingsImport.apply(parsed, context)
        assertEquals(listOf("apiToken"), applied)
        assertEquals("tok-1", LocalStore.apiToken(context))
    }

    @Test
    fun fieldSectionsCoverEveryKnownField() {
        assertEquals(
            setOf("apiBaseUrl", "apiToken"),
            SettingsImport.FIELD_SECTIONS.keys,
        )
        assertEquals(
            setOf("API configuration"),
            SettingsImport.FIELD_SECTIONS.values.toSet(),
        )
    }
}

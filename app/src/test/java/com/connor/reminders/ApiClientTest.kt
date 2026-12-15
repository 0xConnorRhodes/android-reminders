package com.connor.reminders

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The offline contract: unconfigured or unreachable both report
 *  status 0, which the sync engine already treats as "never landed". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ApiClientTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun unconfiguredRequestsReportOffline() {
        LocalStore.saveApiConfig(ctx, "", "")
        ApiClient.configure(ctx)
        assertTrue(!ApiClient.isConfigured())
        assertEquals(0, ApiClient.getState().first)
    }

    @Test
    fun unreachableServerReportsOffline() {
        LocalStore.saveApiConfig(ctx, "http://127.0.0.1:1", "token")
        ApiClient.configure(ctx)
        assertTrue(ApiClient.isConfigured())
        assertEquals(0, ApiClient.getState().first)
    }
}

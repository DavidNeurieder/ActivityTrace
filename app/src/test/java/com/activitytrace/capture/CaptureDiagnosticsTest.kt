package com.activitytrace.capture

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class CaptureDiagnosticsTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `content types map to their capture source`() {
        assertEquals(
            CaptureDiagnostics.Source.NOTIFICATION,
            CaptureDiagnostics.sourceForContentType("notification"),
        )
        assertEquals(
            CaptureDiagnostics.Source.SCREEN,
            CaptureDiagnostics.sourceForContentType("screen"),
        )
        assertEquals(
            CaptureDiagnostics.Source.SCREEN,
            CaptureDiagnostics.sourceForContentType("toast"),
        )
        assertEquals(
            CaptureDiagnostics.Source.FILE_INDEX,
            CaptureDiagnostics.sourceForContentType("page"),
        )
        assertNull(CaptureDiagnostics.sourceForContentType("unknown"))
    }

    @Test
    fun `last capture is stored per source`() {
        context.getSharedPreferences(CaptureControl.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        CaptureDiagnostics.record(context, CaptureDiagnostics.Source.NOTIFICATION, at = 100L)
        CaptureDiagnostics.record(context, CaptureDiagnostics.Source.SCREEN, at = 200L)

        assertEquals(
            100L,
            CaptureDiagnostics.lastCapture(context, CaptureDiagnostics.Source.NOTIFICATION),
        )
        assertEquals(
            200L,
            CaptureDiagnostics.lastCapture(context, CaptureDiagnostics.Source.SCREEN),
        )
        assertEquals(
            0L,
            CaptureDiagnostics.lastCapture(context, CaptureDiagnostics.Source.FILE_INDEX),
        )
    }
}

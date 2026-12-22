package com.activitytrace.capture

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class CaptureControlTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `pause defaults to false`() {
        context.getSharedPreferences(CaptureControl.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        assertFalse(CaptureControl.isPaused(context))
    }

    @Test
    fun `setPaused persists state`() {
        CaptureControl.setPaused(context, true)
        assertTrue(CaptureControl.isPaused(context))

        CaptureControl.setPaused(context, false)
        assertFalse(CaptureControl.isPaused(context))
    }
}

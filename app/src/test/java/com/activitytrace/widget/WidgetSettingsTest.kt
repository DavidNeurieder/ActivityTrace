package com.activitytrace.widget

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
class WidgetSettingsTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `previews are hidden by default and can be enabled`() {
        context.getSharedPreferences("activity_trace", Context.MODE_PRIVATE)
            .edit().clear().commit()
        assertFalse(WidgetSettings.showPreviews(context))

        WidgetSettings.setShowPreviews(context, true)

        assertTrue(WidgetSettings.showPreviews(context))
    }
}

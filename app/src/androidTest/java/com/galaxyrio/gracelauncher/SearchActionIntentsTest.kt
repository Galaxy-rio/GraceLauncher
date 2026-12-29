package com.galaxyrio.gracelauncher

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.provider.AlarmClock
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.SearchTools
import com.galaxyrio.gracelauncher.platform.SearchLauncher
import com.galaxyrio.gracelauncher.ui.search.openTool
import org.junit.Assert.*
import org.junit.Test

/** Exercise Android URI encoding and action payloads without leaving the test process. */
class SearchActionIntentsTest {
    private val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        var last = Intent()
        var unavailable = false
        override fun startActivity(intent: Intent) {
            if (unavailable) throw ActivityNotFoundException()
            last = intent
        }
    }

    @Test fun contactActionsPopulateTheDialerAndMessageEditor() {
        val number = "+86 123 4567 8901"
        assertTrue(SearchLauncher.dial(context, number))
        assertEquals(Intent.ACTION_DIAL, context.last.action)
        assertEquals("tel", context.last.data?.scheme)
        assertEquals(number, context.last.data?.schemeSpecificPart)
        assertTrue(SearchLauncher.sms(context, number))
        assertEquals(Intent.ACTION_SENDTO, context.last.action)
        assertEquals("smsto", context.last.data?.scheme)
        assertEquals(number, context.last.data?.schemeSpecificPart)
    }

    @Test fun emailAndWebsiteOpenOnlyTheirExpectedHandlers() {
        val email = "grace+mail@example.org"
        assertTrue(context.openTool(checkNotNull(SearchTools.quickAction(email))))
        assertEquals(Intent.ACTION_SENDTO, context.last.action)
        assertEquals("mailto", context.last.data?.scheme)
        assertEquals(email, context.last.data?.schemeSpecificPart)
        assertTrue(context.openTool(checkNotNull(SearchTools.quickAction("example.org/page?q=ok"))))
        assertEquals(Intent.ACTION_VIEW, context.last.action)
        assertTrue(context.last.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertEquals("https://example.org/page?q=ok", context.last.dataString)
    }

    @Test fun clockReceivesLocalTimeAndTimerSecondsAndShowsItsUi() {
        assertTrue(context.openTool(checkNotNull(SearchTools.quickAction("下午3点半"))))
        assertEquals(AlarmClock.ACTION_SET_ALARM, context.last.action)
        assertEquals(15, context.last.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(30, context.last.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
        assertFalse(context.last.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
        assertTrue(context.openTool(checkNotNull(SearchTools.quickAction("15 min"))))
        assertEquals(AlarmClock.ACTION_SET_TIMER, context.last.action)
        assertEquals(900, context.last.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))
        assertFalse(context.last.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
    }

    @Test fun missingHandlersAndBlankNumbersAreRecoverable() {
        assertFalse(SearchLauncher.dial(context, " "))
        assertFalse(SearchLauncher.sms(context, ""))
        context.unavailable = true
        assertFalse(SearchLauncher.dial(context, "+123456789"))
        assertFalse(SearchLauncher.sms(context, "+123456789"))
        assertFalse(context.openTool(checkNotNull(SearchTools.quickAction("8:30"))))
        assertFalse(context.openTool(checkNotNull(SearchTools.quickAction("hello@example.org"))))
    }
}

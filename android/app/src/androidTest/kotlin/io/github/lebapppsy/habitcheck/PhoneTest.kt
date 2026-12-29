package io.github.lebapppsy.habitcheck

import android.app.job.JobScheduler
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.ListView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** What only a phone or an emulator can check. It changes habits and forgets the connection, so do not run it on a phone in use. */
class PhoneTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before @After fun forget() = PhoneVault(context).write(null)

    @Test
    fun remembersTheConnectionEncrypted() {
        assertNull(PhoneVault(context).read())
        PhoneVault(context).write(Account("me/data", "github_pat_secret"))
        assertEquals(Account("me/data", "github_pat_secret"), PhoneVault(context).read())
        assertFalse(File(context.dataDir, "shared_prefs/account.xml").readText().contains("secret"))
    }

    @Test
    fun plansTheSync() {
        SyncService.regularly(context)
        SyncService.soon(context)
        assertNotNull(context.getSystemService(JobScheduler::class.java).getPendingJob(2))
    }

    @Test
    fun placesAWidgetForOneHabit() {
        val phone = InstrumentationRegistry.getInstrumentation()
        // Lets this app place widgets like a Home screen. Reading waits until the command is done.
        val grant = phone.uiAutomation.executeShellCommand("appwidget grantbind --package ${context.packageName} --user 0")
        ParcelFileDescriptor.AutoCloseInputStream(grant).use { it.readBytes() }
        val store = context.app.store
        store.commit(store.text, Habits.serialize(listOf(Habit("a", "Fajr", today()), Habit("b", "Asr", today()))))
        val manager = AppWidgetManager.getInstance(context)
        val host = AppWidgetHost(context, 1)
        val id = host.allocateAppWidgetId()
        try {
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, HabitWidgetProvider::class.java)))
            val choose = Intent().setComponent(manager.getAppWidgetInfo(id).configure)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = phone.startActivitySync(choose)
            phone.runOnMainSync {
                val list = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ListView
                list.performItemClick(null, 1, 1)
                val view = HabitWidgetProvider.draw(context, id, manager.getAppWidgetOptions(id)).apply(context, null)
                assertEquals("Asr: no today", view.contentDescription)
                view.performClick()
            }
            Thread.sleep(3000)
            assertEquals(setOf(today()), store.habits!!.single { it.id == "b" }.yes)
        } finally {
            host.deleteAppWidgetId(id)
        }
    }
}

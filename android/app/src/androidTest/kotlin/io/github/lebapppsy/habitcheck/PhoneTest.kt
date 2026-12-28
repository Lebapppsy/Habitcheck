package io.github.lebapppsy.habitcheck

import android.app.job.JobScheduler
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File

/** What only a phone or an emulator can check. It forgets a saved connection, so do not run it on a phone in use. */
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
}

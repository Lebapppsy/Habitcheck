package io.github.lebapppsy.habitcheck

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Keeps the phone and GitHub equal. The phone's copy is always saved first, and
 * nothing on GitHub is overwritten blindly: a save names the version it replaces,
 * and when GitHub holds a newer one, the two are combined.
 */
class Sync(private val store: Store, private val api: String = GitHub.API) {
    private val turn = ReentrantLock()

    /** Returns false when it is worth trying again a little later. */
    fun run(check: Boolean): Boolean = turn.withLock {
        val who = store.account ?: return true
        val github = GitHub(who, api)
        try {
            var look = check || store.base == null
            for (attempt in 1..5) {
                if (look) {
                    val remote = github.read()
                    val current = if (remote == null) store.receiveNothing(who) else store.receive(who, remote.sha, remote.text)
                    if (!current) return true
                    look = false
                }
                if (!store.unsaved) break
                val text = store.text
                val sha = store.base?.sha
                store.sending(text)
                val saved = github.write(text, sha, "Update habits, ${LocalDateTime.now().format(MINUTE)}")
                if (saved == null) look = true
                else if (!store.arrived(who, saved, text)) return true
            }
            if (store.account == who) store.report("", false)
            return !store.unsaved
        } catch (e: SyncProblem) {
            if (store.account == who) store.report(e.message.orEmpty(), e.offline)
            return !e.retry
        } catch (_: Exception) {
            if (store.account == who) store.report("The phone could not store the habits. It may be full.", false)
            return false
        }
    }

    fun connect(who: Account) {
        GitHub(who, api).check()
        store.connect(who)
    }

    private companion object {
        val MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    }
}

/** Runs the sync when the app is closed: after a tap on the widget, and every so often. */
class SyncService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val tap = params.jobId == SOON
        if (tap) collecting = true
        thread {
            // Several taps in a row go to GitHub as one save, so the radio is used once.
            if (tap) Thread.sleep(COLLECT)
            collecting = false
            // After a tap, saving is enough. It fetches other changes only if there are any.
            val done = app.sync.run(check = !tap)
            app.changed()
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val SOON = 1
        private const val REGULAR = 2
        private const val COLLECT = 4000L
        private const val EVERY = 3 * 60 * 60_000L

        /** A sync is about to start and will include whatever is saved until then. */
        @Volatile private var collecting = false

        private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, SyncService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)

        /** As soon as there is a connection, even if the app or the phone is restarted before. */
        fun soon(context: Context) {
            if (collecting) return
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (Build.VERSION.SDK_INT >= 31 &&
                jobs.schedule(job(context, SOON).setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
            ) return
            jobs.schedule(job(context, SOON).setPersisted(true).build())
        }

        /**
         * Fetches what other devices changed. Rarely, to save battery: opening the
         * app fetches it at once, and a save never overwrites something newer.
         */
        fun regularly(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(REGULAR)?.intervalMillis != EVERY)
                jobs.schedule(job(context, REGULAR).setPeriodic(EVERY).setRequiresBatteryNotLow(true).setPersisted(true).build())
        }
    }
}

package io.github.lebapppsy.habitcheck

import android.app.Application
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

class App : Application() {
    lateinit var store: Store
        private set
    lateinit var sync: Sync
        private set
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        sync = Sync(store)
        SyncService.regularly(this)
        // Planned again at every start, in case the phone dropped it.
        ClockReceiver.atMidnight(this)
    }

    private var shown: Any? = null

    /** Shows the current habits everywhere: on the widgets and in the open app. */
    fun changed() {
        // Redrawing the widgets for nothing would cost battery, for example at every sync.
        val now = listOf(today(), store.text, store.needsAttention)
        if (now != shown) WidgetProvider.refresh(this)
        shown = now
        listeners.forEach { it() }
    }
}

val Context.app get() = applicationContext as App

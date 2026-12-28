package io.github.lebapppsy.habitcheck

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

/** One row of buttons, one per habit: green is yes, red is no, a tap changes today's answer. */
class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ClockReceiver.atMidnight(context)
        for (id in ids) manager.updateAppWidget(id, draw(context, manager.getAppWidgetOptions(id)))
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        manager.updateAppWidget(id, draw(context, options))

    companion object {
        const val MOST = 8

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in manager.getAppWidgetIds(ComponentName(context, WidgetProvider::class.java)))
                manager.updateAppWidget(id, draw(context, manager.getAppWidgetOptions(id)))
        }

        fun draw(context: Context, options: Bundle): RemoteViews {
            val store = context.app.store
            val now = today()
            val habits = store.habits.orEmpty().filter { it.start <= now }.take(MOST)
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.removeAllViews(R.id.row)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
            )
            if (habits.isEmpty()) {
                views.addView(R.id.row, RemoteViews(context.packageName, R.layout.widget_empty))
                views.setOnClickPendingIntent(R.id.row, open)
                return views
            }
            // On a very low row there is only room for the names.
            val low = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).let { it in 1..47 }
            for (h in habits) views.addView(R.id.row, button(context, h, now, low))
            if (store.account != null && store.problem.isNotEmpty() && !store.offline) {
                val warning = RemoteViews(context.packageName, R.layout.widget_warning)
                warning.setOnClickPendingIntent(R.id.warning, open)
                views.addView(R.id.row, warning)
            }
            return views
        }

        private fun button(context: Context, h: Habit, now: Long, low: Boolean): RemoteViews {
            val yes = now in h.yes
            val views = RemoteViews(context.packageName, if (yes) R.layout.widget_yes else R.layout.widget_no)
            val picture = Habits.icon(h)?.let { context.resources.getIdentifier("look_$it", "drawable", context.packageName) } ?: 0
            views.setTextViewText(R.id.name, h.name)
            views.setImageViewResource(R.id.picture, picture)
            views.setViewVisibility(R.id.picture, if (picture == 0) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.top, if (low) View.GONE else View.VISIBLE)
            views.setContentDescription(R.id.button, context.getString(if (yes) R.string.answer_yes else R.string.answer_no, h.name))
            val tap = Intent(context, TapReceiver::class.java)
                .setData(Uri.fromParts("habit", h.id, null))
                .putExtra(TapReceiver.DAY, now)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            views.setOnClickPendingIntent(
                R.id.button,
                PendingIntent.getBroadcast(context, 0, tap, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
            return views
        }
    }
}

/** A tap on a widget button: saved on the phone at once, sent to GitHub right after. */
class TapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        val now = today()
        // The widget still showed yesterday: show the new day instead of guessing.
        val current = intent.getLongExtra(DAY, -1) == now
        val saved = current && runCatching { context.app.store.toggle(id, now) }.isSuccess
        context.app.changed()
        if (saved) SyncService.soon(context)
    }

    companion object {
        const val DAY = "day"
    }
}

/** Starts a fresh day on the widget at midnight, or when the clock is changed. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        atMidnight(context)
        context.app.changed()
    }

    companion object {
        fun atMidnight(context: Context) {
            val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ClockReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
            // Within ten minutes, and without waking the phone: a sleeping one is updated as soon as it wakes up.
            context.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, next + 1000, 10 * 60_000L, intent)
        }
    }
}

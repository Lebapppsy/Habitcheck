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
import android.os.Build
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
            HabitWidgetProvider.refresh(context)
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
            for (h in habits) {
                val layout = if (now in h.yes) R.layout.widget_yes else R.layout.widget_no
                views.addView(R.id.row, button(context, h, now, layout, low))
            }
            if (store.needsAttention) {
                val warning = RemoteViews(context.packageName, R.layout.widget_warning)
                warning.setOnClickPendingIntent(R.id.warning, open)
                views.addView(R.id.row, warning)
            }
            return views
        }

        /** The drawable that belongs to a habit, or 0. */
        fun picture(context: Context, h: Habit): Int =
            Habits.icon(h)?.let { context.resources.getIdentifier("look_$it", "drawable", context.packageName) } ?: 0

        /** Fills in a layout that has the parts of a habit button. */
        fun button(context: Context, h: Habit, now: Long, layout: Int, low: Boolean): RemoteViews {
            val yes = now in h.yes
            val views = RemoteViews(context.packageName, layout)
            val picture = picture(context, h)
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

/** One button for one habit, which is chosen when the widget is placed. */
class HabitWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ClockReceiver.atMidnight(context)
        for (id in ids) manager.updateAppWidget(id, draw(context, id, manager.getAppWidgetOptions(id)))
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        manager.updateAppWidget(id, draw(context, id, options))

    override fun onDeleted(context: Context, ids: IntArray) =
        chosen(context).edit().apply { for (id in ids) remove("$id") }.apply()

    companion object {
        private fun chosen(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

        fun choose(context: Context, id: Int, habit: String) = chosen(context).edit().putString("$id", habit).apply()

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in manager.getAppWidgetIds(ComponentName(context, HabitWidgetProvider::class.java)))
                manager.updateAppWidget(id, draw(context, id, manager.getAppWidgetOptions(id)))
        }

        fun draw(context: Context, id: Int, options: Bundle): RemoteViews {
            val store = context.app.store
            val now = today()
            val habitId = chosen(context).getString("$id", null)
            val habit = store.habits?.find { it.id == habitId && it.start <= now }
            if (habit == null) {
                // Nothing chosen yet, or the habit was deleted.
                val choose = Intent(context, ChooseHabitActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                val views = RemoteViews(context.packageName, R.layout.widget_one_empty)
                views.setOnClickPendingIntent(
                    R.id.button,
                    PendingIntent.getActivity(context, id, choose, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
                return views
            }
            val low = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).let { it in 1..59 }
            val layout = if (now in habit.yes) R.layout.widget_one_yes else R.layout.widget_one_no
            return WidgetProvider.button(context, habit, now, layout, low).apply {
                setViewVisibility(R.id.warning, if (store.needsAttention) View.VISIBLE else View.GONE)
            }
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
        if (!current) WidgetProvider.refresh(context)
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
        WidgetProvider.refresh(context)
        context.app.changed()
    }

    companion object {
        fun atMidnight(context: Context) {
            val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ClockReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
            val alarms = context.getSystemService(AlarmManager::class.java)
            // This wakes the phone for a moment once a night. Anything gentler can be
            // put off by hours while it sleeps, and the widgets then show yesterday.
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
        }
    }
}

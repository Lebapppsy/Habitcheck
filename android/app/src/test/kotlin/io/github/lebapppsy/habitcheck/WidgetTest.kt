package io.github.lebapppsy.habitcheck

import android.appwidget.AppWidgetManager
import android.app.Activity
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val store get() = context.app.store
    private val now = today()

    private fun widget(width: Int, height: Int): ViewGroup {
        return place(width, height, "widget") { WidgetProvider.draw(context, it) } as ViewGroup
    }

    private fun place(width: Int, height: Int, name: String, draw: (Bundle) -> RemoteViews): View {
        val options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height) }
        val frame = FrameLayout(context)
        frame.addView(draw(options).apply(context, frame))
        val scale = context.resources.displayMetrics.density
        val (w, h) = (width * scale).toInt() to (height * scale).toInt()
        frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, w, h)
        // For looking at it: WIDGET_PICTURES=folder ./gradlew testReleaseUnitTest
        System.getenv("WIDGET_PICTURES")?.let { folder ->
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(picture).apply { drawColor(Color.rgb(70, 90, 120)) }.also(frame::draw)
            FileOutputStream(File(folder, "$name-${width}x$height.png")).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return frame.getChildAt(0)
    }

    private fun ViewGroup.answers() = List(childCount) { getChildAt(it).contentDescription.toString().substringAfter(": ") }

    private fun fill() = store.commit(
        store.text,
        Habits.serialize(listOf("Fajr", "Dohr", "Asr", "Maghrib", "ISHI").mapIndexed { i, name -> Habit("h$i", name, now - 5, yes = if (i < 2) setOf(now) else emptySet()) }),
    )

    @Test
    fun `shows five buttons in one row, and a tap changes only that habit`() {
        fill()
        for ((width, height) in listOf(380 to 84, 300 to 56, 250 to 40)) {
            val row = widget(width, height)
            assertEquals(listOf("yes today", "yes today", "no today", "no today", "no today"), row.answers())
            for (i in 0 until 5) {
                val name = row.getChildAt(i).findViewById<TextView>(R.id.name)
                assertEquals("${name.text} is cut off at $width dp", 0, name.layout.getEllipsisCount(0))
            }
        }
        widget(380, 84).getChildAt(3).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("yes today", "yes today", "no today", "yes today", "no today"), widget(380, 84).answers())
        widget(380, 84).getChildAt(0).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("no today", "yes today", "no today", "yes today", "no today"), widget(380, 84).answers())
        val jobs = context.getSystemService(android.app.job.JobScheduler::class.java).allPendingJobs
        assertEquals(setOf(1, 2), jobs.map { it.id }.toSet())
    }

    @Test
    fun `a tap on yesterday's widget only shows the new day`() {
        fill()
        val before = store.text
        TapReceiver().onReceive(context, android.content.Intent().setData(android.net.Uri.fromParts("habit", "h4", null)).putExtra(TapReceiver.DAY, now - 1))
        assertEquals(before, store.text)
        TapReceiver().onReceive(context, android.content.Intent().setData(android.net.Uri.fromParts("habit", "h4", null)).putExtra(TapReceiver.DAY, now))
        assertNotEquals(before, store.text)
    }

    @Test
    fun `asks to be set up while there are no habits`() {
        assertEquals("Tap to set up your habits", (widget(380, 84).getChildAt(0) as TextView).text)
    }

    private fun placeOne(): Int {
        val manager = AppWidgetManager.getInstance(context)
        val id = shadowOf(manager).createWidget(HabitWidgetProvider::class.java, R.layout.widget_one_empty)
        shadowOf(manager).bindAppWidgetId(id, ComponentName(context, HabitWidgetProvider::class.java))
        return id
    }

    private fun one(id: Int, width: Int = 74, height: Int = 90, name: String = "one-$id") =
        place(width, height, name) { HabitWidgetProvider.draw(context, id, it) }

    private fun choose(id: Int, position: Int) {
        val intent = Intent(context, ChooseHabitActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        val activity = Robolectric.buildActivity(ChooseHabitActivity::class.java, intent).setup().get()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        val list = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ListView
        assertEquals(5, list.adapter.count)
        list.performItemClick(null, position, 0)
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(id, shadowOf(activity).resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertEquals(true, activity.isFinishing)
    }

    @Test
    fun `each single widget changes only the habit chosen for it`() {
        fill()
        val (first, second) = placeOne() to placeOne()
        assertEquals("Choose a habit", (one(first) as TextView).text)
        choose(first, 0)
        choose(second, 3)
        assertEquals("Fajr: yes today", one(first).contentDescription)
        assertEquals("Maghrib: no today", one(second).contentDescription)
        for ((width, height) in listOf(74 to 90, 57 to 66, 48 to 48)) {
            val name = one(second, width, height, "one").findViewById<TextView>(R.id.name)
            assertEquals("cut off at $width dp", 0, name.layout.getEllipsisCount(0))
        }
        one(second).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Fajr: yes today", one(first).contentDescription)
        assertEquals("Maghrib: yes today", one(second).contentDescription)
        assertEquals(listOf("yes today", "yes today", "no today", "yes today", "no today"), widget(380, 84).answers())
        // Choosing again changes the widget to another habit.
        choose(second, 4)
        assertEquals("ISHI: no today", one(second).contentDescription)
        // A deleted habit asks for a new choice instead of changing something else.
        store.commit(store.text, Habits.serialize(store.habits!!.filter { it.name != "ISHI" }))
        assertEquals("Choose a habit", (one(second) as TextView).text)
    }

    @Test
    fun `the chooser ignores widgets that are not its own`() {
        fill()
        val intent = Intent(context, ChooseHabitActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 999)
        assertEquals(true, Robolectric.buildActivity(ChooseHabitActivity::class.java, intent).setup().get().isFinishing)
    }

    @Test
    fun `both widgets show a new day as unanswered, and the next midnight is planned exactly`() {
        store.commit(store.text, Habits.serialize(listOf(Habit("a", "Fajr", now - 5, yes = setOf(now - 1)))))
        val id = placeOne()
        HabitWidgetProvider.choose(context, id, "a")
        assertEquals("Fajr: no today", one(id).contentDescription)
        assertEquals(listOf("no today"), widget(380, 84).answers())
        ClockReceiver().onReceive(context, Intent())
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
        assertEquals(LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), alarm.triggerAtMs)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertEquals(true, alarm.isAllowWhileIdle)
    }
}

package io.github.lebapppsy.habitcheck

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val store get() = context.app.store
    private val now = today()

    private fun widget(width: Int, height: Int): ViewGroup {
        val options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height) }
        val frame = FrameLayout(context)
        frame.addView(WidgetProvider.draw(context, options).apply(context, frame))
        val scale = context.resources.displayMetrics.density
        val (w, h) = (width * scale).toInt() to (height * scale).toInt()
        frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, w, h)
        // For looking at it: WIDGET_PICTURES=folder ./gradlew testReleaseUnitTest
        System.getenv("WIDGET_PICTURES")?.let { folder ->
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(picture).apply { drawColor(Color.rgb(70, 90, 120)) }.also(frame::draw)
            FileOutputStream(File(folder, "widget-${width}x$height.png")).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return frame.getChildAt(0) as ViewGroup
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
}

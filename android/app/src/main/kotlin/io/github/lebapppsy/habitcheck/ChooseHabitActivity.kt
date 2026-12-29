package io.github.lebapppsy.habitcheck

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView

/** Asks which habit a "One habit" widget is for, when it is placed or changed. */
class ChooseHabitActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        // Leaving without a choice must not place a widget.
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        if (id !in manager.getAppWidgetIds(ComponentName(this, HabitWidgetProvider::class.java))) return finish()
        val habits = app.store.habits.orEmpty()
        val list = ListView(this)
        list.divider = null
        if (habits.isEmpty()) {
            setTitle(R.string.no_habits)
            list.adapter = ArrayAdapter(this, R.layout.choice, listOf(getString(R.string.open_app)))
            list.setOnItemClickListener { _, _, _, _ ->
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        } else {
            setTitle(R.string.choose_habit)
            list.adapter = Choices(habits)
            list.setOnItemClickListener { _, _, position, _ ->
                HabitWidgetProvider.choose(this, id, habits[position].id)
                manager.updateAppWidget(id, HabitWidgetProvider.draw(this, id, manager.getAppWidgetOptions(id)))
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                finish()
            }
        }
        setContentView(list)
    }

    private inner class Choices(private val habits: List<Habit>) : ArrayAdapter<String>(this, R.layout.choice, habits.map { it.name }) {
        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val view = super.getView(position, old, parent) as TextView
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(WidgetProvider.picture(context, habits[position]), 0, 0, 0)
            return view
        }
    }
}

package io.github.lebapppsy.habitcheck

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Holds this app to what the web app does. See tools/merge-cases.mjs. */
@RunWith(RobolectricTestRunner::class) // For Android's own JSON reader.
@Config(application = android.app.Application::class)
class HabitsTest {
    private val cases = JSONObject(javaClass.getResource("/web-app-cases.json")!!.readText())

    private fun JSONArray.arrays() = List(length()) { getJSONArray(it) }

    @Test
    fun `merges and writes exactly like the web app`() {
        for ((i, case) in cases.getJSONArray("merges").arrays().withIndex()) {
            val texts = List(4) { case.getString(it) }
            for (text in texts) assertEquals("case $i", text, Habits.serialize(Habits.parse(text)))
            val (before, mine, theirs) = texts.take(3).map(Habits::parse)
            assertEquals("case $i", texts[3], Habits.serialize(Habits.merge(before, mine, theirs)))
        }
    }

    @Test
    fun `picks the same pictures as the web app`() {
        for (case in cases.getJSONArray("icons").arrays())
            assertEquals(case.getString(0), case.getString(1), Habits.icon(Habit("x", case.getString(0), 0)).orEmpty())
    }

    @Test
    fun `taking back a yes never leaves a negative total`() {
        val habit = Habit("x", "Fajr", 10, addYes = -1, yes = setOf(11, 12))
        assertEquals(habit.copy(yes = setOf(11), addYes = -1), Habits.toggle(habit, 12))
        assertEquals(habit.copy(yes = emptySet(), addYes = 0), Habits.toggle(habit.copy(yes = setOf(12)), 12))
        assertEquals(habit.copy(yes = setOf(11, 12, 13)), Habits.toggle(habit, 13))
    }
}

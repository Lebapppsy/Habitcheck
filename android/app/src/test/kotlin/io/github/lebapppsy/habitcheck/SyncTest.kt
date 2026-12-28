package io.github.lebapppsy.habitcheck

import android.content.Context
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64

class FakeVault(private var account: Account? = null) : Vault {
    override fun read() = account
    override fun write(account: Account?) { this.account = account }
}

/** Two phones and one made-up GitHub that answers like the real one. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SyncTest {
    private var saved: String? = null
    private var version = 0
    private var status = 200
    private var loseAnswer = false
    private var private = true
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request)
        }
        start()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val body = request.body.readUtf8()
        val sent = if (body.isEmpty()) null else JSONObject(body)
        val (code, answer) = when {
            status != 200 -> status to "{}"
            request.getHeader("Authorization") != "Bearer secret" -> 401 to "{}"
            request.path == "/repos/me/data" -> 200 to """{"private":$private}"""
            request.path != "/repos/me/data/contents/habits.json" -> 404 to "{}"
            sent == null && saved == null -> 404 to "{}"
            sent == null -> 200 to JSONObject().put("sha", "v$version")
                .put("content", Base64.getMimeEncoder(60, "\n".toByteArray()).encodeToString(saved!!.toByteArray())).toString()
            saved != null && !sent.has("sha") -> 422 to "{}"
            saved != null && sent.getString("sha") != "v$version" -> 409 to "{}"
            else -> {
                saved = Base64.getDecoder().decode(sent.getString("content")).decodeToString()
                version++
                200 to """{"content":{"sha":"v$version"}}"""
            }
        }
        if (loseAnswer && sent != null) {
            loseAnswer = false
            return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
        }
        return MockResponse().setResponseCode(code).setBody(answer)
    }

    private val api get() = "http://127.0.0.1:${server.port}"
    private val account = Account("me/data", "secret")
    private val fajr = Habit("a", "Fajr", 100, addNo = 312, yes = setOf(101))
    private val asr = Habit("b", "Asr", 100)

    private inner class Phone(name: String, account: Account? = this@SyncTest.account) {
        val folder = File(RuntimeEnvironment.getApplication().filesDir, name).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir() = folder
        } as Context
        val vault = FakeVault(account)
        var store = Store(context, vault)
        var sync = Sync(store, api)
        fun restart() { store = Store(context, vault); sync = Sync(store, api) }
        fun change(vararg habits: Habit) = store.commit(store.text, Habits.serialize(habits.toList()))
    }

    private val online get() = Habits.parse(saved!!)

    @After fun stop() = server.shutdown()

    @Test
    fun `a new phone fetches the habits and never replaces them`() {
        saved = Habits.serialize(listOf(fajr, asr))
        val phone = Phone("new")
        assertTrue(phone.sync.run(true))
        assertEquals(listOf(fajr, asr), phone.store.habits)
        assertEquals(0, version)
        assertFalse(phone.store.unsaved)
    }

    @Test
    fun `offline taps survive a restart and arrive later`() {
        saved = Habits.serialize(listOf(fajr, asr))
        val phone = Phone("offline")
        phone.sync.run(true)
        phone.sync = Sync(phone.store, "http://127.0.0.1:1")
        phone.store.toggle("b", 102)
        assertFalse(phone.sync.run(true))
        assertTrue(phone.store.offline)
        phone.restart()
        assertEquals(setOf(102L), phone.store.habits!![1].yes)
        assertTrue(phone.store.unsaved)
        // Meanwhile the web app logged something else.
        saved = Habits.serialize(listOf(fajr.copy(yes = setOf(101, 102)), asr)); version++
        assertTrue(phone.sync.run(false))
        assertEquals(listOf(fajr.copy(yes = setOf(101, 102)), asr.copy(yes = setOf(102))), online)
        assertEquals(online, phone.store.habits)
        assertFalse(phone.store.offline)
    }

    @Test
    fun `edited totals do not count twice when the answer to a save is lost`() {
        saved = Habits.serialize(listOf(fajr))
        val phone = Phone("lost")
        phone.sync.run(true)
        phone.change(fajr.copy(addNo = 313))
        loseAnswer = true
        phone.sync.run(false)
        phone.restart()
        phone.change(phone.store.habits!![0].copy(addNo = 314))
        phone.sync.run(true)
        assertEquals(314, online[0].addNo)
        assertEquals(online, phone.store.habits)
    }

    @Test
    fun `a page that has not seen a widget tap does not undo it`() {
        val phone = Phone("page", null)
        val seen = phone.change(fajr, asr)
        phone.store.toggle("b", 103)
        phone.store.commit(seen, Habits.serialize(listOf(fajr.copy(yes = setOf(101, 103)), asr)))
        assertEquals(listOf(fajr.copy(yes = setOf(101, 103)), asr.copy(yes = setOf(103))), phone.store.habits)
        // A page that could not load anything adds nothing and removes nothing.
        phone.store.commit("", Habits.serialize(emptyList()))
        assertEquals(2, phone.store.habits!!.size)
    }

    @Test
    fun `a damaged copy on the phone is kept aside and restored from GitHub`() {
        saved = Habits.serialize(listOf(fajr, asr))
        val phone = Phone("damaged")
        phone.sync.run(true)
        File(phone.folder, "habits-state.json").writeText("{\"habits\": \"{\\\"vers")
        phone.restart()
        assertNull(phone.store.habits)
        phone.sync.run(true)
        assertEquals(listOf(fajr, asr), phone.store.habits)
        assertEquals(0, version)
        assertTrue(phone.folder.list()!!.any { it.startsWith("unreadable-") })
    }

    @Test
    fun `an unreadable file on GitHub is left alone`() {
        saved = "{ broken"
        val phone = Phone("unreadable")
        phone.change(asr)
        phone.sync.run(true)
        assertEquals("{ broken", saved)
        assertTrue(phone.store.problem.contains("cannot be read"))
        assertEquals(listOf(asr), phone.store.habits)
    }

    @Test
    fun `an expired token is reported and nothing is lost`() {
        saved = Habits.serialize(listOf(fajr))
        val phone = Phone("expired")
        phone.sync.run(true)
        status = 401
        phone.store.toggle("a", 102)
        assertTrue(phone.sync.run(true)) // Trying again soon would not help.
        assertTrue(phone.store.problem.contains("token"))
        assertFalse(phone.store.offline)
        status = 200
        phone.sync.connect(account)
        phone.sync.run(true)
        assertEquals(setOf(101L, 102L), online[0].yes)
        assertEquals("", phone.store.problem)
    }

    @Test
    fun `refuses a public repository`() {
        private = false
        val phone = Phone("public", null)
        val problem = runCatching { phone.sync.connect(account) }.exceptionOrNull()
        assertTrue(problem is SyncProblem && problem.message!!.contains("public"))
        assertNull(phone.store.account)
    }
}

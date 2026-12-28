package io.github.lebapppsy.habitcheck

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

/** What GitHub held when this phone last matched it. */
data class Base(val sha: String?, val text: String, val repo: String)

/**
 * The full copy of the habits on this phone, and the only place that changes it.
 * Everything is in one file that is replaced in a single step, so a crash or an
 * empty battery leaves either the old version or the new one, never a mix.
 */
class Store(private val context: Context, private val vault: Vault = PhoneVault(context)) {
    private val file = AtomicFile(File(context.filesDir, "habits-state.json"))

    /** Null until something was saved here or fetched from GitHub. */
    @get:Synchronized var habits: List<Habit>? = null
        private set
    @get:Synchronized var base: Base? = null
        private set
    /** Sent to GitHub, but the answer has not arrived (yet). */
    private var sent: String? = null

    @get:Synchronized var account: Account? = vault.read()
        private set
    @Volatile var problem = ""
        private set
    @Volatile var offline = false
        private set

    init {
        try {
            val state = JSONObject(file.readFully().decodeToString())
            if (state.has("habits")) habits = Habits.parse(state.getString("habits"))
            state.optJSONObject("base")?.let {
                base = Base(it.optString("sha").ifEmpty { null }, it.getString("text"), it.getString("repo"))
            }
            sent = state.optString("sent").ifEmpty { null }
        } catch (_: FileNotFoundException) {
        } catch (_: Exception) {
            // Keep what could not be read, and forget the last match, so that the
            // next sync restores the habits instead of taking them for deleted.
            habits = null
            base = null
            sent = null
            runCatching { file.baseFile.copyTo(File(context.filesDir, "unreadable-${System.currentTimeMillis()}.json")) }
        }
    }

    @get:Synchronized val text: String get() = habits?.let(Habits::serialize) ?: ""
    @get:Synchronized val unsaved: Boolean get() = base == null || (habits != null && text != base?.text)

    /** The backup stopped, and only the person can fix it. */
    val needsAttention: Boolean get() = account != null && problem.isNotEmpty() && !offline

    /** Writes first and only then changes what the app sees. Throws when the phone is full. */
    private fun persist(habits: List<Habit>?, base: Base?, sent: String?) {
        val state = JSONObject()
        habits?.let { state.put("habits", Habits.serialize(it)) }
        base?.let { state.put("base", JSONObject().put("sha", it.sha).put("text", it.text).put("repo", it.repo)) }
        sent?.let { state.put("sent", it) }
        val out = file.startWrite()
        try {
            out.write(state.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        this.habits = habits
        this.base = base
        this.sent = sent
    }

    /**
     * Saves what the app's page shows. [seen] is the version the page started
     * from: when the widget or a sync changed something since, both are combined.
     */
    @Synchronized
    fun commit(seen: String, text: String): String {
        val mine = Habits.parse(text)
        val current = habits
        val next = if (current == null || seen == this.text) mine
        else Habits.merge(if (seen.isEmpty()) emptyList() else Habits.parse(seen), mine, current)
        persist(next, base, sent)
        return this.text
    }

    @Synchronized
    fun toggle(id: String, day: Long) {
        persist(habits?.map { if (it.id == id) Habits.toggle(it, day) else it }, base, sent)
    }

    /** Takes in what GitHub holds. False when the account changed in the meantime. */
    @Synchronized
    fun receive(who: Account, sha: String, text: String): Boolean {
        if (account != who) return false
        if (sha == base?.sha) return true
        val theirs = Habits.parse(text)
        // When GitHub holds exactly what was sent, the save did arrive and only its
        // answer was lost. Counting from there keeps edited totals from adding up twice.
        val before = if (text == sent) theirs else base?.text?.takeIf { it.isNotEmpty() }?.let(Habits::parse).orEmpty()
        persist(Habits.merge(before, habits.orEmpty(), theirs), Base(sha, text, who.repo), null)
        return true
    }

    /** GitHub holds no habits yet. */
    @Synchronized
    fun receiveNothing(who: Account): Boolean {
        if (account != who) return false
        persist(habits, Base(null, "", who.repo), null)
        return true
    }

    @Synchronized
    fun sending(text: String) = persist(habits, base, text)

    @Synchronized
    fun arrived(who: Account, sha: String, text: String): Boolean {
        if (account != who) return false
        persist(habits, Base(sha, text, who.repo), null)
        return true
    }

    @Synchronized
    fun connect(who: Account) {
        // Another repository: nothing there was ever matched by this phone.
        if (base?.repo != who.repo) persist(habits, null, null)
        vault.write(who)
        account = who
        report("", false)
    }

    /** The habits and the last match stay, so connecting again continues from here. */
    @Synchronized
    fun disconnect() {
        vault.write(null)
        account = null
        report("", false)
    }

    fun report(problem: String, offline: Boolean) {
        this.problem = problem
        this.offline = offline
    }
}

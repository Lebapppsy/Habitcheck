package io.github.lebapppsy.habitcheck

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** [retry] is true when trying again later can help without the person doing anything. */
class SyncProblem(message: String, val offline: Boolean = false, val retry: Boolean = offline) : Exception(message)

/** The few GitHub requests the web app makes too, with the same messages. */
class GitHub(private val who: Account, private val api: String = API) {
    class Remote(val sha: String, val text: String)
    private class Answer(val status: Int, val body: String)

    private fun ask(path: String, body: String? = null): Answer {
        val answer = try {
            val connection = URL("$api/repos/${who.repo}$path").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Authorization", "Bearer ${who.token}")
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                if (body != null) {
                    connection.requestMethod = "PUT"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                val status = connection.responseCode
                val stream = if (status < 400) connection.inputStream else connection.errorStream
                Answer(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            throw SyncProblem("No connection. Your changes are safe on this device and will be sent later.", offline = true)
        }
        if (answer.status == 401) throw SyncProblem("GitHub did not accept the token. It may have expired. Create a new one and connect again.")
        if (answer.status == 403 || answer.status == 429)
            throw SyncProblem("GitHub refused the request. Check that the token can read and write \"Contents\", or wait a few minutes.")
        return answer
    }

    private fun failed(answer: Answer) = SyncProblem("GitHub answered with error ${answer.status}. Trying again soon.", retry = true)

    /** Makes sure the repository can be reached and that nobody else can read it. */
    fun check() {
        val answer = ask("")
        if (answer.status == 404) throw SyncProblem("GitHub cannot find this repository. Check the name, and that the token is allowed to use it.")
        if (answer.status != 200) throw SyncProblem("GitHub answered with error ${answer.status}. Try again.")
        if (!JSONObject(answer.body).getBoolean("private"))
            throw SyncProblem("This repository is public, so anyone could read your habits. Use a private one.")
    }

    /** The saved habits, or null when there are none yet. */
    fun read(): Remote? {
        val answer = ask("/contents/$FILE")
        if (answer.status == 404) return null
        if (answer.status != 200) throw failed(answer)
        try {
            val file = JSONObject(answer.body)
            val text = Base64.getMimeDecoder().decode(file.getString("content")).decodeToString()
            Habits.parse(text)
            return Remote(file.getString("sha"), text)
        } catch (_: Exception) {
            throw SyncProblem("$FILE on GitHub cannot be read, so it was left alone. Restore an older version from its history.")
        }
    }

    /** Returns the new version's sha, or null when GitHub holds something newer than [sha]. */
    fun write(text: String, sha: String?, message: String): String? {
        val body = JSONObject().put("message", message).put("content", Base64.getEncoder().encodeToString(text.toByteArray())).put("sha", sha)
        val answer = ask("/contents/$FILE", body.toString())
        return when (answer.status) {
            200, 201 -> JSONObject(answer.body).getJSONObject("content").getString("sha")
            409, 422 -> null
            404 -> throw SyncProblem("GitHub cannot find the repository, or the token cannot write to it.")
            else -> throw failed(answer)
        }
    }

    companion object {
        const val API = "https://api.github.com"
        private const val FILE = "habits.json"
    }
}

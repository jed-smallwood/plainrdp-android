package io.github.jed_smallwood.plainrdp

import android.util.AtomicFile
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

/** A computer to connect to. */
data class Connection(
    /** A name or address, and a port after a colon if it isn't the usual one. */
    val host: String,
    /** May be empty: the host is shown then. */
    val name: String = "",
    val username: String = "",
    /** Null picks one from the id. */
    val chosenColor: AvatarColor? = null,
    /** The name of a picture in [AvatarFiles]. Empty shows the initials. */
    val avatar: String = "",
    val desktopLogin: DesktopLogin? = null,
    val id: String = UUID.randomUUID().toString(),
) {
    val title get() = name.ifEmpty { host }
    val color get() = chosenColor ?: automaticColor(id)

    /** Without the spaces that on-screen keyboards add. */
    fun trimmed() = copy(
        host = host.trim(),
        name = name.trim(),
        username = username.trim(),
        desktopLogin = desktopLogin?.run { copy(username = username.trim()) },
    )
}

/**
 * What to type into a login screen inside the remote desktop, such as
 * GNOME's. It isn't part of signing in to the computer. The password is in
 * the [PasswordStore].
 */
data class DesktopLogin(
    /** Empty types only the password, for login screens that list users. */
    val username: String = "",
) {
    /** Login screens want a plain name, not DOMAIN\user. */
    val typedName get() = username.substringAfterLast('\\').trim()
}

/** The same colours as in the Linux app. */
enum class AvatarColor(val color: Color) {
    Blue(Color(0.20f, 0.47f, 0.96f)),
    Purple(Color(0.56f, 0.33f, 0.86f)),
    Pink(Color(0.91f, 0.30f, 0.55f)),
    Red(Color(0.89f, 0.27f, 0.24f)),
    Orange(Color(0.95f, 0.55f, 0.16f)),
    Green(Color(0.22f, 0.68f, 0.36f)),
    Teal(Color(0.13f, 0.62f, 0.66f)),
    Graphite(Color(0.45f, 0.47f, 0.50f)),
}

/** String.hashCode is specified, so this never changes for a connection. */
fun automaticColor(id: String): AvatarColor =
    AvatarColor.entries[id.hashCode().mod(AvatarColor.entries.size)]

/**
 * Up to two letters for an avatar: the first letters of the first two words,
 * or for one word its first letter and last digit ("Dev01" is "D1") or else
 * its second letter ("Web" is "We"). The Linux app does the same.
 */
fun initials(name: String): String {
    val words = name.split(' ', '\t', '-', '_', '.').filter { it.isNotEmpty() }
    val word = words.firstOrNull() ?: return "?"
    val first = word.take(1).uppercase()
    return when {
        words.size > 1 -> first + words[1].take(1).uppercase()
        word.length > 1 && word.last() in '0'..'9' -> first + word.last()
        else -> first + word.drop(1).take(1).lowercase()
    }
}

/** Alphabetical, as shown. */
fun List<Connection>.inOrder() = sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

/** The saved connections, in one file. Passwords don't belong in it. */
class ConnectionStore(private val file: File) {
    /** Sets a file it can't read aside, so saving doesn't overwrite it. */
    fun load(): List<Connection> = try {
        decode(AtomicFile(file).readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        emptyList()
    } catch (_: JSONException) {
        file.renameTo(File(file.path + ".unreadable"))
        emptyList()
    }

    @Throws(IOException::class)
    fun save(connections: List<Connection>) {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(encode(connections).encodeToByteArray())
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }

    companion object {
        fun encode(connections: List<Connection>): String {
            val list = JSONArray()
            for (c in connections) {
                val item = JSONObject()
                    .put("id", c.id)
                    .put("host", c.host)
                    .put("name", c.name)
                    .put("username", c.username)
                c.chosenColor?.let { item.put("color", it.name) }
                if (c.avatar.isNotEmpty()) item.put("avatar", c.avatar)
                c.desktopLogin?.let {
                    item.put("desktopLogin", JSONObject().put("username", it.username))
                }
                list.put(item)
            }
            return JSONObject().put("version", 1).put("connections", list).toString(2)
        }

        @Throws(JSONException::class)
        fun decode(text: String): List<Connection> {
            val list = JSONObject(text).getJSONArray("connections")
            return List(list.length()) { i ->
                val item = list.getJSONObject(i)
                Connection(
                    host = item.getString("host"),
                    name = item.optString("name"),
                    username = item.optString("username"),
                    chosenColor = AvatarColor.entries.find { it.name == item.optString("color") },
                    avatar = item.optString("avatar"),
                    desktopLogin = item.optJSONObject("desktopLogin")
                        ?.let { DesktopLogin(it.optString("username")) },
                    id = item.getString("id"),
                )
            }
        }
    }
}

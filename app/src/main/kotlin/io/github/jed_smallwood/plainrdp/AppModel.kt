package io.github.jed_smallwood.plainrdp

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.jed_smallwood.plainrdp.PasswordStore.Companion.desktopLoginId
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/** What the app shows. Outlives the activity when it's recreated. */
class AppModel(application: Application) : AndroidViewModel(application), OpenSession.Owner {
    /** The size of the window, for the desktops of new sessions. */
    data class Screen(val width: Int, val height: Int, val scale: Int)

    private val store = ConnectionStore(File(application.filesDir, "connections.json"))
    private val passwords = PasswordStore(File(application.filesDir, "passwords.json"))
    private val settings = application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val backgroundFile = BackgroundFile(application)

    var connections by mutableStateOf(store.load().inOrder())
        private set
    val sessions = mutableStateListOf<OpenSession>()

    /** The session that fills the screen. Null for the Overview. */
    var showing by mutableStateOf<OpenSession?>(null)
        private set

    /** The [PasswordStore] ids that have a saved password. */
    var withPassword by mutableStateOf(emptySet<String>())
        private set

    /** The sidebar shows only avatars. */
    var compact by mutableStateOf(settings.getBoolean(COMPACT, false))
        private set
    var background by mutableStateOf<Bitmap?>(null)
        private set

    init {
        Native.setHome(application.filesDir.path.encodeToByteArray())
        viewModelScope.launch { background = backgroundFile.load() }
        viewModelScope.launch { withPassword = withContext(Dispatchers.IO) { passwords.ids() } }
    }

    fun toggleCompact() {
        compact = !compact
        settings.edit().putBoolean(COMPACT, compact).apply()
    }

    /** Goes to the connection's session, or starts one. */
    fun open(connection: Connection, screen: Screen) {
        val open = sessions.find { it.connection.id == connection.id }
        when (open?.phase) {
            null -> {
                val clipboard = SessionClipboard(getApplication()) { toast(R.string.copy_too_large) }
                val session = OpenSession(connection, this, clipboard)
                sessions += session
                session.start(screen.width, screen.height, screen.scale)
            }
            OpenSession.Phase.Connecting -> {}
            OpenSession.Phase.Connected -> showing = open
            OpenSession.Phase.Ended -> open.start(screen.width, screen.height, screen.scale)
        }
    }

    fun quickConnect(host: String, screen: Screen) {
        val typed = host.trim()
        if (typed.isEmpty()) return
        fun matches(c: Connection) =
            c.host.equals(typed, ignoreCase = true) || c.name.equals(typed, ignoreCase = true)
        val known = connections.find(::matches) ?: sessions.map { it.connection }.find(::matches)
        open(known ?: Connection(typed), screen)
    }

    fun showOverview() {
        showing = null
    }

    fun close(session: OpenSession) {
        if (showing === session) showing = null
        sessions -= session
        session.stop()
    }

    fun isSaved(connection: Connection) = connections.any { it.id == connection.id }

    /**
     * Adds the connection, or changes the one with its id. Null leaves a
     * password as it is, and an empty one forgets it.
     */
    fun save(connection: Connection, password: String? = null, desktopPassword: String? = null) {
        store(connections.filter { it.id != connection.id } + connection)
        sessions.find { it.connection.id == connection.id }?.connection = connection
        if (password != null) setPassword(connection, password)
        if (desktopPassword != null) storePassword(desktopLoginId(connection.id), desktopPassword)
    }

    private fun setPassword(connection: Connection, password: String) {
        sessions.find { it.connection.id == connection.id }?.passwordChanged()
        storePassword(connection.id, password)
    }

    private fun storePassword(id: String, password: String) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    if (password.isEmpty()) passwords.remove(id)
                    else passwords.set(id, password)
                    true
                } catch (_: IOException) {
                    false
                } catch (_: GeneralSecurityException) {
                    false
                }
            }
            if (!saved) toast(R.string.password_not_saved)
            withPassword = withContext(Dispatchers.IO) { passwords.ids() }
        }
    }

    override fun findPassword(connection: Connection, onFound: (String?) -> Unit) {
        viewModelScope.launch {
            onFound(withContext(Dispatchers.IO) { passwords.get(connection.id) })
        }
    }

    /** Types the connection's [DesktopLogin] into the session. */
    fun typeDesktopLogin(session: OpenSession) {
        val connection = session.connection
        val login = connection.desktopLogin ?: return toast(R.string.no_desktop_login)
        viewModelScope.launch {
            val password = withContext(Dispatchers.IO) { passwords.get(desktopLoginId(connection.id)) }
            when {
                password == null -> toast(R.string.no_desktop_password)
                !session.typeLogin(login.typedName, password) -> toast(R.string.desktop_login_refused)
            }
        }
    }

    /** Its session, if one is open, carries on. */
    fun remove(connection: Connection) {
        store(connections.filter { it.id != connection.id })
        setPassword(connection, "")
        storePassword(desktopLoginId(connection.id), "")
    }

    private fun store(changed: List<Connection>) {
        connections = changed.inOrder()
        try {
            store.save(connections)
        } catch (_: IOException) {
            toast(R.string.save_failed)
        }
    }

    fun chooseBackground(picture: Uri) {
        viewModelScope.launch {
            try {
                background = backgroundFile.replace(picture)
            } catch (_: IOException) {
                toast(R.string.background_failed)
            }
        }
    }

    fun removeBackground() {
        background = null
        backgroundFile.delete()
    }

    override fun onConnected(session: OpenSession) {
        // Unless the user has moved on to another one.
        if (showing == null) showing = session
        val connection = session.connection
        val password = session.passwordToSave
        val username = session.signedInAs
        // The saved password must stay with the name it belongs to.
        if (username.isNotEmpty() && (connection.username.isEmpty() || password != null)) {
            val known = connection.copy(username = username)
            if (isSaved(connection)) save(known, password) else session.connection = known
        }
    }

    override fun onEnded(session: OpenSession) {
        if (showing === session) showing = null
        // It stays in the Overview if there's something to say.
        if (session.ending == null) sessions -= session
    }

    override fun onCleared() = sessions.forEach { it.stop() }

    private fun toast(message: Int) =
        Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()

    private companion object {
        const val COMPACT = "compact-sidebar"
    }
}

package io.github.jed_smallwood.plainrdp

import androidx.annotation.StringRes

/** How a session ended, in words. [message] may take the computer's name. */
data class Ending(@StringRes val title: Int, @StringRes val message: Int)

/**
 * Maps FreeRDP's error (such as ERRCONNECT_LOGON_FAILURE) and the server's
 * reason (such as ERRINFO_IDLE_TIMEOUT). [connected] says the desktop was
 * already open. Null if there's nothing to say.
 *
 * FreeRDP usually gives the server's reason as the error, and has cleared
 * [info] by the time the session is over.
 */
fun classify(error: String, info: String, connected: Boolean = false): Ending? {
    fun error(vararg names: String) = names.any { it in error }
    val reason = if (error.startsWith("ERRINFO_")) error else info
    fun reason(vararg names: String) = names.any { it in reason }

    return when {
        error("LOGON_TYPE_NOT_GRANTED") -> Ending(R.string.access_denied, R.string.access_denied_message)
        error("LOGON_FAILURE", "WRONG_PASSWORD", "AUTHENTICATION_FAILED") ->
            Ending(R.string.sign_in_failed, R.string.sign_in_failed_message)
        error("ACCOUNT_LOCKED_OUT", "ACCOUNT_DISABLED", "ACCOUNT_EXPIRED") ->
            Ending(R.string.account_unavailable, R.string.account_unavailable_message)
        error("PASSWORD_EXPIRED", "PASSWORD_MUST_CHANGE", "PASSWORD_CERTAINLY_EXPIRED") ->
            Ending(R.string.password_expired, R.string.password_expired_message)
        error("ACCOUNT_RESTRICTION", "INSUFFICIENT_PRIVILEGES", "ACCESS_DENIED") ->
            Ending(R.string.access_denied, R.string.access_denied_message)
        error("DNS_NAME_NOT_FOUND", "DNS_ERROR") ->
            Ending(R.string.not_found, R.string.not_found_message)
        error("TLS_CONNECT_FAILED", "SECURITY_NEGO_CONNECT_FAILED") ->
            Ending(R.string.not_secure, R.string.not_secure_message)
        connected && error("CONNECT_TRANSPORT_FAILED", "CONNECT_FAILED") ->
            Ending(R.string.connection_lost, R.string.connection_lost_message)
        error("CONNECT_TRANSPORT_FAILED", "CONNECT_FAILED", "CONNECT_TIMEOUT") ->
            Ending(R.string.no_answer, R.string.no_answer_message)
        // Refusing the certificate or cancelling the sign-in.
        error("CONNECT_CANCELLED") -> null
        error.isNotEmpty() && !error("SUCCESS", "ERRINFO_") ->
            Ending(R.string.connection_failed, R.string.connection_failed_message)

        reason("DISCONNECTED_BY_OTHER_CONNECTION") ->
            Ending(R.string.disconnected, R.string.opened_elsewhere)
        reason("IDLE_TIMEOUT") -> Ending(R.string.disconnected, R.string.idle)
        reason("LOGON_TIMEOUT") -> Ending(R.string.disconnected, R.string.sign_in_timeout)
        // Signing out, or being signed out.
        reason.isEmpty() || reason("SUCCESS", "ERRINFO_NONE", "LOGOFF_BY_USER", "RPC_INITIATED") -> null
        else -> Ending(R.string.connection_failed, R.string.connection_failed_message)
    }
}

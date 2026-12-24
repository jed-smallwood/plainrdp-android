package io.github.jed_smallwood.plainrdp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun CertificateDialog(certificate: Certificate, onAnswer: (CertificateAnswer) -> Unit) {
    val changed = certificate.changed
    AlertDialog(
        // Only the buttons answer: a stray tap shouldn't.
        onDismissRequest = {},
        title = {
            Text(stringResource(if (changed) R.string.certificate_changed else R.string.check_certificate))
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val message = if (changed) R.string.certificate_changed_message else R.string.check_certificate_message
                Text(stringResource(message, certificate.host))
                if (certificate.mismatch && certificate.commonName.isNotEmpty()) {
                    Text(stringResource(R.string.certificate_mismatch, certificate.commonName, certificate.host))
                }
                Text(stringResource(R.string.certificate_computer, certificate.host, certificate.port))
                if (certificate.commonName.isNotEmpty()) {
                    Text(stringResource(R.string.certificate_issued_for, certificate.commonName))
                }
                if (certificate.issuer.isNotEmpty()) {
                    Text(stringResource(R.string.certificate_issued_by, certificate.issuer))
                }
                Text(stringResource(R.string.certificate_fingerprint, certificate.fingerprint))
                if (changed && certificate.oldFingerprint.isNotEmpty()) {
                    Text(stringResource(R.string.certificate_before, certificate.oldFingerprint))
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onAnswer(CertificateAnswer.Once) }) {
                    Text(stringResource(R.string.connect_once))
                }
                TextButton(onClick = { onAnswer(CertificateAnswer.Remember) }) {
                    Text(stringResource(R.string.always_trust))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(CertificateAnswer.Refuse) }) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
fun SignInDialog(
    host: String,
    username: String,
    domain: String,
    /** Offer to save the password. */
    canSave: Boolean,
    onAnswer: (SignIn?, save: Boolean) -> Unit,
) {
    var save by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(username) }
    // Not saved with the screen's state, which can reach the disk.
    val password = remember { TextFieldState() }
    val nameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { (if (username.isEmpty()) nameFocus else passwordFocus).requestFocus() }
    val signIn = {
        if (name.isNotBlank()) onAnswer(SignIn(name.trim(), password.text.toString(), domain), save)
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.sign_in_title, host)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
                    label = { Text(stringResource(R.string.username)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                )
                OutlinedSecureTextField(
                    state = password,
                    modifier = Modifier.fillMaxWidth().focusRequester(passwordFocus),
                    label = { Text(stringResource(R.string.password)) },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Go,
                    ),
                    onKeyboardAction = { signIn() },
                )
                if (canSave) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(save, role = Role.Checkbox) { save = it },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(save, onCheckedChange = null)
                        Text(stringResource(R.string.save_password))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = signIn, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.sign_in))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(null, false) }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** What a session is waiting to be told, if anything. */
@Composable
fun Question(session: OpenSession, canSave: Boolean) = key(session) {
    when (val question = session.question) {
        is OpenSession.Question.CheckCertificate ->
            CertificateDialog(question.certificate, session::answerCertificate)
        is OpenSession.Question.AskSignIn -> SignInDialog(
            session.connection.title, question.username, question.domain, canSave,
            session::answerSignIn,
        )
        null -> {}
    }
}

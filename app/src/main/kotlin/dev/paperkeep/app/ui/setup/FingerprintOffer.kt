package dev.paperkeep.app.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.ScrollingColumn
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.vault.Vault
import java.io.IOException
import kotlinx.coroutines.launch

/** Why the owner is asked about fingerprints. */
enum class Offer { NEW_VAULT, NEW_FINGERPRINT }

@Composable
fun FingerprintOffer(offer: Offer, onDone: () -> Unit) {
    val vault = LocalContext.current.graph.vault
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val decline: () -> Unit = {
        scope.launch {
            try {
                // Its key does not work any more, so there is nothing to keep.
                if (offer == Offer.NEW_FINGERPRINT) vault.removeFingerprint()
            } catch (_: IOException) {
                // Then this question comes again next time.
            }
            onDone()
        }
    }
    val turnOn = rememberTurnOnFingerprint(onProblem = { problem = it }, onDone = onDone)
    BackHandler(onBack = decline)

    ScrollingColumn(Modifier.safeDrawingPadding()) {
        Icon(painterResource(R.drawable.ic_fingerprint), contentDescription = null, Modifier.padding(top = 48.dp).size(64.dp).align(Alignment.CenterHorizontally), tint = MaterialTheme.colorScheme.primary)
        Text(
            if (offer == Offer.NEW_VAULT) "Unlock with your fingerprint?" else "A fingerprint was added to this phone",
            Modifier.fillMaxWidth().padding(top = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        Hint(
            when (offer) {
                Offer.NEW_VAULT -> "It is quicker than the password. If this phone recognises faces safely enough, that works too."
                Offer.NEW_FINGERPRINT -> "So Android has thrown away the key for unlocking the vault with one. If the new fingerprint is yours, you can turn this on again. Everybody whose fingerprint is on this phone can then open the vault."
            },
            Modifier.fillMaxWidth(), TextAlign.Center,
        )
        Hint("You still need the master password every ${Vault.PASSWORD_DAYS} days, so that you do not forget it.", Modifier.fillMaxWidth(), TextAlign.Center)
        problem?.let { Problem(it, Modifier.fillMaxWidth()) }
        Button(turnOn, Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Use fingerprint") }
        TextButton(decline, Modifier.fillMaxWidth()) { Text(if (offer == Offer.NEW_VAULT) "Not now" else "Only use the password") }
    }
}

/** Makes a new key for fingerprints, and asks for one to use it. */
@Composable
fun rememberTurnOnFingerprint(onProblem: (String?) -> Unit, onDone: () -> Unit): () -> Unit {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val prompt = rememberFingerprintPrompt(onFailed = onProblem) { cipher ->
        scope.launch {
            try {
                if (graph.vault.addFingerprint(cipher)) onDone() else onProblem("This phone could not store the key")
            } catch (e: IOException) {
                onProblem(e.reason("This phone could not store the key"))
            }
        }
    }
    return {
        onProblem(null)
        scope.launch {
            graph.autoLock.expectReturn()
            graph.vault.newFingerprintCipher()?.let { prompt.ask("Unlock with your fingerprint", "Cancel", it) } ?: onProblem("This phone could not make a key for that")
        }
    }
}

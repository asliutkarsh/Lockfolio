package dev.lockfolio.app.ui.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.withResumed
import dev.lockfolio.app.R
import dev.lockfolio.app.graph
import dev.lockfolio.app.ui.Banner
import dev.lockfolio.app.ui.ScrollingColumn
import dev.lockfolio.app.ui.Working
import dev.lockfolio.app.ui.reason
import dev.lockfolio.app.vault.FingerprintUnlock
import dev.lockfolio.app.vault.Vault
import dev.lockfolio.app.vault.VaultDamagedException
import java.io.IOException
import kotlinx.coroutines.launch

/** Opens the vault with a fingerprint or the master password. [isQuiet] is after the owner has locked it, who then does not want to be asked at once. */
@Composable
fun LockScreen(isQuiet: Boolean, onNewFingerprint: (Boolean) -> Unit) {
    val vault = LocalContext.current.graph.vault
    val scope = rememberCoroutineScope()
    val password = rememberMasterPassword()
    var isWorking by remember { mutableStateOf(false) }
    var fingerprint by remember { mutableStateOf<FingerprintUnlock>(FingerprintUnlock.Off) }

    /** Runs whatever opens the vault. Once that has worked, this screen is gone. */
    fun opening(open: suspend () -> Unit) {
        if (isWorking) return
        isWorking = true
        scope.launch {
            try {
                open()
            } finally {
                isWorking = false
            }
        }
    }

    fun unlock() = opening { password.check(vault::unlock) }

    val prompt = rememberFingerprintPrompt(onFailed = { password.problem = it?.let { reason -> "$reason. Use the master password." } }) { cipher ->
        opening {
            try {
                if (!vault.unlock(cipher)) password.problem = "That did not work. Use the master password."
            } catch (_: VaultDamagedException) {
                password.problem = MasterPassword.DAMAGED
            } catch (e: IOException) {
                password.problem = e.reason("The vault could not be opened")
            }
        }
    }

    suspend fun askForFingerprint() {
        // A cipher only works once, so every time needs a new one.
        fingerprint = vault.fingerprintUnlock()
        (fingerprint as? FingerprintUnlock.Ready)?.let { prompt.ask("Unlock the vault", "Use the password", it.cipher) }
    }

    LifecycleStartEffect(isQuiet) {
        val asking = scope.launch {
            lifecycle.withResumed { }
            if (isQuiet) fingerprint = vault.fingerprintUnlock() else askForFingerprint()
        }
        onStopOrDispose { asking.cancel() }
    }

    // Already now, because once the vault is open there is nobody left here to say it.
    LaunchedEffect(fingerprint) { onNewFingerprint(fingerprint == FingerprintUnlock.NewFingerprint) }

    ScrollingColumn(Modifier.safeDrawingPadding()) {
        Logo(Modifier.padding(top = 56.dp).align(Alignment.CenterHorizontally))
        Text(
            stringResource(R.string.app_name),
            Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        when (fingerprint) {
            FingerprintUnlock.PasswordDue -> Banner(R.drawable.ic_lock, "Every ${Vault.PASSWORD_DAYS} days the vault asks for your master password, even if you use your fingerprint. That way you do not forget it.", action = null)
            FingerprintUnlock.NewFingerprint -> Banner(R.drawable.ic_fingerprint, "The fingerprints on this phone have changed. To be safe, only the master password opens the vault now.", action = null)
            else -> {}
        }
        MasterPasswordField(password, isEnabled = !isWorking, onDone = ::unlock)
        if (isWorking) {
            Working("Opening the vault", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        } else {
            Button(::unlock, Modifier.fillMaxWidth(), enabled = password.canTry) { Text("Unlock") }
            if (fingerprint is FingerprintUnlock.Ready) {
                OutlinedButton({ scope.launch { askForFingerprint() } }, Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_fingerprint), contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text("Use fingerprint")
                }
            }
        }
    }
}

/** The icon of the app, the way a launcher shows it. */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    Box(modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(colorResource(R.color.launcher_background)), contentAlignment = Alignment.Center) {
        // The outer third of a launcher icon is only there to be cut off.
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(108.dp))
    }
}

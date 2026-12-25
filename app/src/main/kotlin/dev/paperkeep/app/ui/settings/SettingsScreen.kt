package dev.paperkeep.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.Navigator
import dev.paperkeep.app.ui.PageRow
import dev.paperkeep.app.ui.Place
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.Question
import dev.paperkeep.app.ui.Screen
import dev.paperkeep.app.ui.ScrollingPage
import dev.paperkeep.app.ui.SectionTitle
import dev.paperkeep.app.ui.SwitchRow
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.ui.rememberNotificationAccess
import dev.paperkeep.app.ui.setup.MasterPasswordField
import dev.paperkeep.app.ui.setup.forget
import dev.paperkeep.app.ui.setup.rememberMasterPassword
import dev.paperkeep.app.ui.setup.rememberTurnOnFingerprint
import dev.paperkeep.app.vault.LockAfter
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Vault
import dev.paperkeep.core.day
import dev.paperkeep.core.text
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vault: OpenVault, navigator: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    var isChoosingLock by remember { mutableStateOf(false) }

    ScrollingPage("Settings", navigator::back) {
        SectionTitle("Unlocking")
        Column {
            FingerprintSwitch()
            PageRow("Lock the vault", settings.lockAfter.title) { isChoosingLock = true }
            PageRow("Change the master password", null) { navigator.open(Screen(Place.PASSWORD)) }
        }
        HorizontalDivider()

        SectionTitle("Backup")
        Column {
            val last = settings.lastBackup?.let { it.day(ZoneId.systemDefault()) }
            PageRow("Back up now", if (last == null) "There is no backup yet" else "The last one is from ${last.text}") { navigator.open(Screen(Place.BACKUP)) }
            PageRow("Restore from a backup", "Adds what is in it to this vault") { navigator.open(Screen(Place.RESTORE)) }
            PageRow("Export everything", "As ordinary files, without encryption") { navigator.open(Screen(Place.EXPORT)) }
        }
        Hint("If you forget the master password, and your fingerprint does not work any more, nobody can open this vault. Fingerprints never leave this phone either. So a new phone always needs a backup, and its password.")
        HorizontalDivider()

        SectionTitle("Reminders")
        Column {
            val access = rememberNotificationAccess()
            if (access != null && !access.isAllowed) PageRow("Notifications are off", "So nothing will remind you", mark = "Turn on", onClick = access::turnOn)
            SwitchRow("Say which document it is", "Otherwise a notification only says that something expires. Everybody who sees your phone can read them.", settings.titlesInNotifications) { isOn ->
                graph.settings.change { copy(titlesInNotifications = isOn) }
                graph.reminders.update(vault.items.value)
            }
        }
        HorizontalDivider()

        SectionTitle("Payment cards")
        SwitchRow("Ask for the security code", "The three or four digits that prove you hold the card. Together with the number they are all it takes to pay online.", settings.securityCodes) { isOn -> graph.settings.change { copy(securityCodes = isOn) } }
        HorizontalDivider()

        SectionTitle("About")
        val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
        PageRow("${stringResource(R.string.app_name)} $version", "Free and open source. Read the licences") { navigator.open(Screen(Place.LICENCES)) }
    }

    if (isChoosingLock) {
        LockAfterDialog(settings.lockAfter, onDismiss = { isChoosingLock = false }) { chosen ->
            isChoosingLock = false
            graph.settings.change { copy(lockAfter = chosen) }
            graph.autoLock.touched()
        }
    }
}

@Composable
private fun FingerprintSwitch() {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val hasFingerprint by graph.vault.hasFingerprint.collectAsStateWithLifecycle()
    var problem by remember { mutableStateOf<String?>(null) }
    var isAsking by remember { mutableStateOf(false) }
    val turnOn = rememberTurnOnFingerprint(onProblem = { problem = it }, onDone = {})
    if (!hasFingerprint && !graph.fingerprintKey.isAvailable) {
        Hint("To unlock with a fingerprint, first add one in the settings of Android.", Modifier.padding(vertical = 8.dp))
        return
    }
    SwitchRow("Unlock with your fingerprint", "The master password is still needed every ${Vault.PASSWORD_DAYS} days, so that you do not forget it.", hasFingerprint) { isOn ->
        problem = null
        if (isOn) isAsking = true else scope.launch {
            try {
                graph.vault.removeFingerprint()
            } catch (e: IOException) {
                problem = e.reason("This could not be saved")
            }
        }
    }
    problem?.let { Problem(it, Modifier.padding(bottom = 8.dp)) }
    if (isAsking) {
        PasswordQuestion(onDismiss = { isAsking = false }) {
            isAsking = false
            turnOn()
        }
    }
}

/** Somebody else may have a fingerprint on this phone as well. An open vault must not be enough for them to let themselves in later. */
@Composable
private fun PasswordQuestion(onDismiss: () -> Unit, onRight: () -> Unit) {
    val scope = rememberCoroutineScope()
    val master = rememberMasterPassword()
    var isChecking by remember { mutableStateOf(false) }

    fun check() {
        if (!master.canTry || isChecking) return
        isChecking = true
        scope.launch {
            val isRight = master.check()
            isChecking = false
            master.text.forget()
            if (isRight) onRight()
        }
    }

    Question(
        "First your master password", "After this, every fingerprint that is on this phone opens the vault.", action = "Continue", onDismiss = onDismiss, isEnabled = master.canTry && !isChecking,
        content = { MasterPasswordField(master, isEnabled = !isChecking, onDone = ::check) }, onAction = ::check,
    )
}

@Composable
private fun LockAfterDialog(now: LockAfter, onDismiss: () -> Unit, onChoose: (LockAfter) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lock the vault") },
        text = {
            Column(Modifier.selectableGroup()) {
                LockAfter.entries.forEach { choice ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().selectable(choice == now, role = Role.RadioButton) { onChoose(choice) }.heightIn(min = 48.dp),
                    ) {
                        RadioButton(choice == now, onClick = null, Modifier.padding(end = 16.dp))
                        Text(choice.title)
                    }
                }
                Hint("It also locks when the screen goes off.", Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

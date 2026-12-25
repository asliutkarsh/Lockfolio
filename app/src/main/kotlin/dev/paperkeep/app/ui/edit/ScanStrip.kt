package dev.paperkeep.app.ui.edit

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.capture.Capture
import dev.paperkeep.app.ui.Banner
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.PrivateMenu
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.Question
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.scan.ScanTile
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.core.Scan
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The scans of a draft, and the three ways to get more of them. [onBusy] is while one of them is being encrypted. */
@Composable
fun ScanStrip(vault: OpenVault, draftId: String, scans: List<Scan>, pages: Pages, capture: Capture, isBusy: Boolean, onBusy: (Boolean) -> Unit, onView: (Scan) -> Unit) {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var hasNoScanner by remember { mutableStateOf(false) }
    var isOriginalLeft by remember { mutableStateOf(false) }

    LaunchedEffect(draftId) {
        snapshotFlow { capture.arriving }.filter { it.draftId == draftId && it.imports.isNotEmpty() }.collect { arriving ->
            onBusy(true)
            problem = null
            try {
                problem = capture.takeIn(vault, draftId)
                if (arriving.imports.any { !it.isTemporary }) isOriginalLeft = true
            } finally {
                onBusy(false)
            }
        }
    }

    fun pickPhotos() {
        problem = if (capture.pickPhotos(draftId)) null else "There is no app for choosing photos on this phone"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scans.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                scans.forEach { scan -> EditableTile(vault, draftId, scan, pages, onView) }
            }
        }
        if (isBusy) Working("Encrypting", Modifier.padding(vertical = 8.dp))
        problem?.let { Problem(it) }
        if (isOriginalLeft) {
            Banner(R.drawable.ic_warning, "The copy in here is encrypted, but the original is still where it was, and other apps can see it. If you do not need it there, delete it, and empty the bin of your gallery.", action = "OK", onAction = { isOriginalLeft = false })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddScan(R.drawable.ic_scan, "Scan", Modifier.weight(1f), !isBusy) { scope.launch { if (activity == null || !capture.scan(activity, draftId)) hasNoScanner = true } }
            AddScan(R.drawable.ic_photo, "Photos", Modifier.weight(1f), !isBusy, ::pickPhotos)
            AddScan(R.drawable.ic_file, "Files", Modifier.weight(1f), !isBusy) { problem = if (capture.pickFiles(draftId)) null else "There is no app for choosing files on this phone" }
        }
    }

    if (hasNoScanner) {
        Question(
            "There is no scanner on this phone",
            "The scanner is a part of Google Play services, and needs a phone with enough memory. You can take a photo with your camera app instead, and choose it here.",
            action = "Choose photos", onDismiss = { hasNoScanner = false },
        ) {
            hasNoScanner = false
            pickPhotos()
        }
    }
}

@Composable
private fun AddScan(icon: Int, label: String, modifier: Modifier, isEnabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick, modifier.heightIn(min = 64.dp), enabled = isEnabled, shape = RoundedCornerShape(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp))
            Text(label, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun EditableTile(vault: OpenVault, draftId: String, scan: Scan, pages: Pages, onView: (Scan) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    var isNaming by remember { mutableStateOf(false) }
    Box {
        ScanTile(pages, scan, action = "Change") { isOpen = true }
        PrivateMenu(isOpen, onDismiss = { isOpen = false }) {
            DropdownMenuItem(text = { Text("View") }, onClick = { isOpen = false; onView(scan) })
            DropdownMenuItem(text = { Text("Rename") }, onClick = { isOpen = false; isNaming = true })
            DropdownMenuItem(text = { Text("Remove") }, onClick = { isOpen = false; vault.changeScans(draftId) { scans -> scans.filter { it.id != scan.id } } })
        }
    }
    if (isNaming) {
        val name = remember { TextFieldState(scan.name) }
        Question(
            "Rename this scan", null, action = "Rename", onDismiss = { isNaming = false }, isEnabled = name.text.isNotBlank(),
            content = {
                OutlinedTextField(name, lineLimits = TextFieldLineLimits.SingleLine, label = { Text("Name") }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
                Hint("Such as Front, Back or Receipt", Modifier.padding(top = 4.dp))
            },
        ) {
            isNaming = false
            vault.changeScans(draftId) { scans -> scans.map { if (it.id == scan.id) it.copy(name = name.text.trim().toString()) else it } }
        }
    }
}

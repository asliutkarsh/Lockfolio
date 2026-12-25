package dev.lockfolio.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import dev.lockfolio.app.R
import dev.lockfolio.app.ui.Hint
import dev.lockfolio.app.ui.PageRow
import dev.lockfolio.app.ui.ScrollingPage
import dev.lockfolio.app.ui.SectionTitle

private class Library(val name: String, val owner: String, val licence: Int = R.raw.licence_apache)

private val LIBRARIES = listOf(
    Library("Kotlin, coroutines and serialization", "JetBrains"),
    Library("Jetpack Compose, Room, WorkManager and other parts of AndroidX", "The Android Open Source Project"),
    Library("SQLCipher", "Zetetic", R.raw.licence_sqlcipher),
    Library("OpenSSL, inside SQLCipher", "The OpenSSL Project"),
    Library("Argon2Kt", "Daniel Hugenroth", R.raw.licence_argon2kt),
    Library("Argon2, inside Argon2Kt", "Daniel Dinu, Dmitry Khovratovich, Jean-Philippe Aumasson and Samuel Neves"),
    Library("Tink, Gson and a few small libraries that come with them", "Google"),
    Library("Protocol Buffers, inside Tink", "Google", R.raw.licence_protobuf),
    Library("zxcvbn4j", "Nulab", R.raw.licence_zxcvbn4j),
    Library("Material Symbols", "Google"),
)

/** The texts are inside the app, because reading them should not take a connection. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    var open by remember { mutableStateOf<Library?>(null) }
    val shown = open
    if (shown != null) {
        BackHandler { open = null }
        val resources = LocalResources.current
        ScrollingPage(shown.name, onBack = { open = null }) {
            Text(remember { resources.openRawResource(shown.licence).bufferedReader().use { it.readText() } }, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val app = stringResource(R.string.app_name)
    ScrollingPage("Licences", onBack) {
        PageRow("$app itself", "Free and open source, under the Apache License 2.0") { open = Library(app, "") }
        SectionTitle("Built with")
        LIBRARIES.forEach { library -> PageRow(library.name, library.owner) { open = library } }
        SectionTitle("Not open source")
        Hint("The document scanner is a part of Google Play services, and so is the small library that opens it. They are under the ML Kit Terms of Service of Google. Without them, everything else still works.")
    }
}

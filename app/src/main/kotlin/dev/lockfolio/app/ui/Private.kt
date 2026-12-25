package dev.lockfolio.app.ui

import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView

/**
 * Keeps other apps from what is in this window. Autofill learns nothing, and from Android 14 on, only screen readers and the
 * like get to know what it says, and not any other app that calls itself an accessibility service.
 */
fun View.keepPrivate() {
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
}

/** Every dialog and every menu is a window of its own. From the activity they only take over that nobody can make screenshots, so all of them need this. */
@Composable
fun PrivateWindow() {
    val view = LocalView.current
    SideEffect { view.rootView.keepPrivate() }
}

@Composable
fun PrivateDialog(title: String, onDismiss: () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null, content: (@Composable () -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            PrivateWindow()
            Text(title)
        },
        text = content,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    )
}

@Composable
fun PrivateMenu(isOpen: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(isOpen, onDismissRequest = onDismiss) {
        PrivateWindow()
        content()
    }
}

package dev.paperkeep.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.paperkeep.app.graph

/** Whether Android shows the reminders, and the way to change that. */
@Stable
class NotificationAccess(private val context: Context) {
    var isAllowed by mutableStateOf(context.graph.reminders.isAllowed)
        private set
    internal var ask: () -> Unit = {}

    fun turnOn() = ask()

    internal fun refresh() {
        isAllowed = context.graph.reminders.isAllowed
    }

    internal fun openSettings() {
        context.graph.autoLock.expectReturn()
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
}

@Composable
fun rememberNotificationAccess(): NotificationAccess? {
    val activity: Activity = LocalActivity.current ?: return null
    val access = remember(activity) { NotificationAccess(activity) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { isGranted ->
        access.refresh()
        // Android asks twice at most. After that, only its settings are left.
        if (!isGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) access.openSettings()
    }
    access.ask = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else access.openSettings() }
    LifecycleResumeEffect(access) {
        access.refresh()
        onPauseOrDispose { }
    }
    return access
}

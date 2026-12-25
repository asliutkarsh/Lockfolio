package dev.paperkeep.app.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.paperkeep.app.graph

class MainActivity : ComponentActivity() {
    /** What a notification was about. It opens once the vault does. */
    private var wanted by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no recording, and nothing to see in the list of recent apps. Dialogs take this over from the activity.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Screen readers and the like still see everything, but not any other app that calls itself an accessibility service.
            window.decorView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent { PaperkeepTheme { PaperkeepUi(wanted, onOpened = { wanted = null }) } }
    }

    override fun onStart() {
        super.onStart()
        graph.autoLock.returned()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) graph.autoLock.left()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        graph.autoLock.touched()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The bars of the system have other colours at night.
        enableEdgeToEdge()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        wanted = intent.data?.takeIf { it.scheme == ITEM }?.schemeSpecificPart ?: return
    }

    companion object {
        private const val ITEM = "item"

        /** Opens the app, and one item in it once it is unlocked. */
        fun open(context: Context, item: String?): PendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setData(item?.let { Uri.fromParts(ITEM, it, null) }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

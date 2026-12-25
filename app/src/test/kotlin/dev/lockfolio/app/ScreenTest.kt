package dev.lockfolio.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withTranslation
import dev.lockfolio.app.ui.MainActivity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** For walking through the app the way an owner does. The pictures end up in `app/build/screens`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-notnight-xhdpi")
abstract class ScreenTest {
    private companion object {
        /** What the guidelines for accessibility (WCAG AA) ask of text of an ordinary size. */
        const val READABLE = 4.5f
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    protected val app = TestApp.instance
    protected val graph get() = app.graph
    protected val vault get() = graph.vault

    /** An app that is in use already. */
    protected fun moveIn() {
        app.fingerprint.isAvailable = false
        runBlocking { vault.create(PASSWORD) { Household.moveInto(it) } }
        waitFor("Expiring soon")
    }

    protected fun lock() {
        rule.runOnUiThread { vault.lock() }
        waitFor("Unlock")
    }

    protected fun unlock(password: String = PASSWORD) {
        type("Master password", password)
        tap("Unlock")
    }

    protected fun until(condition: () -> Boolean) = rule.waitUntil(10_000, condition)
    protected fun waitFor(text: String) = until { isThere(text) }
    protected fun waitForPart(text: String) = until { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    protected fun waitForIcon(label: String) = until { rule.onAllNodesWithContentDescription(label, substring = true).fetchSemanticsNodes().isNotEmpty() }
    protected fun waitUntilGone(text: String) = until { !isThere(text) }
    protected fun isThere(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    protected fun tap(text: String) = rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().inPrivate().performClick()

    /** For what may be further down on the page. */
    protected fun scrollAndTap(text: String) = rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().performScrollTo().inPrivate().performClick()
    protected fun tapIcon(label: String) = rule.onNodeWithContentDescription(label).inPrivate().performClick()

    /** Every dialog and every menu is a window of its own, and none of them may tell other apps what is in it. */
    private fun SemanticsNodeInteraction.inPrivate() = apply {
        val window = (fetchSemanticsNode().root as ViewRootForTest).view.rootView
        assertTrue("Accessibility services can read this window", window.isAccessibilityDataSensitive)
        assertEquals("Autofill can read this window", View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, window.importantForAutofill)
        assertNotEquals("Other apps can take a picture of this window", 0, (window.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    protected fun field(label: String): SemanticsMatcher = hasSetTextAction() and hasText(label)
    protected fun type(label: String, text: String) = rule.onNode(field(label)).performScrollTo().performTextInput(text)
    protected fun retype(label: String, text: String) = rule.onNode(field(label)).performTextReplacement(text)

    /** What a screen reader gets, and so does any other app that calls itself one. */
    protected fun told(label: String): String {
        val node = rule.onNode(field(label)).fetchSemanticsNode()
        return (node.root as ViewRootForTest).view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.id)!!.text.toString()
    }

    protected fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** Gives back what the file picker of Android would. */
    protected fun choose(file: File) {
        until { shadowOf(rule.activity).peekNextStartedActivityForResult() != null }
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))) }
        rule.waitForIdle()
    }

    protected fun capture(name: String) {
        // Pictures are decoded in the background, so give them a moment to arrive.
        repeat(6) { Thread.sleep(60); rule.waitForIdle() }
        rule.runOnUiThread {
            val window = rule.activity.window
            val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, bitmap, {}, Handler(Looper.getMainLooper()))
            // Dialogs, sheets and menus are windows of their own.
            val canvas = Canvas(bitmap)
            WindowInspector.getGlobalWindowViews().filter { it != window.decorView && it.isShown }.forEach { view ->
                val look = view.layoutParams as WindowManager.LayoutParams
                if (look.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) canvas.drawColor(Color.argb((look.dimAmount * 255).toInt(), 0, 0, 0))
                val place = IntArray(2).also(view::getLocationOnScreen)
                canvas.withTranslation(place[0].toFloat(), place[1].toFloat()) { view.draw(this) }
            }
            File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertReadable(name, bitmap)
        }
    }

    /** Text in the colour of what is behind it is still there for every other test, just not for the owner. */
    private fun assertReadable(name: String, picture: Bitmap) {
        // Whatever is below a dialog, a sheet or a menu is meant to fade.
        val top = WindowInspector.getGlobalWindowViews().last { it.isShown }
        val place = IntArray(2).also(top::getLocationOnScreen)
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        val faint = texts.filter { (it.root as ViewRootForTest).view.rootView === top && !it.isDisabled }.mapNotNull { node ->
            val all = node.boundsInWindow.translate(place[0].toFloat(), place[1].toFloat())
            val seen = all.intersect(Rect(0f, 0f, picture.width.toFloat(), picture.height.toFloat()))
            // Nobody can read what is only just coming up from below, or has gone below the bar with the title.
            if (seen.width < 1 || seen.height < node.size.height * 0.9f || node.isScrolled && seen.top < with(rule.density) { 64.dp.toPx() }) return@mapNotNull null
            val pixels = IntArray(seen.width.toInt() * seen.height.toInt())
            picture.getPixels(pixels, 0, seen.width.toInt(), seen.left.toInt(), seen.top.toInt(), seen.width.toInt(), seen.height.toInt())
            val light = pixels.map { Color.luminance(it) }
            val contrast = (light.max() + 0.05f) / (light.min() + 0.05f)
            "%s: %.1f".format(node.config[SemanticsProperties.Text].joinToString(), contrast).takeIf { contrast < READABLE }
        }
        assertEquals("What can hardly be read in $name.png, and its contrast", emptyList<String>(), faint)
    }

    private val SemanticsNode.around get() = generateSequence(this) { it.parent }
    private val SemanticsNode.isDisabled get() = around.any { SemanticsProperties.Disabled in it.config }
    private val SemanticsNode.isScrolled get() = around.any { node -> node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { it.value() > 0 } == true }
}

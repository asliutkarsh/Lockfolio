package dev.lockfolio.app.ui.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lockfolio.app.R
import dev.lockfolio.app.ui.Hint
import dev.lockfolio.app.ui.icon
import dev.lockfolio.app.ui.tint
import dev.lockfolio.core.ItemType

/** The first thing there is to see: what the app does, and that it never goes online. */
@Composable
fun Welcome(onStart: () -> Unit, onRestore: () -> Unit) {
    SetupPage(
        onBack = null,
        actions = {
            Button(onStart, WideButton) { Text("Get started") }
            TextButton(onRestore, WideButton) { Text("Restore from a backup") }
        },
    ) { screen ->
        // Only if there is room left for it. The words and the buttons matter more, and they are as large as the owner wants them.
        val words = 490.dp * LocalDensity.current.fontScale
        if (screen >= words + 200.dp) Pocket(Modifier.padding(top = 8.dp, bottom = 16.dp).align(Alignment.CenterHorizontally))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Text("Your documents, locked away on this phone", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        }
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(20.dp)) {
            Promise(R.drawable.ic_encrypted, "Everything is encrypted", "IDs, cards, policies and warranties. Only your password or fingerprint opens them.")
            Promise(R.drawable.ic_offline, "It never goes online", "The app does not have the permission for that, so Android itself stops it.")
            Promise(R.drawable.ic_notifications, "It reminds you in time", "You hear from it before anything expires.")
        }
    }
}

@Composable
private fun Promise(icon: Int, title: String, text: String) {
    Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Hint(text)
        }
    }
}

/** Papers that slide into a locked pocket, in the colours that they have everywhere in the app. */
@Composable
private fun Pocket(modifier: Modifier = Modifier) {
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, tween(durationMillis = 700)) }
    Box(modifier.size(240.dp, 176.dp), contentAlignment = Alignment.TopCenter) {
        Paper(ItemType.IDENTITY, angle = -11f, x = (-58).dp, y = 18.dp) { arrival.value }
        Paper(ItemType.WARRANTY, angle = 11f, x = 58.dp, y = 18.dp) { arrival.value }
        Paper(ItemType.CARD, angle = 0f, x = 0.dp, y = 0.dp) { arrival.value }
        Image(painterResource(R.drawable.pocket), contentDescription = null, Modifier.align(Alignment.BottomCenter).size(240.dp, 100.dp))
    }
}

@Composable
private fun Paper(type: ItemType, angle: Float, x: Dp, y: Dp, arrival: () -> Float) {
    val tint = type.tint
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        // On the side that the paper in the middle does not cover.
        horizontalAlignment = if (x > 0.dp) Alignment.End else Alignment.Start,
        modifier = Modifier.offset(x, y)
            .graphicsLayer {
                alpha = arrival()
                rotationZ = angle * arrival()
                translationY = (arrival() - 1) * 40.dp.toPx()
            }
            // The edge keeps papers apart that lie on top of each other.
            .size(96.dp, 128.dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(14.dp)).padding(2.dp)
            .background(tint.paper, RoundedCornerShape(12.dp)).padding(12.dp),
    ) {
        Icon(painterResource(type.icon), contentDescription = null, Modifier.size(28.dp), tint = tint.ink)
        for (width in listOf(56.dp, 36.dp)) Box(Modifier.size(width, 4.dp).background(tint.ink.copy(alpha = 0.4f), CircleShape))
    }
}

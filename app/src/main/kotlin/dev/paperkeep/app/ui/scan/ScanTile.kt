package dev.paperkeep.app.ui.scan

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.core.Scan
import java.io.IOException

val TILE = 128.dp

/** The first page of a scan, small, and what it is called. */
@Composable
fun ScanTile(pages: Pages, scan: Scan, action: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val size = with(LocalDensity.current) { TILE.roundToPx() }
    val picture by produceState<Bitmap?>(null, scan.id) {
        value = try { pages.picture(scan, 0, size) } catch (_: IOException) { null }
    }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.width(TILE).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = action, role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(TILE).clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            picture?.let { Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit) }
                ?: Icon(painterResource(if (scan.isPdf) R.drawable.ic_pdf else R.drawable.ic_photo), contentDescription = null, Modifier.size(32.dp), tint = colors.onSurfaceVariant)
            if (scan.isPdf && picture != null) {
                Icon(
                    painterResource(R.drawable.ic_pdf), contentDescription = "PDF", tint = colors.onSecondaryContainer,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(colors.secondaryContainer, RoundedCornerShape(6.dp)).padding(3.dp).size(18.dp),
                )
            }
        }
        Text(scan.name, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

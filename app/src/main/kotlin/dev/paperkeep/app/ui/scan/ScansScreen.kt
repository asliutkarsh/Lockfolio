package dev.paperkeep.app.ui.scan

import android.graphics.Bitmap
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.IconAction
import dev.paperkeep.app.ui.Question
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.core.Item
import dev.paperkeep.core.Scan
import java.io.IOException
import kotlinx.coroutines.launch

/** One page of one scan. */
private class ScanPage(val scan: Scan, val number: Int, val of: Int) {
    val title get() = if (of == 1) scan.name else "${scan.name}, page ${number + 1} of $of"
}

/** The scans of an item, full screen, as they would be shown at a counter. All their pages lie next to each other. */
@Composable
fun ScansScreen(vault: OpenVault, id: String, scanId: String, pages: Pages, onBack: () -> Unit) {
    // It may be a scan of the item, or one that was only just added to its draft.
    val item = remember { listOfNotNull(vault[id], vault.drafts.value[id]).find { item -> item.scans.any { it.id == scanId } } }
    if (item == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val all by produceState<List<ScanPage>?>(null) {
        value = item.scans.flatMap { scan ->
            val count = try { pages.count(scan) } catch (_: IOException) { 1 }
            List(count) { ScanPage(scan, it, count) }
        }
    }
    Showing()
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        all?.let { Viewer(vault, item, it, scanId, pages, onBack) } ?: CircularProgressIndicator(color = Color.White)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Viewer(vault: OpenVault, item: Item, all: List<ScanPage>, scanId: String, pages: Pages, onBack: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val pager = rememberPagerState(initialPage = all.indexOfFirst { it.scan.id == scanId }.coerceAtLeast(0)) { all.size }
    val now = all[pager.currentPage.coerceIn(all.indices)]
    val zooms = remember { mutableMapOf<Int, Zoom>() }
    val zoom = zooms.getOrPut(pager.settledPage) { Zoom() }
    var isBare by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<Scan?>(null) }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoom.isZoomed) { index ->
            PageView(pages, all[index], zooms.getOrPut(index) { Zoom() }, onTap = { isBare = !isBare })
        }
        AnimatedVisibility(!isBare, enter = fadeIn(), exit = fadeOut()) {
            TopAppBar(
                title = { Text(now.title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconAction(R.drawable.ic_back, "Back", onClick = onBack) },
                actions = {
                    if (all.size > 1) Text("${pager.currentPage + 1}/${all.size}", Modifier.padding(horizontal = 8.dp))
                    IconAction(R.drawable.ic_share, "Share this scan") { sharing = now.scan }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.6f), titleContentColor = Color.White, navigationIconContentColor = Color.White, actionIconContentColor = Color.White),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp))
    }

    sharing?.let { scan ->
        Question("Share a copy of “${scan.name}”?", "The copy is not encrypted: whoever gets it can see it, and so can the app that you send it with.", action = "Share", onDismiss = { sharing = null }) {
            sharing = null
            scope.launch {
                try {
                    val chooser = graph.sharing.scan(vault, item, scan)
                    graph.autoLock.expectReturn()
                    context.startActivity(chooser)
                } catch (e: IOException) {
                    snackbar.showSnackbar(e.reason("This scan could not be shared"))
                }
            }
        }
    }
}

@Composable
private fun PageView(pages: Pages, page: ScanPage, zoom: Zoom, onTap: () -> Unit) {
    val screen = LocalWindowInfo.current.containerSize
    // Enough to read small print when it is enlarged, and not so much that an older phone runs out of memory.
    val size = remember { (maxOf(screen.width, screen.height) * 3 / 2).coerceIn(1, MOST_PIXELS) }
    var problem by remember { mutableStateOf<String?>(null) }
    val picture by produceState<Bitmap?>(null) {
        try {
            value = pages.picture(page.scan, page.number, size)
        } catch (e: IOException) {
            problem = e.reason("This scan cannot be shown")
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { zoom.area = it }.zoomable(zoom, onTap), contentAlignment = Alignment.Center) {
        val shown = picture
        when {
            shown != null -> {
                zoom.picture = shown.width.toFloat() / shown.height
                Image(shown.asImageBitmap(), contentDescription = page.title, Modifier.fillMaxSize().zoomed(zoom), contentScale = ContentScale.Fit)
            }
            problem != null -> Text(problem.orEmpty(), Modifier.padding(32.dp), color = Color.White, textAlign = TextAlign.Center)
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

private const val MOST_PIXELS = 3200

/** The screen stays on, and the bars of Android are readable on black. */
@Composable
private fun Showing() {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val wasLight = bars.isAppearanceLightStatusBars
        view.keepScreenOn = true
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            view.keepScreenOn = false
            bars.isAppearanceLightStatusBars = wasLight
            bars.isAppearanceLightNavigationBars = wasLight
        }
    }
}

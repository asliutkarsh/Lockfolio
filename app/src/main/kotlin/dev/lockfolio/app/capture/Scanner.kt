package dev.lockfolio.app.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.mlkit.common.MlKit
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlinx.coroutines.suspendCancellableCoroutine

/** The document scanner of Google Play services. It finds the edges of the paper, and runs on the phone. */
class Scanner(private val context: Context) {
    /** Null when this phone has no Play services, or too little memory for the scanner. */
    suspend fun intent(activity: Activity): IntentSender? {
        // Photos from the gallery come in through "Photos", because only then the app knows that the original is still out there.
        val options = GmsDocumentScannerOptions.Builder().setScannerMode(SCANNER_MODE_FULL).setGalleryImportAllowed(false).setPageLimit(MOST_PAGES)
            .setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF).build()
        return try {
            MlKit.initialize(context)
            suspendCancellableCoroutine { waiting ->
                GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                    .addOnSuccessListener { waiting.resume(it) }
                    .addOnFailureListener { waiting.resume(null) }
            }
        } catch (_: RuntimeException) {
            // It throws all kinds of these on phones where something of it is missing.
            null
        }
    }

    /** A card has two sides, and each becomes a picture. A document with more pages stays together as a PDF. */
    fun result(data: Intent?): List<Import> {
        val result = GmsDocumentScanningResult.fromActivityResultIntent(data) ?: return emptyList()
        val pages = result.pages.orEmpty()
        val pdf = result.pdf
        return if (pdf != null && (pages.size > 2 || pages.isEmpty())) listOf(Import(pdf.uri.toString(), isTemporary = true)) else pages.map { Import(it.imageUri.toString(), isTemporary = true) }
    }

    /** The scanner leaves its pictures in the cache of this app, and they are not encrypted. */
    fun clear(olderThan: Duration = Duration.ZERO) {
        val limit = System.currentTimeMillis() - olderThan.inWholeMilliseconds
        File(context.cacheDir, "mlkit_docscan_ui_client").walkBottomUp().filter { it.isDirectory || it.lastModified() <= limit }.forEach(File::delete)
    }

    private companion object {
        const val MOST_PAGES = 50
    }
}

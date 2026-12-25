package dev.lockfolio.app.share

import android.content.Context
import android.content.Intent
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.Pages
import dev.lockfolio.app.vault.PlainFiles
import dev.lockfolio.app.vault.keptOpen
import dev.lockfolio.core.Item
import dev.lockfolio.core.Scan
import dev.lockfolio.core.backup.fileName
import dev.lockfolio.core.vault.FileCipher
import dev.lockfolio.core.vault.randomBytes
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hands a scan or an item to another app. Until that app reads it, it stays encrypted. */
class Sharing(context: Context, private val shares: Shares, private val plain: PlainFiles) {
    private val folder = File(context.cacheDir, "shared")

    suspend fun scan(vault: OpenVault, item: Item, scan: Scan): Intent {
        val name = "${fileName("${item.title} - ${scan.name}")}.${scan.fileName.substringAfterLast('.')}"
        return shares.offer(name, scan.mime, scan.size, vault.opener(scan))
    }

    suspend fun item(vault: OpenVault, item: Item, withSecrets: Boolean): Intent = withContext(Dispatchers.IO) {
        clear(olderThan = Shares.VALID_FOR)
        folder.mkdirs()
        val file = File(folder, UUID.randomUUID().toString())
        // Only this process ever knows the key, so nobody can read what is left of the file later on.
        val cipher = FileCipher(randomBytes(), "shared".toByteArray())
        file.outputStream().use { output -> cipher.encrypting(output.keptOpen()).use { ItemPdf(Pages(vault, plain)).write(it, item, withSecrets) } }
        val open = { cipher.decrypting(Files.newByteChannel(file.toPath())) }
        shares.offer("${fileName(item.title)}.pdf", Scan.PDF, open().use { it.size() }, open)
    }

    /** Nobody can read these files once their share is over, but they take up space. */
    fun clear(olderThan: Duration = Duration.ZERO) {
        val limit = System.currentTimeMillis() - olderThan.inWholeMilliseconds
        folder.listFiles().orEmpty().filter { it.lastModified() <= limit }.forEach(File::delete)
    }
}

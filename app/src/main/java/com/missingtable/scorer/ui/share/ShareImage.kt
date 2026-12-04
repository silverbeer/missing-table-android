package com.missingtable.scorer.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Hands a PNG to the Android share sheet (SB-2009): Instagram, Messages,
 * Save to Photos, whatever the phone offers.
 *
 * The file goes to the app's cache under `share_cards/` (see
 * res/xml/share_paths.xml), one name per card so a second share of the same
 * card overwrites rather than piles up; the receiving app gets a read grant
 * on that one URI.
 */
object ShareImage {

    fun authority(context: Context): String = "${context.packageName}.sharecards"

    /** Writes [png] as [fileName] in the share folder and returns the file. */
    fun write(context: Context, png: ByteArray, fileName: String): File {
        val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
        return File(dir, fileName).apply { writeBytes(png) }
    }

    /** The chooser for one image. */
    fun intent(context: Context, file: File, title: String): Intent {
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            // The chooser's preview and the grant both ride on ClipData.
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title)
    }

    fun share(context: Context, png: ByteArray, fileName: String, title: String = "Share card") {
        context.startActivity(intent(context, write(context, png, fileName), title))
    }
}

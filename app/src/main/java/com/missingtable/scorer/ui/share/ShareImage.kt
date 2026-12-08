package com.missingtable.scorer.ui.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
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

    /**
     * Puts the image on the clipboard (SB-2089), to paste into Instagram or
     * a message. Apps paste it through the same read-only FileProvider URI.
     */
    fun copy(context: Context, png: ByteArray, fileName: String) {
        val file = write(context, png, fileName)
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, fileName, uri))
    }

    /**
     * Saves the image to Photos, under Pictures/MissingTable (SB-2089). No
     * permission: from Android 10 an app may add its own images. False when
     * it could not be written.
     */
    fun save(context: Context, png: ByteArray, fileName: String): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MissingTable")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return runCatching {
            resolver.openOutputStream(uri)!!.use { it.write(png) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        }.getOrElse {
            resolver.delete(uri, null, null)
            false
        }
    }
}

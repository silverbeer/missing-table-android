package com.missingtable.scorer.ui.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** SB-2009: the PNG reaches the share sheet through the app's FileProvider. */
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class ShareImageTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)

    @Test fun `writes the card to the share folder, overwriting the same card`() {
        ShareImage.write(context, byteArrayOf(9), "mt-1-fest.png")
        val f = ShareImage.write(context, png, "mt-1-fest.png")
        assertEquals(File(context.cacheDir, "share_cards"), f.parentFile)
        assertArrayEquals(png, f.readBytes())
    }

    @Test fun `the chooser sends one PNG with a read grant on the provider's URI`() {
        val f = ShareImage.write(context, png, "mt-1-fest-post.png")
        val chooser = ShareImage.intent(context, f, "Share card")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals(ShareImage.authority(context), uri.authority)
        assertTrue(uri.path!!.endsWith("mt-1-fest-post.png"))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
    }
}

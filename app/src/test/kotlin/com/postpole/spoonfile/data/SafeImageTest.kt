package com.postpole.spoonfile.data

import android.graphics.Bitmap
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class SafeImageTest {
    @Test fun securityExceptionGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw SecurityException("revoked") })
    }

    @Test fun fileNotFoundGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw FileNotFoundException("gone") })
    }

    @Test fun illegalArgumentGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw IllegalArgumentException("bad uri") })
    }

    @Test fun normalImageStillLoads() {
        assertEquals("bitmap", loadOrPlaceholder { "bitmap" })
    }

    @Test fun nullResultStaysPlaceholder() {
        assertNull(loadOrPlaceholder<String> { null })
    }

    @Test fun handledFailuresAreReported_successIsNot() {
        val reported = mutableListOf<Throwable>()
        assertEquals("ok", loadOrPlaceholder(reported::add) { "ok" })
        assertNull(loadOrPlaceholder<String>(reported::add) { throw FileNotFoundException("gone") })
        assertEquals(1, reported.size)
    }

    @Test fun unrelatedErrorsAreNotSwallowed() {
        assertThrows(IllegalStateException::class.java) { loadOrPlaceholder<String> { throw IllegalStateException() } }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThumbnailDecodeTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun writeJpeg(dir: File, name: String, w: Int, h: Int) {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 50, it) }
        bitmap.recycle()
    }

    @Test fun largePhotoDecodesNearDisplaySize() {
        val dir = tmp.newFolder("images")
        writeJpeg(dir, "big.jpg", 4000, 3000)
        val bitmap = ImageStore(dir).decode("big.jpg", 480)!!
        val longEdge = max(bitmap.width, bitmap.height)
        assertTrue("long edge $longEdge should be 480..960, not full size", longEdge in 480..960)
        assertEquals(4, bitmap.width * 3 / bitmap.height) // aspect ratio kept (4:3)
    }

    @Test fun secondDecodeComesFromCache() {
        val dir = tmp.newFolder("images")
        writeJpeg(dir, "a.jpg", 1000, 800)
        val store = ImageStore(dir)
        val first = store.decode("a.jpg", 160)!!
        File(dir, "a.jpg").writeBytes(ByteArray(0)) // file now unreadable, only the cache can answer
        assertSame(first, store.decode("a.jpg", 160))
    }

    @Test fun deleteDropsTheCachedThumbnail() {
        val dir = tmp.newFolder("images")
        writeJpeg(dir, "a.jpg", 1000, 800)
        val store = ImageStore(dir)
        store.decode("a.jpg", 160)!!
        store.delete("a.jpg")
        assertNull(store.decode("a.jpg", 160))
    }

    @Test fun corruptFileGivesPlaceholder() {
        val dir = tmp.newFolder("images")
        File(dir, "bad.jpg").writeText("not an image")
        assertNull(ImageStore(dir).decode("bad.jpg", 160))
    }

    @Test fun missingFileGivesPlaceholder() {
        assertNull(ImageStore(tmp.newFolder("images")).decode("nope.jpg", 160))
    }
}

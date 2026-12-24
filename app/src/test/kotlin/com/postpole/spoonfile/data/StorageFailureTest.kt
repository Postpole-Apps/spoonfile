package com.postpole.spoonfile.data

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.importer.ocr.FileScanCache
import com.postpole.spoonfile.ui.share.RecipeCardRenderer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Disk-full and unwritable-folder handling: no throw past the boundary, no partial file, one fixed-tag report. */
@RunWith(RobolectricTestRunner::class)
class StorageFailureTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val crash = FakeCrashReporter()

    private fun bitmap() = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)

    private fun jpegBytes(): ByteArray =
        ByteArrayOutputStream().also { bitmap().compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    /** A "folder" that is really a regular file: nothing can be created inside it, even when running as root. */
    private fun blockedDir(name: String) = tmp.newFile(name)

    // --- writeAtomically ---

    @Test fun writeAtomically_success_writesTarget_andLeavesNoTemp() {
        val target = File(tmp.root, "a.bin")
        writeAtomically(target) { it.write(byteArrayOf(1, 2, 3)) }
        assertEquals(listOf<Byte>(1, 2, 3), target.readBytes().toList())
        assertEquals(listOf("a.bin"), tmp.root.list()!!.toList())
    }

    @Test fun writeAtomically_failure_removesTemp_andKeepsOldFile() {
        val target = File(tmp.root, "a.bin").apply { writeBytes(byteArrayOf(9)) }
        try {
            writeAtomically(target) { out ->
                out.write(1)
                throw IOException("disk full")
            }
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertEquals(listOf<Byte>(9), target.readBytes().toList())
        assertEquals(listOf("a.bin"), tmp.root.list()!!.toList())
    }

    @Test fun writeAtomically_securityException_becomesIOException() {
        try {
            writeAtomically(File(tmp.root, "b.bin")) { throw SecurityException("denied") }
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertTrue(tmp.root.list()!!.isEmpty())
    }

    // --- ImageStore ---

    @Test fun imageStore_saveBitmap_success_writesJpeg() {
        val store = ImageStore(File(tmp.root, "images"))
        val name = store.saveBitmap(bitmap())
        assertTrue(store.resolve(name).length() > 0)
        assertEquals(listOf(name), store.dir.list()!!.toList())
    }

    @Test fun imageStore_saveBitmap_unwritableDir_throwsIOException_noPartialFile() {
        val blocked = blockedDir("images")
        try {
            ImageStore(blocked).saveBitmap(bitmap())
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertTrue(blocked.isFile)
        assertEquals(listOf("images"), tmp.root.list()!!.toList())
    }

    @Test fun imageStore_copy_success_makesSeparateFile() {
        val store = ImageStore(File(tmp.root, "images"))
        val name = store.saveBitmap(bitmap())
        val copy = store.copy(name)
        assertNotNull(copy)
        assertEquals(2, store.dir.list()!!.size)
    }

    // --- RecipeRepository (the layer that returns the handled result and reports) ---

    private fun repo(store: ImageStore): Pair<RecipeRepository, AppDatabase> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        return RecipeRepository(db.recipeDao(), store, Dispatchers.Unconfined, crash) to db
    }

    @Test fun savePhotoFrom_diskFull_givesNull_reportsOneImageSave_leavesNoFile() = runBlocking {
        val blocked = blockedDir("images")
        val (r, db) = repo(ImageStore(blocked))
        assertNull(r.savePhotoFrom { jpegBytes().inputStream() })
        assertEquals(listOf(CrashTags.IMAGE_SAVE), crash.tags)
        assertEquals(listOf("images"), tmp.root.list()!!.toList())
        db.close()
    }

    @Test fun savePhoto_diskFull_givesNull_reportsOneImageSave() = runBlocking {
        val (r, db) = repo(ImageStore(blockedDir("images")))
        assertNull(r.savePhoto(jpegBytes()))
        assertEquals(listOf(CrashTags.IMAGE_SAVE), crash.tags)
        db.close()
    }

    @Test fun savePhotoFrom_success_behavesAsBefore_andReportsNothing() = runBlocking {
        val dir = File(tmp.root, "images")
        val (r, db) = repo(ImageStore(dir))
        val name = r.savePhotoFrom { jpegBytes().inputStream() }
        assertNotNull(name)
        assertEquals(listOf(name), dir.list()!!.toList())
        assertTrue(crash.reports.isEmpty())
        db.close()
    }

    // --- Recipe card cache ---

    @Test fun writeToCache_unwritable_throwsIOException_andLeavesNothing() {
        val cache = tmp.newFolder("cache")
        File(cache, "cards").writeText("not a folder")
        try {
            RecipeCardRenderer.writeToCache(cache, bitmap())
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertEquals(listOf("cards"), cache.list()!!.toList())
    }

    @Test fun writeToCache_success_leavesOnlyThePng() {
        val cache = tmp.newFolder("cache2")
        val file = RecipeCardRenderer.writeToCache(cache, bitmap())
        assertTrue(file.length() > 0)
        assertEquals(listOf(file.name), File(cache, "cards").list()!!.toList())
    }

    // --- Scan cache ---

    @Test fun scanCache_clear_removesFiles_andNeverThrows() {
        val dir = tmp.newFolder("scan")
        File(dir, "page-1.jpg").writeText("x")
        FileScanCache(dir).clear()
        assertFalse(File(dir, "page-1.jpg").exists())
        FileScanCache(File(tmp.root, "missing")).clear()
    }
}

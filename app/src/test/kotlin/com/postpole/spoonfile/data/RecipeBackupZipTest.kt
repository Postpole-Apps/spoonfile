package com.postpole.spoonfile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RecipeBackupZipTest {
    @get:Rule val tmp = TemporaryFolder()

    private val small = BackupLimits(maxJsonBytes = 100, maxImageBytes = 50, maxEntries = 5, maxTotalImageBytes = 120)

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray, limits: BackupLimits = small) =
        RecipeBackupZip.read(ByteArrayInputStream(bytes), File(tmp.root, "temp"), limits)

    private fun json(n: Int) = ByteArray(n) { ' '.code.toByte() }

    private fun assertReason(expected: BackupRejection, block: () -> Unit) {
        val e = assertThrows(InvalidBackupException::class.java) { block() }
        assertEquals(expected, e.reason)
    }

    @Test fun read_jsonOverLimit_throwsTooLarge() {
        assertReason(BackupRejection.TOO_LARGE) { read(zipOf("backup.json" to json(101))) }
    }

    @Test fun read_jsonExactlyAtLimit_isAccepted() {
        assertEquals(100, read(zipOf("backup.json" to json(100))).json.length)
        assertEquals(99, read(zipOf("backup.json" to json(99))).json.length)
    }

    @Test fun read_photoOverLimit_throwsTooLarge() {
        assertReason(BackupRejection.TOO_LARGE) { read(zipOf("backup.json" to json(2), "images/a.jpg" to ByteArray(51))) }
    }

    @Test fun read_photoExactlyAtLimit_isAccepted() {
        val c = read(zipOf("backup.json" to json(2), "images/a.jpg" to ByteArray(50), "images/b.jpg" to ByteArray(49)))
        assertEquals(setOf("a.jpg", "b.jpg"), c.imageNames)
        assertEquals(50L, File(tmp.root, "temp/a.jpg").length())
    }

    @Test fun read_moreEntriesThanLimit_throwsTooLarge() {
        val names = (1..6).map { "junk/n$it" to ByteArray(0) }
        assertReason(BackupRejection.TOO_LARGE) { read(zipOf("backup.json" to json(2), *names.take(5).toTypedArray())) }
        assertReason(BackupRejection.TOO_LARGE) { read(zipOf("backup.json" to json(2), *names.toTypedArray())) }
    }

    @Test fun read_exactlyMaxEntries_isAccepted() {
        val names = (1..4).map { "junk/n$it" to ByteArray(0) }
        read(zipOf("backup.json" to json(2), *names.toTypedArray()))
    }

    @Test fun read_totalPhotoBytesOverBudget_throwsTooLarge() {
        fun photos(n: Int) = (1..n).map { "images/p$it.jpg" to ByteArray(40) }.toTypedArray()
        // 3 x 40 = 120 is exactly the budget; a fourth photo crosses it.
        assertEquals(3, read(zipOf("backup.json" to json(2), *photos(3))).imageNames.size)
        assertReason(BackupRejection.TOO_LARGE) { read(zipOf("backup.json" to json(2), *photos(4))) }
    }

    @Test fun read_notAZip_throwsNotBackup() {
        assertReason(BackupRejection.NOT_BACKUP) { read("not a zip".toByteArray()) }
    }

    @Test fun read_missingBackupJson_throwsNotBackup() {
        assertReason(BackupRejection.NOT_BACKUP) { read(zipOf("other.txt" to ByteArray(1))) }
    }

    @Test fun read_traversalAndAbsoluteNames_areRejectedAndWriteNothing() {
        for (bad in listOf("images/../x.jpg", "../x.jpg", "/abs/x.jpg", "images/..\\x.jpg", "..\\x.jpg")) {
            assertReason(BackupRejection.INVALID_DATA) { read(zipOf("backup.json" to json(2), bad to ByteArray(1))) }
            assertFalse(File(tmp.root, "x.jpg").exists())
            assertFalse(File(tmp.root, "abs").exists())
        }
    }

    @Test fun read_nestedOrDotPhotoNames_areIgnoredButCounted() {
        val odd = listOf("images/a/b.jpg", "images/.").map { it to ByteArray(1) }
        val c = read(zipOf("backup.json" to json(2), *odd.toTypedArray()))
        assertTrue(c.imageNames.isEmpty())
        assertTrue(File(tmp.root, "temp").list()!!.isEmpty())
    }

    @Test fun read_zipBomb_withDefaultLimits_isRefusedWithoutWritingItAll() {
        // 17 MB of zeros deflates to a few KB; the photo cap is 16 MB.
        val bomb = zipOf("backup.json" to json(2), "images/bomb.jpg" to ByteArray(17 shl 20))
        assertTrue(bomb.size < 100_000)
        assertReason(BackupRejection.TOO_LARGE) { read(bomb, BackupLimits.DEFAULT) }
        assertTrue(File(tmp.root, "temp/bomb.jpg").length() <= BackupLimits.DEFAULT.maxImageBytes)
    }

    @Test fun read_tooManyEntries_withDefaultLimits_isRefused() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for (i in 0..BackupLimits.DEFAULT.maxEntries) {
                z.putNextEntry(ZipEntry("junk/$i"))
                z.closeEntry()
            }
        }
        assertReason(BackupRejection.TOO_LARGE) { read(out.toByteArray(), BackupLimits.DEFAULT) }
    }

    @Test fun read_defaultLimits_areTheDocumentedOnes() {
        val d = BackupLimits.DEFAULT
        assertEquals(32L * 1024 * 1024, d.maxJsonBytes)
        assertEquals(16L * 1024 * 1024, d.maxImageBytes)
        assertEquals(20_000, d.maxEntries)
        assertEquals(1024L * 1024 * 1024, d.maxTotalImageBytes)
    }
}

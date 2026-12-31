package com.postpole.spoonfile.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Size caps for reading an untrusted archive. The parameter on [RecipeBackupZip.read] exists so tests can use small ones. */
internal class BackupLimits(
    val maxJsonBytes: Long,
    val maxImageBytes: Long,
    val maxEntries: Int,
    val maxTotalImageBytes: Long,
) {
    companion object {
        val DEFAULT = BackupLimits(32L shl 20, 16L shl 20, 20_000, 1L shl 30)
    }
}

/**
 * The backup container: a ZIP holding `backup.json` and one `images/<file>` entry per recipe photo.
 * Entry names are never used as paths directly: only a plain file name under `images/` is accepted.
 */
object RecipeBackupZip {
    const val JSON_ENTRY = "backup.json"
    const val IMAGES_PREFIX = "images/"

    /** What [read] found: the raw JSON text and the names of the photo files copied into the temp directory. */
    class Contents(val json: String, val imageNames: Set<String>)

    fun write(out: OutputStream, json: String, images: List<File>) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(JSON_ENTRY))
        zip.write(json.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        for (file in images) {
            zip.putNextEntry(ZipEntry(IMAGES_PREFIX + file.name))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
        out.flush()
    }

    /**
     * Reads the archive; photos are written into [imagesTempDir] (created here). Throws
     * [InvalidBackupException] when the input isn't a usable backup archive, or when it crosses one of
     * the [limits] (reason [BackupRejection.TOO_LARGE]); nothing more is written once a limit is crossed.
     */
    internal fun read(input: InputStream, imagesTempDir: File, limits: BackupLimits = BackupLimits.DEFAULT): Contents {
        var json: String? = null
        val names = LinkedHashSet<String>()
        var entries = 0
        var totalImageBytes = 0L
        imagesTempDir.mkdirs()
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (++entries > limits.maxEntries) throw tooLarge("The archive has too many entries")
                    val name = entry.name.replace('\\', '/')
                    // A file made by this app never has these; refuse it before anything is replaced.
                    if (name.startsWith("/") || '\u0000' in name || name.split('/').any { it == ".." }) {
                        throw InvalidBackupException("Unsafe entry name in the archive")
                    }
                    when {
                        name == JSON_ENTRY -> json = readJson(zip, limits.maxJsonBytes)
                        name.startsWith(IMAGES_PREFIX) -> {
                            val base = name.removePrefix(IMAGES_PREFIX)
                            if (!isPlainFileName(base)) continue
                            val target = File(imagesTempDir, base)
                            var copied = 0L
                            target.outputStream().use { out ->
                                val buf = ByteArray(8192)
                                while (true) {
                                    val n = zip.read(buf)
                                    if (n < 0) break
                                    if (copied + n > limits.maxImageBytes) throw tooLarge("A photo is too large")
                                    if (totalImageBytes + n > limits.maxTotalImageBytes) throw tooLarge("The photos are too large")
                                    copied += n
                                    totalImageBytes += n
                                    out.write(buf, 0, n)
                                }
                            }
                            names += base
                        }
                    }
                }
            }
        } catch (e: ZipException) {
            throw InvalidBackupException("Not a valid backup archive", e)
        } catch (e: IOException) {
            throw InvalidBackupException("Could not read the backup archive", e)
        }
        return Contents(json ?: throw InvalidBackupException("Missing backup.json", reason = BackupRejection.NOT_BACKUP), names)
    }

    fun isPlainFileName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name && '\u0000' !in name

    private fun tooLarge(message: String) = InvalidBackupException(message, reason = BackupRejection.TOO_LARGE)

    private fun readJson(input: InputStream, limit: Long): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw tooLarge("backup.json is too large")
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

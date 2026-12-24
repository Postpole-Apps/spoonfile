package com.postpole.spoonfile.data

import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Writes [target] through a sibling temp file and renames it into place, so a disk-full or other write failure never
 * leaves a half-written [target] (an existing [target] stays as it was). The temp file is always removed on failure.
 * Any [IOException] or [SecurityException] from [write] or the rename surfaces as an [IOException]; nothing else is
 * swallowed.
 */
@Throws(IOException::class)
internal fun writeAtomically(target: File, write: (OutputStream) -> Unit) {
    val temp = File(target.absoluteFile.parentFile, "${target.name}.tmp")
    var done = false
    try {
        temp.outputStream().use { out ->
            write(out)
            out.flush()
        }
        if (!temp.renameTo(target)) throw IOException("Could not move the temp file into place")
        done = true
    } catch (e: SecurityException) {
        throw IOException("Write was not allowed", e)
    } finally {
        if (!done) temp.delete()
    }
}

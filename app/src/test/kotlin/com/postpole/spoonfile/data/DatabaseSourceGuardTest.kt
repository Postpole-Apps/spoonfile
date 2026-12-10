package com.postpole.spoonfile.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private fun mainSources(): File =
    listOf(File("src/main/kotlin"), File("app/src/main/kotlin")).first { it.isDirectory }

/** The schema version declared in `@Database(version = N)`; the annotation is not readable at runtime. */
fun currentVersion(): Int {
    val source = File(mainSources(), "com/postpole/spoonfile/data/AppDatabase.kt").readText()
    return Regex("""version\s*=\s*(\d+)""").find(source)!!.groupValues[1].toInt()
}

/** Reads source text: a user's local recipes must never be wiped by a missing migration. */
class DatabaseSourceGuardTest {
    @Test
    fun noDestructiveMigrationFallbackInMainSources() {
        val offenders = mainSources().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { "fallbackToDestructiveMigration" in it.readText() }
            .map { it.name }
            .toList()
        assertTrue("Destructive migration found in: $offenders", offenders.isEmpty())
    }

    @Test
    fun appModuleBuildsTheDatabaseWithTheFullMigrationList() {
        val module = File(mainSources(), "com/postpole/spoonfile/di/AppModule.kt").readText()
        assertTrue(module.contains("addMigrations(*ALL_MIGRATIONS)"))
        assertFalse(module.contains("fallbackToDestructiveMigration"))
    }
}

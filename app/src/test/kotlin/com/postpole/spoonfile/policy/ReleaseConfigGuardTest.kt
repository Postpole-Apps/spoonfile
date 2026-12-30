package com.postpole.spoonfile.policy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source guards for build and manifest settings that keep the Data safety form and privacy text true
 * ("your data stays on the device"). Backup rules are pinned in `BackupRulesTest`; permissions, exported
 * components and analytics names in `DataSafetyGuardTest`. If one fails, undo the change, or update the
 * test AND the Data safety form and `docs/play-listing.md` together.
 */
class ReleaseConfigGuardTest {
    private fun existing(vararg candidates: String): File = candidates.map { File(it) }.first { it.exists() }

    private fun stripXmlComments(text: String) = text.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

    private fun stripKtsComments(text: String) =
        text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").lines().joinToString("\n") { it.substringBefore("//") }

    private fun manifests(): List<File> = existing("src", "app/src").walkTopDown()
        .filter { it.isFile && it.name == "AndroidManifest.xml" }.toList()

    private val gradle: String by lazy {
        stripKtsComments(existing("build.gradle.kts", "app/build.gradle.kts").readText())
    }

    /** Body of the `release { ... }` build type. */
    private fun releaseBlock(): String {
        val start = Regex("""\n\s*release\s*\{""").find(gradle)
        assertTrue("No release build type in app/build.gradle.kts.", start != null)
        val from = start!!.range.last
        var depth = 0
        for (i in from until gradle.length) {
            when (gradle[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return gradle.substring(from, i)
            }
        }
        error("Unbalanced braces in the release block of app/build.gradle.kts.")
    }

    @Test fun manifestsDoNotAllowCleartextOrSetDebuggable() {
        val all = manifests()
        assertTrue("No AndroidManifest.xml found under src", all.isNotEmpty())
        for (manifest in all) {
            val text = stripXmlComments(manifest.readText())
            assertFalse(
                "${manifest.path} sets usesCleartextTraffic=true. Plain http must stay blocked " +
                    "(link import upgrades or rejects http); re-check the Data safety 'encrypted in transit' answer.",
                Regex("""usesCleartextTraffic\s*=\s*["']true["']""").containsMatchIn(text),
            )
            assertFalse(
                "${manifest.path} sets android:debuggable. Remove it; the build type controls debuggable.",
                text.contains("android:debuggable"),
            )
        }
    }

    @Test fun noNetworkSecurityConfigPermitsCleartext() {
        for (manifest in manifests()) {
            assertFalse(
                "${manifest.path} sets networkSecurityConfig. If you add one it must not permit cleartext: " +
                    "pin it in ReleaseConfigGuardTest and re-check the Data safety 'encrypted in transit' answer.",
                stripXmlComments(manifest.readText()).contains("networkSecurityConfig"),
            )
        }
        val res = existing("src/main/res", "app/src/main/res")
        val configs = res.walkTopDown().filter { it.isFile && it.extension == "xml" }
            .filter { Regex("""<network-security-config|cleartextTrafficPermitted""").containsMatchIn(stripXmlComments(it.readText())) }
            .toList()
        assertTrue("Network security config file(s) found: $configs. Pin them in ReleaseConfigGuardTest.", configs.isEmpty())
    }

    @Test fun releaseBuildIsNotDebuggableAndStaysShrunk() {
        val release = releaseBlock()
        assertFalse(
            "app/build.gradle.kts: release sets isDebuggable = true. Release must not be debuggable.",
            Regex("""isDebuggable\s*=\s*true""").containsMatchIn(release),
        )
        assertTrue(
            "app/build.gradle.kts: release must keep isMinifyEnabled = true (R8 mapping is uploaded to Crashlytics).",
            Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(release),
        )
        assertTrue(
            "app/build.gradle.kts: release must keep isShrinkResources = true.",
            Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(release),
        )
    }

    @Test fun crashlyticsMappingUploadStaysOn() {
        assertTrue(
            "app/build.gradle.kts: firebaseCrashlytics must keep mappingFileUploadEnabled = true (readable crash logs).",
            Regex("""mappingFileUploadEnabled\s*=\s*true""").containsMatchIn(gradle),
        )
    }

    @Test fun targetAndCompileSdkStayAtLeast36() {
        fun value(name: String): Int {
            val match = Regex("""\b$name\s*=\s*(\d+)""").find(gradle)
            assertTrue("app/build.gradle.kts: could not find $name = <number>.", match != null)
            return match!!.groupValues[1].toInt()
        }
        assertTrue("app/build.gradle.kts: compileSdk fell below 36.", value("compileSdk") >= 36)
        assertTrue("app/build.gradle.kts: targetSdk fell below 36 (Play requirement).", value("targetSdk") >= 36)
    }
}

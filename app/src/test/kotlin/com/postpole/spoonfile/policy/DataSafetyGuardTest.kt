package com.postpole.spoonfile.policy

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.lang.reflect.Modifier

/**
 * Source guards for the Play Data safety disclosure (`docs/play-listing.md`, "Data safety answers").
 * If one fails, either undo the change or update the allow-list here AND the Data safety form / listing doc.
 */
@RunWith(RobolectricTestRunner::class)
class DataSafetyGuardTest {
    private val listing: String by lazy {
        listOf(File("../docs/play-listing.md"), File("docs/play-listing.md")).first { it.isFile }.readText()
    }

    private fun existing(vararg candidates: String): File = candidates.map { File(it) }.first { it.exists() }

    private fun requestedPermissions(): Set<String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
    }

    // --- 1. Manifest: permissions and exported components ---

    @Test fun mergedManifestPermissionsAreAllowListed() {
        val unexpected = requestedPermissions() - ALLOWED_PERMISSIONS
        assertTrue(
            "Unexpected permission(s) in the merged manifest: $unexpected. Remove them, or add them to " +
                "ALLOWED_PERMISSIONS in DataSafetyGuardTest.kt and update the Data safety form and docs/play-listing.md.",
            unexpected.isEmpty(),
        )
    }

    @Test fun onlyAllowListedComponentsAreExported() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = context.packageManager.getPackageInfo(context.packageName, flags)
        val exported = buildSet {
            info.activities.orEmpty().filter { it.exported }.forEach { add(it.name) }
            info.services.orEmpty().filter { it.exported }.forEach { add(it.name) }
            info.receivers.orEmpty().filter { it.exported }.forEach { add(it.name) }
            info.providers.orEmpty().filter { it.exported }.forEach { add(it.name) }
        }
        val unexpected = exported - ALLOWED_EXPORTED
        assertTrue(
            "Unexpected exported component(s): $unexpected. Set android:exported=false, or add them to " +
                "ALLOWED_EXPORTED in DataSafetyGuardTest.kt after checking the Data safety form.",
            unexpected.isEmpty(),
        )
    }

    @Test fun adIdStaysDeclaredAndNeverRemoved() {
        assertTrue(
            "AD_ID must stay declared (Data safety says Advertising ID is collected).",
            AD_ID in requestedPermissions(),
        )
        val manifests = existing("src", "app/src").walkTopDown()
            .filter { it.isFile && it.name == "AndroidManifest.xml" }.toList()
        assertTrue("No AndroidManifest.xml found under src", manifests.isNotEmpty())
        val removal = Regex("""tools:node\s*=\s*["']remove["']""")
        for (manifest in manifests) {
            val text = manifest.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            assertFalse(
                "${manifest.path} contains tools:node=remove. AD_ID collection must stay ON; delete that line.",
                removal.containsMatchIn(text),
            )
        }
    }

    // --- 2. Analytics names ---

    private fun constants(type: Class<*>): Set<String> = type.declaredFields
        .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        .map { it.isAccessible = true; it.get(null) as String }
        .toSet()

    @Test fun analyticsEventNamesAreAllowListed() {
        assertEquals(
            "AnalyticsEvents changed. Add/remove the name in ALLOWED_EVENTS in DataSafetyGuardTest.kt, and make " +
                "sure the event carries no user content.",
            ALLOWED_EVENTS.sorted(), constants(AnalyticsEvents::class.java).sorted(),
        )
    }

    @Test fun analyticsParamNamesAreAllowListed() {
        assertEquals(
            "AnalyticsParams changed. Add/remove the name in ALLOWED_PARAMS in DataSafetyGuardTest.kt, and make " +
                "sure the param carries no user content.",
            ALLOWED_PARAMS.sorted(), constants(AnalyticsParams::class.java).sorted(),
        )
    }

    @Test fun noParamNameLooksLikeUserContent() {
        val suspicious = Regex("title|url|note|name|text|ingredient|recipe_|email|query|search", RegexOption.IGNORE_CASE)
        // screen_name is Firebase's standard screen param; it carries a route id, never user text.
        val bad = (constants(AnalyticsParams::class.java) + ALLOWED_PARAMS)
            .filter { suspicious.containsMatchIn(it) && it != "screen_name" }
        assertTrue("Param name(s) look like user content: $bad. Use a type, count or bucket instead.", bad.isEmpty())
    }

    @Test fun noLiteralEventNamesAtCallSites() {
        val root = existing("src/main/kotlin", "app/src/main/kotlin")
        val literal = Regex("""logEvent\(\s*(?:name\s*=\s*)?"([^"]+)"""")
        val offenders = root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> literal.findAll(file.readText()).map { file.name to it.groupValues[1] } }
            .filter { it.second !in ALLOWED_EVENTS }
            .toList()
        assertTrue(
            "logEvent called with a literal name not in ALLOWED_EVENTS: $offenders. Declare it in AnalyticsEvents " +
                "and in ALLOWED_EVENTS in DataSafetyGuardTest.kt.",
            offenders.isEmpty(),
        )
    }

    // --- 3. docs/play-listing.md and the privacy policy URL ---

    @Test fun listingMentionsEveryDeclaredDataType() {
        val text = listing.lowercase()
        val required = listOf("analytics", "crash logs", "device or other ids", "advertising id", "admob")
        val missing = required.filter { it !in text }
        assertTrue(
            "docs/play-listing.md (Data safety answers) does not mention: $missing. Update that section to match " +
                "what the app collects.",
            missing.isEmpty(),
        )
    }

    @Test fun privacyPolicyUrlIsHttpsAndListed() {
        val config = File(existing("src/main/res", "app/src/main/res"), "values/app_config.xml").readText()
        val url = Regex("""name="privacy_policy_url"[^>]*>([^<]*)<""").find(config)?.groupValues?.get(1).orEmpty().trim()
        assertTrue("privacy_policy_url in app_config.xml is empty. Set the policy URL.", url.isNotEmpty())
        assertTrue("privacy_policy_url must be https, was '$url'. Fix app_config.xml.", url.startsWith("https://"))
        assertTrue("docs/play-listing.md must contain the privacy policy URL '$url'. Update the listing doc.", url in listing)
    }

    private companion object {
        const val AD_ID = "com.google.android.gms.permission.AD_ID"

        val ALLOWED_PERMISSIONS = setOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            AD_ID,
            // Library permissions present in the merged manifest today (Play Billing, AdMob / Firebase, WorkManager).
            "com.android.vending.BILLING",
            "android.permission.WAKE_LOCK",
            "android.permission.FOREGROUND_SERVICE",
            "com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE",
            "android.permission.ACCESS_ADSERVICES_AD_ID",
            "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
            "android.permission.ACCESS_ADSERVICES_TOPICS",
            "com.postpole.spoonfile.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )

        val ALLOWED_EXPORTED = setOf(
            "com.postpole.spoonfile.MainActivity",
            // Library components present today. The two Compose ones come from debug-only tooling artifacts.
            "androidx.work.impl.background.systemjob.SystemJobService",
            "androidx.work.impl.diagnostics.DiagnosticsReceiver",
            "androidx.profileinstaller.ProfileInstallReceiver",
            "androidx.compose.ui.tooling.PreviewActivity",
            "androidx.activity.ComponentActivity",
        )

        val ALLOWED_EVENTS = setOf(
            "app_open", "first_launch", "screen_view", "pro_screen_view", "purchase_started", "purchase",
            "purchase_restored", "backup_exported", "backup_imported", "backup_import_rejected",
            "remove_ads_paywall_view", "remove_ads_purchase_start", "remove_ads_purchase_success",
            "remove_ads_purchase_fail", "ad_paywall_entry", "recipe_import", "meal_plan_view", "meal_plan_add",
            "meal_plan_move", "meal_plan_remove_undo", "recipe_duplicated", "meal_plan_shop", "today_plan_tap",
            "cook_again_tap", "recipe_pick", "filter_used", "pro_meter_tap", "empty_state_action", "cook_feedback_saved",
            "cook_feedback_skipped", "cook_text_size", "pro_prompt_shown", "pro_prompt_dismissed",
            "pro_prompt_cta_tap", "review_prompt_requested", "shopping_items_removed", "shopping_remove_undone",
            "shopping_suggestion_tap", "shopping_list_share", "share", "share_footer_toggled", "share_app",
        )

        val ALLOWED_PARAMS = setOf(
            "screen_name", "value", "currency", "item_id", "item_count", "format", "import_source", "result",
            "reason", "product_id", "price_micros", "source", "trigger", "surface", "method", "fields", "target",
            "has_photo", "content_type", "footer",
        )
    }
}

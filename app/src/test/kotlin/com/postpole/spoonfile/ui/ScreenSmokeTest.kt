package com.postpole.spoonfile.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.assertIsDisplayed
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import com.postpole.spoonfile.ads.AdsConfigSource
import com.postpole.spoonfile.ads.StaticAdsConfig
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseStatus
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.CategoryDao
import com.postpole.spoonfile.data.CategoryEntity
import com.postpole.spoonfile.data.MealPlanDao
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.RecipeDao
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingDao
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.data.StepEntity
import com.postpole.spoonfile.di.AppModule
import com.postpole.spoonfile.di.IoDispatcher
import com.postpole.spoonfile.importer.ocr.ContentResolverPagePhotoReader
import com.postpole.spoonfile.importer.ocr.FileScanCache
import com.postpole.spoonfile.importer.ocr.MlKitOcrEngine
import com.postpole.spoonfile.importer.ocr.OcrEngine
import com.postpole.spoonfile.importer.ocr.PagePhotoReader
import com.postpole.spoonfile.importer.ocr.ScanCache
import com.postpole.spoonfile.pro.ProPromptConfigSource
import com.postpole.spoonfile.pro.ProPromptRepository
import com.postpole.spoonfile.pro.ProPromptSignals
import com.postpole.spoonfile.pro.StaticProPromptConfig
import com.postpole.spoonfile.ui.mealplan.MealPlanScreen
import com.postpole.spoonfile.ui.pro.ProScreen
import com.postpole.spoonfile.ui.recipe.CookModeScreen
import com.postpole.spoonfile.ui.recipe.RecipeDetailScreen
import com.postpole.spoonfile.ui.recipe.RecipeEditScreen
import com.postpole.spoonfile.ui.recipes.RecipeListScreen
import com.postpole.spoonfile.ui.settings.CategoriesScreen
import com.postpole.spoonfile.ui.settings.SettingsScreen
import com.postpole.spoonfile.ui.shopping.ShoppingListScreen
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Every screen the app ships that shows recipes, plans, settings or Pro. */
enum class SmokeScreen { RECIPES, DETAIL, EDIT, COOK, SHOPPING, MEAL_PLAN_FREE, MEAL_PLAN_PRO, SETTINGS, CATEGORIES, PRO }

/** The awkward data real users produce. A null [recipe] is the empty app (no data at all). */
class SmokeFixture(val name: String, val recipe: RecipeEntity?, val steps: List<String> = emptyList()) {
    override fun toString() = name
}

private class SmokeGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    @Volatile var owned: List<OwnedPurchase> = emptyList()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = owned
    override fun launchPurchase(activity: Activity, product: BillingProduct) = false
    override suspend fun acknowledge(token: String) = true
}

/**
 * Composes each real screen (with its real ViewModel over an in-memory database) against each fixture and
 * asserts the screen shows what it should for that data: the content, or its empty / not-found / no-steps
 * fallback. A throw while composing, or a missing anchor, fails the build.
 */
@HiltAndroidTest
@UninstallModules(AppModule::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ScreenSmokeTest(private val screen: SmokeScreen, private val fixture: SmokeFixture) {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val rule = createEmptyComposeRule()

    @Inject lateinit var recipes: RecipeRepository
    @Inject lateinit var categories: CategoryDao
    @Inject lateinit var shopping: ShoppingRepository
    @Inject lateinit var mealPlan: MealPlanRepository
    @Inject lateinit var gateway: BillingGateway
    @Inject lateinit var billing: BillingRepository

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var recipeId = 0L

    @Module
    @InstallIn(SingletonComponent::class)
    object TestModule {
        @Provides @Singleton
        fun database(@ApplicationContext context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()

        @Provides fun recipeDao(db: AppDatabase): RecipeDao = db.recipeDao()
        @Provides fun categoryDao(db: AppDatabase): CategoryDao = db.categoryDao()
        @Provides fun shoppingDao(db: AppDatabase): ShoppingDao = db.shoppingDao()
        @Provides fun mealPlanDao(db: AppDatabase): MealPlanDao = db.mealPlanDao()

        @Provides @Singleton
        fun gateway(): BillingGateway = SmokeGateway()

        @Provides @Singleton
        fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
                File(context.cacheDir, "smoke-${System.nanoTime()}.preferences_pb")
            }

        @Provides @Singleton
        fun billing(gateway: BillingGateway, dataStore: DataStore<Preferences>): BillingRepository = BillingRepository(
            gateway = gateway,
            dataStore = dataStore,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            log = {},
        )

        @Provides @IoDispatcher fun io(): CoroutineDispatcher = Dispatchers.IO
        @Provides @Singleton fun analytics(): Analytics = NoOpAnalytics
        @Provides @Singleton fun crashReporter(): CrashReporter = NoOpCrashReporter
        @Provides @Singleton fun adsConfig(): AdsConfigSource = StaticAdsConfig()
        @Provides @Singleton fun proPromptConfig(): ProPromptConfigSource = StaticProPromptConfig()
        @Provides fun proPromptSignals(repository: ProPromptRepository): ProPromptSignals = repository
        @Provides fun ocrEngine(engine: MlKitOcrEngine): OcrEngine = engine
        @Provides fun scanCache(cache: FileScanCache): ScanCache = cache
        @Provides fun pagePhotoReader(reader: ContentResolverPagePhotoReader): PagePhotoReader = reader
    }

    companion object {
        private fun recipe(title: String, imageFile: String? = null, servings: Double? = 4.0) = RecipeEntity(
            uid = "u", title = title, imageFile = imageFile, servings = servings, createdAt = 0, updatedAt = 0,
        )

        private val fixtures = listOf(
            SmokeFixture("no data", null),
            SmokeFixture("long title, nothing else", recipe("T".repeat(300))),
            SmokeFixture("missing photo file", recipe("Soup", imageFile = "gone.jpg"), listOf("Stir")),
            SmokeFixture("servings zero", recipe("Soup", servings = 0.0), listOf("Stir")),
            SmokeFixture("servings null", recipe("Soup", servings = null), listOf("Stir")),
        )

        @JvmStatic
        @Parameters(name = "{0} / {1}")
        fun params(): List<Array<Any>> = SmokeScreen.entries.flatMap { s -> fixtures.map { f -> arrayOf<Any>(s, f) } }
    }

    private fun str(@StringRes id: Int) = context.getString(id)

    @Before
    fun seed() {
        hilt.inject()
        shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, HiltTestActivity::class.java))
        runBlocking {
            fixture.recipe?.let { r ->
                recipeId = recipes.upsertWithChildren(
                    r,
                    emptyList(),
                    fixture.steps.mapIndexed { i, t -> StepEntity(recipeId = 0, position = i, text = t) },
                    emptyList(),
                )
                shopping.addRecipeLines(recipeId, listOf(r.title))
                categories.getOrCreate(r.title)
                // First day of the shown week, so the entry is in the first (composed) lazy items of the list.
                val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
                mealPlan.add(LocalDate.now().with(TemporalAdjusters.previousOrSame(firstDay)), recipeId)
            }
            // Pro is only granted for the Pro meal plan; every other screen runs on the free path.
            if (screen == SmokeScreen.MEAL_PLAN_PRO) {
                (gateway as SmokeGateway).owned = listOf(OwnedPurchase("tok", PurchaseStatus.PURCHASED, acknowledged = true))
                billing.start()
                withTimeout(10_000) { billing.isPro.first { it } }
            }
        }
    }

    private fun launch(content: @androidx.compose.runtime.Composable () -> Unit) {
        val intent = Intent(context, HiltTestActivity::class.java).putExtra("id", recipeId)
        val scenario = ActivityScenario.launch<HiltTestActivity>(intent)
        scenario.onActivity { it.setContent { SpoonfileTheme { content() } } }
    }

    private fun expectText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text).onFirst().assertIsDisplayed()
    }

    @Test fun screenRendersItsContentOrFallback() {
        val r = fixture.recipe
        when (screen) {
            SmokeScreen.RECIPES -> {
                launch { RecipeListScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
                expectText(if (r == null) str(R.string.empty_title) else r.title)
            }
            SmokeScreen.DETAIL -> {
                launch { RecipeDetailScreen({}, {}, {}, {}, {}, {}, {}) }
                expectText(if (r == null) str(R.string.detail_not_found) else r.title)
            }
            SmokeScreen.EDIT -> {
                launch { RecipeEditScreen({}, {}, {}) }
                expectText(str(if (r == null) R.string.edit_title_new else R.string.edit_title_existing))
            }
            SmokeScreen.COOK -> {
                launch { CookModeScreen({}) }
                expectText(
                    when {
                        r == null -> str(R.string.cook_exit)
                        fixture.steps.isEmpty() -> str(R.string.cook_no_steps)
                        else -> fixture.steps.first()
                    },
                )
            }
            SmokeScreen.SHOPPING -> {
                launch { ShoppingListScreen({}, banner = {}, share = { _, _, _, _ -> }) }
                expectText(if (r == null) str(R.string.shopping_empty) else r.title)
            }
            SmokeScreen.MEAL_PLAN_FREE -> {
                // Free users see only the bar; the gate sends them to Pro.
                launch { MealPlanScreen({}, {}, {}, {}) }
                expectText(str(R.string.nav_meal_plan))
            }
            SmokeScreen.MEAL_PLAN_PRO -> {
                launch { MealPlanScreen({}, {}, {}, {}) }
                expectText(if (r == null) str(R.string.meal_plan_day_empty) else r.title)
            }
            SmokeScreen.SETTINGS -> {
                launch { SettingsScreen({}, {}, {}) }
                expectText(str(R.string.nav_settings))
            }
            SmokeScreen.CATEGORIES -> {
                launch { CategoriesScreen({}) }
                expectText(if (r == null) str(R.string.categories_manage_empty) else r.title)
            }
            SmokeScreen.PRO -> {
                launch { ProScreen({}) }
                expectText(str(R.string.pro_features_title))
            }
        }
    }
}
